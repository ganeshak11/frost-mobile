package org.frost.launcher

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.frost.launcher.data.AppRepository
import org.frost.launcher.data.MediaRepo
import org.frost.launcher.data.Prefs

class FrostApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Services.init(this)
    }
}

/** The few long-lived objects every screen shares. */
object Services {
    lateinit var prefs: Prefs; private set
    lateinit var apps: AppRepository; private set
    lateinit var media: MediaRepo; private set
    lateinit var link: org.frost.launcher.data.Link; private set

    /** Frost is on screen. Clocks, progress bars, beat bars and polling run only then. */
    var foreground by mutableStateOf(false)

    /** Bumped when runtime permissions change, so cards that read protected data reload. */
    var permissionsVersion by mutableIntStateOf(0)

    fun init(app: Application) {
        prefs = Prefs(app)
        apps = AppRepository(app)
        media = MediaRepo(app)
        org.frost.launcher.desk.Widgets.init(app)
        link = org.frost.launcher.data.Link(app).also { it.start() }
        org.frost.launcher.system.Notes.init(app)
        org.frost.launcher.system.LockService.ensureOff(app)   // e.g. left on by a crash or reboot
    }
}
