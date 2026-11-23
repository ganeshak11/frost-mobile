package org.frost.launcher.data

import android.content.Context
import android.os.BatteryManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.frost.launcher.Services
import org.frost.launcher.notes.NotesStore
import org.frost.launcher.system.LockService
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.LocalDate

/**
 * Frost Link, the phone's side: talks to `frost-link` on the laptop over Tailscale.
 * Every few minutes, and whenever Frost opens, it
 *  - sends this phone's battery and music, and fetches the laptop's,
 *  - syncs Frost Notes both ways,
 *  - sends this phone's screen time and fetches the laptop's.
 * If the laptop can't be reached, everything keeps working and catches up next time.
 */
class Link(private val ctx: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    var online by mutableStateOf(false); private set
    var lastSync by mutableStateOf(0L); private set
    var laptop by mutableStateOf<JSONObject?>(null); private set
    /** {"laptop": {date: day}, "phone": {date: day}} as last fetched, phone days filled in locally. */
    var screen by mutableStateOf<JSONObject?>(null); private set
    var lastError by mutableStateOf(""); private set

    private val base get() = "http://" + Services.prefs.linkHost

    /**
     * Every 3 minutes while the screen is on. With the screen off nothing runs (Android
     * would mostly hold it back anyway); turning Frost on screen again syncs at once.
     */
    fun start() {
        scope.launch {
            val power = ctx.getSystemService(android.os.PowerManager::class.java)
            while (true) {
                if (power.isInteractive) syncAll()
                delay(3 * 60_000L)
            }
        }
    }

    fun kick() { scope.launch { syncAll() } }

    /** Just the laptop's status, for its card's music progress. */
    fun refreshLaptop() { scope.launch { runCatching { laptop = JSONObject(get("/laptop")); online = true }.onFailure { online = false } } }

    fun media(action: String) {
        scope.launch {
            runCatching { send("POST", "/laptop/media/$action", ByteArray(0)) }
            delay(400); refreshLaptop()
        }
    }

    suspend fun syncAll() = lock.withLock {
        try {
            laptop = JSONObject(get("/laptop"))
            online = true
            runCatching { send("POST", "/phone/status", status().toString().toByteArray()) }
            if (org.frost.launcher.system.Notes.isOpen().not()) runCatching { syncNotes() }.onFailure { lastError = "notes: ${it.message}" }
            runCatching { syncScreenTime() }.onFailure { lastError = "screen time: ${it.message}" }
            runCatching { syncCalendar() }.onFailure { lastError = "calendar: ${it.message}" }
            lastSync = System.currentTimeMillis()
        } catch (e: Exception) {
            online = false
            lastError = e.message ?: e.javaClass.simpleName
            // still show this phone's own screen time
            runCatching { screen = localScreen(screen) }
        }
    }

    // ---- this phone's status ------------------------------------------------------------
    private fun status(): JSONObject {
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val m = Services.media.info
        return JSONObject()
            .put("device", Build.MODEL)
            .put("battery", JSONObject().put("pct", bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)).put("charging", bm.isCharging))
            .put("media", m?.let {
                JSONObject().put("title", it.title).put("artist", it.artist).put("playing", it.playing).put("player", it.source)
                    .put("position", it.positionNow()).put("duration", it.duration).put("at", System.currentTimeMillis())
            } ?: JSONObject.NULL)
            .put("screentime_today", if (PhoneScreenTime.hasAccess(ctx)) PhoneScreenTime.total(PhoneScreenTime.day(ctx, LocalDate.now())) else JSONObject.NULL)
            .put("at", System.currentTimeMillis() / 1000)
    }

    // ---- calendar -----------------------------------------------------------------------
    /** Phone events to the laptop's Agenda; the laptop's events into the local "Laptop (Frost)" calendar. */
    private var sentCalendar = ""
    private var sentCalendarAt = 0L
    private fun syncCalendar() {
        val mine = LaptopCalendar.phoneEvents(ctx)
        val events = mine.getJSONArray("events").toString()
        if (events != sentCalendar || System.currentTimeMillis() - sentCalendarAt > 30 * 60_000L) {
            send("POST", "/calendar/phone", mine.toString().toByteArray())
            sentCalendar = events; sentCalendarAt = System.currentTimeMillis()
        }
        val laptopCal = JSONObject(get("/calendar/laptop"))
        if (!laptopCal.has("local") && !laptopCal.has("feeds")) return
        val hashFile = File(ctx.filesDir, "laptop-calendar.hash")
        val last = runCatching { hashFile.readText() }.getOrNull()
        LaptopCalendar.apply(ctx, laptopCal, last)?.let { (_, hash) -> hashFile.writeText(hash) }
    }

    // ---- screen time --------------------------------------------------------------------
    private fun localScreen(prev: JSONObject?): JSONObject {
        val out = JSONObject(prev?.toString() ?: "{}")
        if (!out.has("laptop")) out.put("laptop", JSONObject())
        val phone = JSONObject()
        if (PhoneScreenTime.hasAccess(ctx)) for (i in 0 until 8) {
            val d = LocalDate.now().minusDays(i.toLong())
            phone.put(d.toString(), PhoneScreenTime.day(ctx, d))
        }
        out.put("phone", phone)
        return out
    }

    private fun syncScreenTime() {
        val local = localScreen(null)
        if (local.getJSONObject("phone").length() > 0)
            send("POST", "/screentime/phone", JSONObject().put("days", local.getJSONObject("phone")).toString().toByteArray())
        val remote = JSONObject(get("/screentime"))
        remote.put("phone", local.getJSONObject("phone"))   // this phone's own numbers are the freshest
        screen = remote
    }

    // ---- notes --------------------------------------------------------------------------
    private val store: NotesStore get() = org.frost.launcher.system.Notes.store() ?: NotesStore(ctx)
    private val baseFile get() = File(store.dir, ".sync.json")

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-1").digest(b).joinToString("") { "%02x".format(it) }

    /**
     * Three-way: for each note, compare this phone's copy (L), the laptop's (R) and the
     * version both had at the last sync (B). Only one side changed: copy it across.
     * Both changed: keep both (the phone's becomes "<id>-phone"). A note deleted on one
     * side and untouched on the other is deleted (to trash) on both.
     */
    private fun syncNotes() {
        val st = store
        val baseJ = runCatching { JSONObject(baseFile.readText()) }.getOrDefault(JSONObject())
        val b = baseJ.keys().asSequence().associateWith { baseJ.getString(it) }.toMutableMap()
        val remoteJ = JSONObject(get("/notes"))
        val remote = remoteJ.keys().asSequence().associateWith { remoteJ.getJSONObject(it) }
        val localIds = st.ids().toSet()
        val ids = localIds + remote.keys + b.keys
        var changed = false

        fun pull(id: String) {
            val bytes = getBytes("/notes/$id")
            st.writeSynced(id, bytes, remote[id]!!.getDouble("mtime")); b[id] = sha(bytes); changed = true
        }
        fun push(id: String, bytes: ByteArray) {
            val mtime = File(st.dir, "$id.md").lastModified() / 1000.0
            send("PUT", "/notes/$id", bytes, mapOf("X-Mtime" to mtime.toString())); b[id] = sha(bytes)
        }

        for (id in ids) {
            val lb = st.bytes(id)
            val l = lb?.let(::sha)
            val r = remote[id]?.getString("sha")
            val bs = b[id]
            when {
                l == null && r == null -> b.remove(id)
                l == r -> b[id] = l!!
                l != null && r == null -> if (bs != null && bs == l) { st.trash(id); b.remove(id); changed = true } else push(id, lb!!)
                l == null && r != null -> if (bs != null && bs == r) { send("DELETE", "/notes/$id", ByteArray(0)); b.remove(id) } else pull(id)
                l == bs -> pull(id)
                r == bs -> push(id, lb!!)
                else -> {   // both changed since the last sync: keep both
                    val mine = "$id-phone-" + java.text.SimpleDateFormat("yyyyMMddHHmmss", java.util.Locale.US).format(java.util.Date())
                    st.writeSynced(mine, lb!!, File(st.dir, "$id.md").lastModified() / 1000.0)
                    push(mine, lb)
                    pull(id)
                }
            }
        }
        baseFile.writeText(JSONObject(b as Map<*, *>).toString())
        if (changed) st.refresh()
    }

    // ---- HTTP -----------------------------------------------------------------------------
    private fun open(method: String, path: String): HttpURLConnection =
        (URL(base + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = 4000; readTimeout = 8000
        }

    private fun getBytes(path: String): ByteArray {
        val c = open("GET", path)
        try {
            if (c.responseCode != 200) error("HTTP ${c.responseCode} for $path")
            return c.inputStream.readBytes()
        } finally { c.disconnect() }
    }

    private fun get(path: String) = String(getBytes(path))

    private fun send(method: String, path: String, body: ByteArray, headers: Map<String, String> = emptyMap()) {
        val c = open(method, path)
        try {
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (method != "DELETE") {
                c.doOutput = true
                c.setFixedLengthStreamingMode(body.size)
                c.outputStream.use { it.write(body) }
            }
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode} for $method $path")
        } finally { c.disconnect() }
    }
}
