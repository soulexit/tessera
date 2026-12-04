package tessera.settings

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import tessera.core.LockBackground
import tessera.core.StartBackground
import tessera.core.TesseraBackgrounds
import tessera.core.TesseraSettings

/**
 * Sets a photo another Tessera app hands over (Gallery's "use as start/lock background") as the
 * start or lock background. Shows nothing but a short note. Only Tessera's own apps may call it:
 * the manifest guards it with Tessera's signature permission.
 *
 * Send the photo as the intent's data (with read permission granted) and [EXTRA_WHICH] =
 * [TesseraBackgrounds.START] or [TesseraBackgrounds.LOCK].
 */
class SetBackgroundActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val photo = intent.data
        val which = intent.getStringExtra(EXTRA_WHICH)
        if (photo == null || (which != TesseraBackgrounds.START && which != TesseraBackgrounds.LOCK)) {
            finish()
            return
        }
        val store = SettingsStore(applicationContext)
        val app = applicationContext
        Thread {
            val saved = store.saveBackground(which, photo)
            if (saved) {
                if (which == TesseraBackgrounds.START) {
                    // A photo needs a photo style; keep the one already chosen.
                    if (TesseraSettings.read(app).startBackground == StartBackground.Theme) {
                        store.setStartBackground(StartBackground.PhotoThroughTiles)
                    }
                } else {
                    store.setLockBackground(LockBackground.Photo)
                }
            }
            runOnUiThread {
                val what = if (which == TesseraBackgrounds.START) "start" else "lock screen"
                Toast.makeText(app, if (saved) "Set as your $what background" else "Couldn't read that photo", Toast.LENGTH_SHORT).show()
                finish()
            }
        }.start()
    }

    companion object {
        const val EXTRA_WHICH = "tessera.extra.WHICH"
    }
}
