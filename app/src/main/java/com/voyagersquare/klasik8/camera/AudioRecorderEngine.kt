package com.voyagersquare.klasik8.camera

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import com.voyagersquare.klasik8.data.AudioMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Optional audio capture/synthesis engine muxed into the MP4 via AAC-LC:
 * - MOTOR: synthesized Bolex-style spring-wound 8mm camera motor purr + frame clicks (no mic needed!)
 * - VINTAGE_MIC: microphone input shaped with a warm 1950s band-pass EQ (260Hz–4.2kHz)
 * - CLEAN_MIC: natural microphone audio
 */
class AudioRecorderEngine(
    private val mode: AudioMode,
    private val filmFps: Int,
    private val onFormatChanged: (MediaFormat) -> Unit,
    private val onSampleReady: (ByteBuffer, MediaCodec.BufferInfo) -> Unit
) {
    private val sampleRate = 44100
    private val channelCount = 1
    private val bitrate = 96_000
    private val samplesPerChunk = 1024

    private var codec: MediaCodec? = null
    private var audioRecord: AudioRecord? = null
    private var workerThread: Thread? = null
    @Volatile private var running = false
    @Volatile var isPaused = false
    private var totalSamplesWritten = 0L

    fun start(): Boolean {
        if (mode == AudioMode.SILENT) return false
        return try {
            val format = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                sampleRate,
                channelCount
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }

            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }

            if (mode.needsMicPermission) {
                initMicRecord()
            }

            running = true
            totalSamplesWritten = 0L
            workerThread = Thread(::runAudioLoop, "Klasik8-Audio").apply { start() }
            true
        } catch (_: Throwable) {
            release()
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun initMicRecord() {
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(samplesPerChunk * 4)
        audioRecord = AudioRecord(
            MediaRecorder.AudioSource.CAMCORDER,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 2
        ).also {
            it.startRecording()
        }
    }

    private fun runAudioLoop() {
        val enc = codec ?: return
        val pcmBytes = ByteArray(samplesPerChunk * 2)
        val bufferInfo = MediaCodec.BufferInfo()
        val rng = Random(880088L)

        // Vintage band-pass filter state (simple 1-pole HP + LP cascade)
        var hpPrevX = 0f
        var hpPrevY = 0f
        var lpPrevY = 0f
        val hpAlpha = 0.962f   // ~270 Hz high-pass
        val lpAlpha = 0.42f    // ~4.1 kHz warm low-pass

        // Motor synthesis phase state
        var sampleCounter = 0L
        val samplesPerClick = (sampleRate / filmFps.coerceIn(12, 24)).toLong()
        var motorPhase = 0.0

        while (running) {
            if (isPaused) {
                if (mode.needsMicPermission) {
                    // Drain mic buffer to prevent overflow/stalling on resume
                    audioRecord?.read(pcmBytes, 0, pcmBytes.size)
                } else {
                    Thread.sleep(15)
                }
                continue
            }

            val bytesRead = if (mode == AudioMode.MOTOR) {
                // Generate warm gentle mechanical spring-wound 8mm whir & shutter tick
                val bb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until samplesPerChunk) {
                    val t = sampleCounter.toDouble() / sampleRate
                    motorPhase += 2.0 * PI * (filmFps * 2.0 + sin(t * 2.3) * 1.4) / sampleRate
                    val hum = sin(motorPhase) * 0.08 + sin(motorPhase * 2.03) * 0.04
                    val clickPos = sampleCounter % samplesPerClick
                    val click = if (clickPos < 42) {
                        val env = 1.0 - (clickPos / 42.0)
                        (rng.nextFloat() - 0.5f) * env * env * 0.24
                    } else 0.0
                    val hiss = (rng.nextFloat() - 0.5f) * 0.025
                    val sample = ((hum + click + hiss) * 12000.0).toInt().coerceIn(-32767, 32767)
                    bb.putShort(sample.toShort())
                    sampleCounter++
                }
                pcmBytes.size
            } else {
                val rec = audioRecord ?: break
                val read = rec.read(pcmBytes, 0, pcmBytes.size)
                if (read > 0 && mode == AudioMode.VINTAGE_MIC) {
                    val bb = ByteBuffer.wrap(pcmBytes, 0, read).order(ByteOrder.LITTLE_ENDIAN)
                    val count = read / 2
                    for (i in 0 until count) {
                        val x = bb.getShort(i * 2).toFloat() / 32768f
                        val hp = hpAlpha * (hpPrevY + x - hpPrevX)
                        hpPrevX = x
                        hpPrevY = hp
                        val lp = lpPrevY + lpAlpha * (hp - lpPrevY)
                        lpPrevY = lp
                        // Subtle vintage warmth saturation
                        val warm = (lp * 1.35f).coerceIn(-0.98f, 0.98f)
                        bb.putShort(i * 2, (warm * 32767f).toInt().toShort())
                    }
                }
                read
            }

            if (bytesRead > 0) {
                val inIndex = enc.dequeueInputBuffer(10_000)
                if (inIndex >= 0) {
                    val inBuf = enc.getInputBuffer(inIndex)
                    inBuf?.clear()
                    inBuf?.put(pcmBytes, 0, bytesRead)
                    val ptsUs = (totalSamplesWritten * 1_000_000L) / sampleRate
                    enc.queueInputBuffer(inIndex, 0, bytesRead, ptsUs, 0)
                    totalSamplesWritten += (bytesRead / 2)
                }
            }
            drainOutput(enc, bufferInfo, endOfStream = false)
        }

        // Send EOS
        runCatching {
            val inIndex = enc.dequeueInputBuffer(10_000)
            if (inIndex >= 0) {
                val ptsUs = (totalSamplesWritten * 1_000_000L) / sampleRate
                enc.queueInputBuffer(inIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            drainOutput(enc, bufferInfo, endOfStream = true)
        }
    }

    private fun drainOutput(enc: MediaCodec, bufferInfo: MediaCodec.BufferInfo, endOfStream: Boolean) {
        var attempts = 0
        while (attempts < 25) {
            val outIndex = enc.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000 else 0)
            when {
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    onFormatChanged(enc.outputFormat)
                }
                outIndex >= 0 -> {
                    val outBuf = enc.getOutputBuffer(outIndex)
                    if (outBuf != null && bufferInfo.size > 0 &&
                        (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                    ) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        onSampleReady(outBuf, bufferInfo)
                    }
                    enc.releaseOutputBuffer(outIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                }
                else -> {
                    if (!endOfStream) return
                    attempts++
                }
            }
        }
    }

    fun stopAndRelease() {
        running = false
        runCatching { workerThread?.join(1500) }
        workerThread = null
        release()
    }

    private fun release() {
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        codec = null
    }
}
