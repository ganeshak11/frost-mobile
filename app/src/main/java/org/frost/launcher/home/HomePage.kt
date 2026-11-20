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
import java.time.LocalDateTime

/** The home page: nothing but Frost's cards. Scrolling past the end opens Spotlight. */
@Composable
fun HomePage(scroll: ScrollState, visible: Boolean, onMenu: () -> Unit, onSwipeDown: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = Services.prefs
    val media = Services.media
    val now by produceState(LocalDateTime.now()) {
        while (true) { value = LocalDateTime.now(); delay(1000L - System.currentTimeMillis() % 1000L) }
    }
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
    var lastPlaying by remember { mutableLongStateOf(0L) }
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(m?.playing) { if (m?.playing == true) lastPlaying = System.currentTimeMillis() }
    LaunchedEffect(Unit) { while (true) { delay(1000); tick = System.currentTimeMillis(); if (m?.playing == true) lastPlaying = tick } }
    val musicActive = m != null && m.title.isNotEmpty() && (m.playing || tick - lastPlaying < 30_000)

    val beats = remember { Beats() }
    val wantBeats = visible && musicActive && m?.playing == true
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
            m?.let { MusicCard(it, beats.bars) }
        }
        if ("laptop" in keep) LaptopCard()
        if ("weather" in keep) WeatherCard()
        if ("screentime" in keep) ScreenTimeCard()
        if ("calendar" in keep) CalendarCard(now.toLocalDate())
        Spacer(Modifier.height(24.dp))
    }
}
