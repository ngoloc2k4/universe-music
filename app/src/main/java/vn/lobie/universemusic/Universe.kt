package vn.lobie.universemusic

import android.app.Application
import vn.lobie.universemusic.core.DiagnosticLog
import vn.lobie.universemusic.core.DiagnosticLogServer
import vn.lobie.universemusic.core.ProcessLogic
import vn.lobie.universemusic.core.cache.CoilImageLoader
import vn.lobie.universemusic.core.managers.NotificationManager
import cat.ereza.customactivityoncrash.config.CaocConfig
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader

class Universe : Application(), SingletonImageLoader.Factory {

    override fun onCreate() {
        super.onCreate()

        // The crash screen runs in its own process, but this
        // onCreate runs there too. Skip all normal initialization
        // in it: re-running init that may have just crashed would
        // kill the crash screen before its update/copy-log buttons
        // show, and the live-log server would rebind its port and
        // restart the tunnel from the error process. CrashActivity
        // is plain Views and needs none of this.
        if (ProcessLogic.isErrorProcess(this)) return

        // Installed here, not in MainActivity, so a crash before
        // MainActivity ever opens (Application init, PlaybackService
        // started from a media button) still gets the crash screen
        // with its update button instead of a bare system dialog.
        CaocConfig.Builder.create()
            .backgroundMode(CaocConfig.BACKGROUND_MODE_CRASH)
            .trackActivities(true)
            .errorActivity(CrashActivity::class.java)
            .apply()

        DiagnosticLog.initialize(this)
        DiagnosticLogServer.initialize(this)
        NotificationManager.init(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return CoilImageLoader.get(context)
    }
}
