package lb.kiral.qayd

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator

/**
 * The app's own small voice: a tick under the finger on buttons and on the bar, and a short double
 * note when a debt or a payment is saved. It keeps quiet when the phone is on silent, and it follows
 * the system's touch-sound setting, and it can be turned off in the app.
 */
object Sound {

    private var tones: ToneGenerator? = null

    /** How many ticks have been asked for, so a test can see a key press reach the same path. */
    var ticks: Int = 0
        private set

    private fun audio(context: Context): AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private fun silent(context: Context): Boolean =
        audio(context)?.ringerMode == AudioManager.RINGER_MODE_SILENT

    fun tick(context: Context) {
        ticks++
        if (silent(context)) return
        runCatching { audio(context)?.playSoundEffect(AudioManager.FX_KEY_CLICK, 0.4f) }
    }

    fun confirm(context: Context) {
        if (silent(context)) return
        runCatching {
            val generator = tones ?: ToneGenerator(AudioManager.STREAM_SYSTEM, 50).also { tones = it }
            generator.startTone(ToneGenerator.TONE_PROP_ACK, 130)
        }
    }
}
