package io.github.linnnnnn42.tagtunesa.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import androidx.core.net.toUri
import io.github.linnnnnn42.tagtunesa.domain.ZenBell
import io.github.linnnnnn42.tagtunesa.domain.ZenBellKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToLong

/**
 * Rings Zen mode's bells: the built-in ones ([ZenBellSynth]) or a system sound the user picked.
 * They play on the media stream, at the music's volume, without taking audio focus, so the music
 * (faded out or turned down by then) is left alone. [ring] returns once the bell has died away.
 */
class ZenBellPlayer(context: Context) {
    private val context = context.applicationContext
    private val rendered = HashMap<ZenBellKind, ShortArray>()

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    /** Rings [bell], which stands for [kind]; nothing when it is off. */
    suspend fun ring(kind: ZenBellKind, bell: ZenBell) {
        if (!bell.enabled) return
        val uri = bell.soundUri
        if (uri != null && ringSystemSound(uri)) return
        ringBuiltIn(kind)
    }

    private suspend fun ringBuiltIn(kind: ZenBellKind) {
        val pcm = rendered[kind] ?: withContext(Dispatchers.Default) { ZenBellSynth.render(kind) }
            .also { rendered[kind] = it }
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(ZenBellSynth.SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()
        } catch (t: Throwable) {
            Log.w(TAG, "No audio track for the bell", t)
            return
        }
        try {
            track.write(pcm, 0, pcm.size)
            track.play()
            delay((pcm.size * 1000.0 / ZenBellSynth.SAMPLE_RATE).roundToLong() + 100)
        } catch (t: IllegalStateException) {
            Log.w(TAG, "The bell didn't ring", t)
        } finally {
            track.release()
        }
    }

    /** Plays a system sound to its end (at most [MAX_SYSTEM_SOUND_MS]); false when it can't be read. */
    private suspend fun ringSystemSound(uriText: String): Boolean {
        val uri = uriText.toUri()
        val readable = withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
            } catch (_: Exception) {
                false
            }
        }
        if (!readable) return false
        val ringtone: Ringtone = RingtoneManager.getRingtone(context, uri) ?: return false
        ringtone.audioAttributes = attributes
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) ringtone.isLooping = false
        try {
            ringtone.play()
            delay(300)
            var waited = 300L
            while (ringtone.isPlaying && waited < MAX_SYSTEM_SOUND_MS) {
                delay(100)
                waited += 100
            }
        } finally {
            ringtone.stop()
        }
        return true
    }

    companion object {
        private const val TAG = "ZenBellPlayer"

        /** A system sound is cut off after this long (ringtones may go on and on). */
        private const val MAX_SYSTEM_SOUND_MS = 8_000L

        /** The name of a system sound, for showing; null if it can't be found. */
        fun titleOf(context: Context, uri: String): String? = try {
            RingtoneManager.getRingtone(context, uri.toUri())?.getTitle(context)
        } catch (_: Exception) {
            null
        }
    }
}
