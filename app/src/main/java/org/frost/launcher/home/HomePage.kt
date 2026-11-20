package org.frost.launcher.home

import android.content.Intent
import android.provider.ContactsContract
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.frost.launcher.Services
import org.frost.launcher.data.Beats
import org.frost.launcher.ui.homeGestures
import org.frost.launcher.ui.rememberNow
import java.time.LocalDateTime

/** The home page: nothing but Frost's cards. Scrolling past the end opens Spotlight. */
@Composable
fun HomePage(scroll: ScrollState, visible: Boolean, onMenu: () -> Unit, onSwipeDown: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = Services.prefs
    val media = Services.media
    val now by rememberNow()
    // first name for the greeting, from the phone owner's profile card
    val name by produceState<String?>(null, Services.permissionsVersion) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ctx.contentResolver.query(ContactsContract.Profile.CONTENT_URI,
                    arrayOf(ContactsContract.Profile.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0)?.split(" ")?.firstOrNull() else null
                }
            }.getOrNull()
        }
    }

    // music: while playing, and for 30 s after a pause
    val m = media.info
    // the moment playback last stopped; the card stays 30 s after that
    var pausedAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(m?.playing) { if (m?.playing != true) pausedAt = System.currentTimeMillis() }
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(m?.playing, Services.foreground) {
        if (m?.playing == true || !Services.foreground) return@LaunchedEffect
        while (System.currentTimeMillis() - pausedAt < 31_000) { delay(1000); tick = System.currentTimeMillis() }
        tick = System.currentTimeMillis()
    }
    val musicActive = m != null && m.title.isNotEmpty() && (m.playing || maxOf(tick, System.currentTimeMillis()) - pausedAt < 30_000)

    val beats = remember { Beats() }
    // the beat bars listen to the audio output: only while this page is actually on screen
    val wantBeats = visible && Services.foreground && musicActive && m?.playing == true
    DisposableEffect(wantBeats) {
        if (wantBeats) beats.start() else beats.stop()
        onDispose { beats.stop() }
    }

    val keep = Profiles[prefs.profile] ?: Profiles.getValue("Default")
    Column(
        Modifier.fillMaxSize().homeGestures(atTop = { scroll.value == 0 }, onLongPress = onMenu, onSwipeDown = onSwipeDown)
            .verticalScroll(scroll).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ChronosCard(now, name)
        if (!media.hasAccess && "music" in keep) MediaAccessCard {
            ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        AnimatedVisibility(musicActive && "music" in keep, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            m?.let { MusicCard(it, beats.bars, ticking = visible && Services.foreground) }
        }
        if ("laptop" in keep) LaptopCard(polling = visible && Services.foreground)
        if ("observe" in keep && prefs.observeToken.isNotBlank()) ObserveCard(polling = visible && Services.foreground)
        if ("weather" in keep) WeatherCard()
        if ("screentime" in keep) ScreenTimeCard()
        if ("calendar" in keep) CalendarCard(now.toLocalDate())
        Spacer(Modifier.height(24.dp))
    }
}
