package com.voyagersquare.klasik8.camera

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.Surface
import com.voyagersquare.klasik8.data.AudioMode
import com.voyagersquare.klasik8.data.MediaGalleryStore
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Hardware H.264/AVC MediaCodec + optional AAC MediaCodec + MediaMuxer writing
 * directly to MediaStore (Movies/Klasik8) with atomic IS_PENDING finalization.
 */
class VideoRecorderEngine(
    private val context: Context,
    val width: Int,
    val height: Int,
    private val bitrateBps: Int,
    private val audioMode: AudioMode,
    private val filmFps: Int,
    private val stockCode: String
) {
    private var videoCodec: MediaCodec? = null
    var inputSurface: Surface? = null
        private set
    private var audioEngine: AudioRecorderEngine? = null
    private var muxer: MediaMuxer? = null
    private var pfd: ParcelFileDescriptor? = null
    private var outputUri: Uri? = null

    private val muxerLock = Any()
    private var videoTrackIndex = -1
    private var audioTrackIndex = -1
    private var audioExpected = false
    private var muxerStarted = false

    private val videoBufferInfo = MediaCodec.BufferInfo()
    private var lastVideoPtsUs = -1L
    private var lastAudioPtsUs = -1L
    @Volatile private var released = false

    fun prepare(): Boolean {
        return try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val cleanStock = stockCode.replace(" ", "")
            val filename = "KLASIK8_${timestamp}_${cleanStock}_${filmFps}fps.mp4"

            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, filename)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, MediaGalleryStore.RELATIVE_MOVIE_PATH)
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
            val uri = context.contentResolver.insert(collection, values) ?: return false
            outputUri = uri
            val fd = context.contentResolver.openFileDescriptor(uri, "rw") ?: return false
            pfd = fd
            muxer = MediaMuxer(fd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).apply {
                setOrientationHint(0) // Pixels are baked upright by OpenGL ES shader!
            }

            val vFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
                setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            videoCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(vFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                inputSurface = createInputSurface()
                start()
            }

            if (audioMode != AudioMode.SILENT) {
                val engine = AudioRecorderEngine(
                    mode = audioMode,
                    filmFps = filmFps,
                    onFormatChanged = { fmt -> onAudioFormatChanged(fmt) },
                    onSampleReady = { buf, info -> writeAudioSample(buf, info) }
                )
                audioExpected = engine.start()
                if (audioExpected) {
                    audioEngine = engine
                }
            }
            true
        } catch (_: Throwable) {
            abort()
            false
        }
    }

    fun setPaused(paused: Boolean) {
        audioEngine?.isPaused = paused
    }

    fun drainVideo(endOfStream: Boolean = false) {
        val enc = videoCodec ?: return
        if (released) return
        if (endOfStream) {
            runCatching { enc.signalEndOfInputStream() }
        }
        var eosAttempts = 0
        while (true) {
            val outIndex = runCatching {
                enc.dequeueOutputBuffer(videoBufferInfo, if (endOfStream) 10_000 else 0)
            }.getOrDefault(MediaCodec.INFO_TRY_AGAIN_LATER)

            when {
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream || ++eosAttempts > 30) return
                }
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    synchronized(muxerLock) {
                        val m = muxer ?: return
                        if (videoTrackIndex == -1) {
                            videoTrackIndex = m.addTrack(enc.outputFormat)
                            tryStartMuxerLocked()
                        }
                    }
                }
                outIndex >= 0 -> {
                    val outBuf = enc.getOutputBuffer(outIndex)
                    if (outBuf != null && videoBufferInfo.size > 0 &&
                        (videoBufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                    ) {
                        synchronized(muxerLock) {
                            if (muxerStarted && videoTrackIndex >= 0) {
                                val pts = if (videoBufferInfo.presentationTimeUs <= lastVideoPtsUs) {
                                    lastVideoPtsUs + 33_333L
                                } else videoBufferInfo.presentationTimeUs
                                lastVideoPtsUs = pts
                                videoBufferInfo.presentationTimeUs = pts
                                outBuf.position(videoBufferInfo.offset)
                                outBuf.limit(videoBufferInfo.offset + videoBufferInfo.size)
                                runCatching { muxer?.writeSampleData(videoTrackIndex, outBuf, videoBufferInfo) }
                            }
                        }
                    }
                    enc.releaseOutputBuffer(outIndex, false)
                    if ((videoBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        return
                    }
                }
            }
        }
    }

    private fun onAudioFormatChanged(format: MediaFormat) {
        synchronized(muxerLock) {
            val m = muxer ?: return
            if (audioTrackIndex == -1) {
                audioTrackIndex = m.addTrack(format)
                tryStartMuxerLocked()
            }
        }
    }

    private fun writeAudioSample(buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        synchronized(muxerLock) {
            if (!muxerStarted || audioTrackIndex < 0) return
            val pts = if (info.presentationTimeUs <= lastAudioPtsUs) {
                lastAudioPtsUs + 23_220L
            } else info.presentationTimeUs
            lastAudioPtsUs = pts
            val safeInfo = MediaCodec.BufferInfo().apply {
                set(info.offset, info.size, pts, info.flags)
            }
            runCatching { muxer?.writeSampleData(audioTrackIndex, buffer, safeInfo) }
        }
    }

    private fun tryStartMuxerLocked() {
        if (muxerStarted) return
        val readyVideo = videoTrackIndex >= 0
        val readyAudio = !audioExpected || audioTrackIndex >= 0
        if (readyVideo && readyAudio) {
            muxer?.start()
            muxerStarted = true
        }
    }

    fun finish(): Uri? {
        if (released) return outputUri
        released = true

        drainVideo(endOfStream = true)
        audioEngine?.stopAndRelease()
        audioEngine = null

        val savedUri = outputUri
        synchronized(muxerLock) {
            runCatching {
                if (muxerStarted) muxer?.stop()
            }
            runCatching { muxer?.release() }
            muxer = null
            muxerStarted = false
        }
        runCatching { videoCodec?.stop() }
        runCatching { videoCodec?.release() }
        videoCodec = null
        runCatching { inputSurface?.release() }
        inputSurface = null
        runCatching { pfd?.close() }
        pfd = null

        if (savedUri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val cv = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                context.contentResolver.update(savedUri, cv, null, null)
            }
        }
        return savedUri
    }

    fun abort() {
        if (released) return
        released = true
        audioEngine?.stopAndRelease()
        audioEngine = null
        synchronized(muxerLock) {
            runCatching { if (muxerStarted) muxer?.stop() }
            runCatching { muxer?.release() }
            muxer = null
        }
        runCatching { videoCodec?.stop() }
        runCatching { videoCodec?.release() }
        videoCodec = null
        runCatching { inputSurface?.release() }
        inputSurface = null
        runCatching { pfd?.close() }
        pfd = null
        outputUri?.let { uri ->
            runCatching { context.contentResolver.delete(uri, null, null) }
        }
        outputUri = null
    }
}
