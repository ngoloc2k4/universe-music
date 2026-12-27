package vn.lobie.universemusic.core

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Process

/**
 * The crash screen runs in its own `:error_activity` process so an
 * initialization crash cannot take the update/copy-log buttons down
 * with it. But [Application.onCreate] runs in that process too, so
 * the app must recognise it and skip its normal initialization:
 * re-running the same init that just crashed would kill the crash
 * screen before it shows, and the live-log server would rebind its
 * port and restart the tunnel from the error process.
 */
object ProcessLogic {

    const val ERROR_PROCESS_SUFFIX = ":error_activity"

    fun isErrorProcess(processName: String?, packageName: String): Boolean =
        processName == packageName + ERROR_PROCESS_SUFFIX

    fun currentProcessName(context: Context): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return Application.getProcessName()
        }
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE)
            as? ActivityManager ?: return null
        val pid = Process.myPid()
        return manager.runningAppProcesses
            ?.firstOrNull { it.pid == pid }
            ?.processName
    }

    fun isErrorProcess(context: Context): Boolean =
        isErrorProcess(currentProcessName(context), context.packageName)
}
