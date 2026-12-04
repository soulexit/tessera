package tessera.launcher

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Whether Tessera's lock screen is up. It lives as long as the app process, so Android
 * recreating the start screen (rotation, memory, a relaunch) doesn't bring the lock back.
 * A new process (after a reboot, or if Android ends the app) starts locked.
 */
object LauncherLock {
    val locked = MutableStateFlow(true)
}
