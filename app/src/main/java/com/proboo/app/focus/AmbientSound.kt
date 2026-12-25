package com.proboo.app.focus

import android.media.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import kotlin.random.Random

/** A soft, filtered noise loop. Stopped automatically when this screen leaves the foreground. */
@Composable
internal fun AmbientSound(onError: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val error by rememberUpdatedState(onError)
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val manager = context.getSystemService(AudioManager::class.java)
                ?: return@repeatOnLifecycle error()
            val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener { if (it < 0) error() }
                .build()
            var track: AudioTrack? = null
            try {
                val samples = withContext(Dispatchers.Default) {
                    val rnd = Random(42)
                    var smoothed = 0.0
                    ShortArray(22_050 * 5) {
                        smoothed = smoothed * 0.95 + rnd.nextDouble(-1.0, 1.0) * 0.05
                        (smoothed * 9000.0).toInt().toShort()
                    }
                }
                if (manager.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                    error()
                    return@repeatOnLifecycle
                }
                track = AudioTrack.Builder().setAudioAttributes(attributes)
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(22_050)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(samples.size * 2).build()
                check(track.write(samples, 0, samples.size) == samples.size)
                check(track.setLoopPoints(0, samples.size, -1) == AudioTrack.SUCCESS)
                track.play()
                awaitCancellation()
            } catch (e: CancellationException) {
                throw e
            } catch (_: RuntimeException) {
                error()
            } finally {
                track?.release()
                manager.abandonAudioFocusRequest(request)
            }
        }
    }
}
