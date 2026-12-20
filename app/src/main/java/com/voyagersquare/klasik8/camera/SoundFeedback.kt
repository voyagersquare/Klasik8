package com.voyagersquare.klasik8.camera

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Tactile vintage mechanical spring-release click sound for start/stop recording.
 */
object SoundFeedback {
    fun playShutterClick(start: Boolean) {
        Thread {
            runCatching {
                val sampleRate = 22050
                val durationMs = if (start) 55 else 42
                val count = sampleRate * durationMs / 1000
                val samples = ShortArray(count)
                val rng = Random(if (start) 16 else 18)
                val baseFreq = if (start) 920.0 else 640.0

                for (i in 0 until count) {
                    val t = i.toDouble() / sampleRate
                    val env = exp(-t * 85.0)
                    val tone = sin(2.0 * Math.PI * baseFreq * t) * 0.45
                    val mech = (rng.nextFloat() - 0.5f) * 0.55
                    samples[i] = ((tone + mech) * env * 14000.0).toInt().coerceIn(-32767, 32767).toShort()
                }

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(samples, 0, samples.size)
                track.play()
                Thread.sleep(durationMs.toLong() + 40L)
                track.release()
            }
        }.start()
    }
}
