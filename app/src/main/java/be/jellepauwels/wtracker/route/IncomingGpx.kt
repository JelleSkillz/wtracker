package be.jellepauwels.wtracker.route

import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A GPX file handed to the app by another app ("Openen met" or the share menu), waiting to be imported. */
object IncomingGpx {
    private val mutable = MutableStateFlow<Uri?>(null)
    val uri: StateFlow<Uri?> = mutable.asStateFlow()

    /** Picks the file out of a VIEW or SEND intent, if there is one. */
    fun handle(intent: Intent?) {
        // Opened again from the recent apps: Android hands over the old intent; the file is already imported.
        if (intent != null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND ->
                if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        } ?: return
        mutable.value = uri
    }

    fun consume() {
        mutable.value = null
    }
}
