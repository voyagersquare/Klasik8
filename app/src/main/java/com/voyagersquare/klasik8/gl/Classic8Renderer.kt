package com.voyagersquare.klasik8.gl

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import com.voyagersquare.klasik8.data.FilmParameters
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.sin

/**
 * Shared OpenGL ES rendering thread that:
 * 1) Receives Camera2 frames via SurfaceTexture (GL_TEXTURE_EXTERNAL_OES)
 * 2) Captures upright aspect-cropped frames into an offscreen FBO ONLY on discrete
 *    8mm film-frame ticks (e.g., 16 fps or 18 fps), stepping FilmSimulationState in sync!
 * 3) Renders the held film frame + Classic 8mm shader simultaneously to the live
 *    viewfinder TextureView AND (when recording) to the MediaCodec encoder Surface at
 *    a smooth constant 30 fps output rate.
 */
class Classic8Renderer(
    private val onCameraSurfaceReady: (SurfaceTexture) -> Unit,
    private val onEncoderFrameDrawn: () -> Unit,
    private val onError: (String) -> Unit
) {
    private val glThread = HandlerThread("Klasik8-GL").apply { start() }
    private val glHandler = Handler(glThread.looper)

    private var eglCore: EglCore? = null
    private var previewSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var pbufferSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var encoderSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var encoderWidth: Int = 0
    private var encoderHeight: Int = 0
    private var recordingStartNs: Long = 0L
    private var pauseStartedNs: Long = 0L
    private var totalPausedNs: Long = 0L
    @Volatile private var isRecording: Boolean = false
    @Volatile private var isRecordingPaused: Boolean = false

    private var previewWidth: Int = 0
    private var previewHeight: Int = 0
    private var cameraWidth: Int = 1280
    private var cameraHeight: Int = 960
    private var displayRotationDeg: Int = 0
    private var isFrontCamera: Boolean = false

    private var cameraTexId: Int = 0
    private var cameraSurfaceTexture: SurfaceTexture? = null
    private val texMatrix = FloatArray(16)
    @Volatile private var frameAvailable: Boolean = false

    // Offscreen FBO holding the current discrete 8mm film frame (for authentic stepped fps!)
    private var fboId: Int = 0
    private var fboTexId: Int = 0
    private var fboWidth: Int = 0
    private var fboHeight: Int = 0

    // GLSL programs & handles
    private var captureProgram: Int = 0
    private var capPosLoc = 0
    private var capUvLoc = 0
    private var capTexMatrixLoc = 0
    private var capCropScaleLoc = 0
    private var capExtraRotLoc = 0
    private var capTexLoc = 0

    private var filmProgram: Int = 0
    private var filmPosLoc = 0
    private var filmUvLoc = 0
    private var filmTexLoc = 0
    private var filmResLoc = 0
    private var filmStockLoc = 0
    private var filmGateLoc = 0
    private var filmGrainLoc = 0
    private var filmWeaveStrengthLoc = 0
    private var filmColorStrengthLoc = 0
    private var filmSoftnessLoc = 0
    private var filmVignetteLoc = 0
    private var filmGrainSeedLoc = 0
    private var filmWeaveOffsetLoc = 0
    private var filmWeaveAngleLoc = 0
    private var filmExposureLoc = 0
    private var filmSprocketLoc = 0
    private var filmDirtLoc = 0
    private var filmFibersLoc = 0
    private var filmScratchesLoc = 0

    private val simState = FilmSimulationState()
    @Volatile private var params: FilmParameters = FilmParameters()

    private var lastFilmStepNs: Long = 0L
    private var lastRenderNs: Long = 0L
    private var hasCapturedFirstFrame: Boolean = false
    @Volatile private var isAlive: Boolean = true
    private var renderLoopScheduled: Boolean = false

    private val quadVertices: FloatBuffer = createFloatBuffer(
        floatArrayOf(
            -1f, -1f,
             1f, -1f,
            -1f,  1f,
             1f,  1f
        )
    )
    private val quadTexCoords: FloatBuffer = createFloatBuffer(
        floatArrayOf(
            0f, 0f,
            1f, 0f,
            0f, 1f,
            1f, 1f
        )
    )

    private val renderTick = object : Runnable {
        override fun run() {
            renderLoopScheduled = false
            if (!isAlive) return
            try {
                drawFrame()
            } catch (t: Throwable) {
                onError("GL render error: ${t.message}")
            }
            if (isAlive) {
                renderLoopScheduled = true
                // Run output loop at ~30 fps (33ms) for smooth constant-rate video & crisp stepped 16/18fps holds
                val targetIntervalMs = 33L
                val elapsedMs = (System.nanoTime() - lastRenderNs) / 1_000_000L
                val delay = (targetIntervalMs - elapsedMs).coerceIn(4L, 33L)
                glHandler.postDelayed(this, delay)
            }
        }
    }

    fun attachPreviewSurface(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
        glHandler.post {
            if (!isAlive) return@post
            try {
                if (eglCore == null) {
                    val core = EglCore()
                    eglCore = core
                    pbufferSurface = core.createOffscreenSurface(16, 16)
                    core.makeCurrent(pbufferSurface)
                    initGlResources()
                }
                eglCore?.let { core ->
                    if (previewSurface != EGL14.EGL_NO_SURFACE) {
                        core.makeCurrent(pbufferSurface)
                        core.destroySurface(previewSurface)
                        previewSurface = EGL14.EGL_NO_SURFACE
                    }
                    previewSurface = core.createWindowSurface(surfaceTexture)
                    previewWidth = width.coerceAtLeast(1)
                    previewHeight = height.coerceAtLeast(1)
                    startRenderLoopIfNeeded()
                }
            } catch (t: Throwable) {
                onError("Preview EGL setup failed: ${t.message}")
            }
        }
    }

    fun updatePreviewSize(width: Int, height: Int) {
        glHandler.post {
            previewWidth = width.coerceAtLeast(1)
            previewHeight = height.coerceAtLeast(1)
        }
    }

    fun detachPreviewSurface() {
        glHandler.post {
            eglCore?.let { core ->
                if (previewSurface != EGL14.EGL_NO_SURFACE) {
                    if (pbufferSurface != EGL14.EGL_NO_SURFACE) {
                        core.makeCurrent(pbufferSurface)
                    }
                    core.destroySurface(previewSurface)
                    previewSurface = EGL14.EGL_NO_SURFACE
                }
            }
        }
    }

    fun updateCameraInfo(width: Int, height: Int, frontCamera: Boolean, displayRotationDegrees: Int) {
        glHandler.post {
            cameraWidth = width.coerceAtLeast(1)
            cameraHeight = height.coerceAtLeast(1)
            isFrontCamera = frontCamera
            displayRotationDeg = ((displayRotationDegrees % 360) + 360) % 360
        }
    }

    fun updateParameters(newParams: FilmParameters) {
        params = newParams
    }

    fun startRecordingEncoder(surface: Surface, width: Int, height: Int, startTimeNs: Long) {
        glHandler.post {
            val core = eglCore ?: return@post
            if (encoderSurface != EGL14.EGL_NO_SURFACE) {
                core.destroySurface(encoderSurface)
                encoderSurface = EGL14.EGL_NO_SURFACE
            }
            encoderSurface = core.createWindowSurface(surface)
            encoderWidth = width
            encoderHeight = height
            recordingStartNs = startTimeNs
            pauseStartedNs = 0L
            totalPausedNs = 0L
            isRecordingPaused = false
            isRecording = true
        }
    }

    fun setRecordingPaused(paused: Boolean) {
        glHandler.post {
            if (!isRecording) return@post
            if (paused && !isRecordingPaused) {
                isRecordingPaused = true
                pauseStartedNs = System.nanoTime()
            } else if (!paused && isRecordingPaused) {
                totalPausedNs += (System.nanoTime() - pauseStartedNs).coerceAtLeast(0L)
                pauseStartedNs = 0L
                isRecordingPaused = false
            }
        }
    }

    fun stopRecordingEncoder(onComplete: () -> Unit) {
        glHandler.post {
            isRecording = false
            isRecordingPaused = false
            pauseStartedNs = 0L
            totalPausedNs = 0L
            eglCore?.let { core ->
                if (encoderSurface != EGL14.EGL_NO_SURFACE) {
                    if (previewSurface != EGL14.EGL_NO_SURFACE) {
                        core.makeCurrent(previewSurface)
                    } else if (pbufferSurface != EGL14.EGL_NO_SURFACE) {
                        core.makeCurrent(pbufferSurface)
                    }
                    core.destroySurface(encoderSurface)
                    encoderSurface = EGL14.EGL_NO_SURFACE
                }
            }
            onComplete()
        }
    }

    fun release() {
        isAlive = false
        glHandler.removeCallbacksAndMessages(null)
        glHandler.post {
            runCatching {
                cameraSurfaceTexture?.setOnFrameAvailableListener(null)
                cameraSurfaceTexture?.release()
                cameraSurfaceTexture = null
                if (fboId != 0) GLES20.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
                if (fboTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(fboTexId), 0)
                if (cameraTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(cameraTexId), 0)
                if (captureProgram != 0) GLES20.glDeleteProgram(captureProgram)
                if (filmProgram != 0) GLES20.glDeleteProgram(filmProgram)
                eglCore?.let { core ->
                    core.destroySurface(encoderSurface)
                    core.destroySurface(previewSurface)
                    core.destroySurface(pbufferSurface)
                    core.release()
                }
                eglCore = null
            }
            glThread.quitSafely()
        }
    }

    private fun startRenderLoopIfNeeded() {
        if (!renderLoopScheduled && isAlive) {
            renderLoopScheduled = true
            glHandler.post(renderTick)
        }
    }

    private fun initGlResources() {
        captureProgram = Classic8Shader.buildProgram(
            Classic8Shader.VERTEX_CAPTURE,
            Classic8Shader.FRAGMENT_CAPTURE
        )
        capPosLoc = GLES20.glGetAttribLocation(captureProgram, "aPosition")
        capUvLoc = GLES20.glGetAttribLocation(captureProgram, "aTexCoord")
        capTexMatrixLoc = GLES20.glGetUniformLocation(captureProgram, "uTexMatrix")
        capCropScaleLoc = GLES20.glGetUniformLocation(captureProgram, "uCropScale")
        capExtraRotLoc = GLES20.glGetUniformLocation(captureProgram, "uExtraRot")
        capTexLoc = GLES20.glGetUniformLocation(captureProgram, "uCameraTex")

        filmProgram = Classic8Shader.buildProgram(
            Classic8Shader.VERTEX_FILM,
            Classic8Shader.FRAGMENT_FILM
        )
        filmPosLoc = GLES20.glGetAttribLocation(filmProgram, "aPosition")
        filmUvLoc = GLES20.glGetAttribLocation(filmProgram, "aTexCoord")
        filmTexLoc = GLES20.glGetUniformLocation(filmProgram, "uFrameTex")
        filmResLoc = GLES20.glGetUniformLocation(filmProgram, "uResolution")
        filmStockLoc = GLES20.glGetUniformLocation(filmProgram, "uStock")
        filmGateLoc = GLES20.glGetUniformLocation(filmProgram, "uGateFormat")
        filmGrainLoc = GLES20.glGetUniformLocation(filmProgram, "uGrain")
        filmWeaveStrengthLoc = GLES20.glGetUniformLocation(filmProgram, "uWeaveStrength")
        filmColorStrengthLoc = GLES20.glGetUniformLocation(filmProgram, "uColorStrength")
        filmSoftnessLoc = GLES20.glGetUniformLocation(filmProgram, "uSoftness")
        filmVignetteLoc = GLES20.glGetUniformLocation(filmProgram, "uVignette")
        filmGrainSeedLoc = GLES20.glGetUniformLocation(filmProgram, "uGrainSeed")
        filmWeaveOffsetLoc = GLES20.glGetUniformLocation(filmProgram, "uWeaveOffset")
        filmWeaveAngleLoc = GLES20.glGetUniformLocation(filmProgram, "uWeaveAngle")
        filmExposureLoc = GLES20.glGetUniformLocation(filmProgram, "uExposureMul")
        filmSprocketLoc = GLES20.glGetUniformLocation(filmProgram, "uSprocketOffset")
        filmDirtLoc = GLES20.glGetUniformLocation(filmProgram, "uDirtBlobs")
        filmFibersLoc = GLES20.glGetUniformLocation(filmProgram, "uFibers")
        filmScratchesLoc = GLES20.glGetUniformLocation(filmProgram, "uScratches")

        // Create external OES texture for Camera2
        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        cameraTexId = texIds[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        val st = SurfaceTexture(cameraTexId)
        st.setOnFrameAvailableListener({ frameAvailable = true }, glHandler)
        cameraSurfaceTexture = st

        ensureFbo(960, 720)
        onCameraSurfaceReady(st)
    }

    private fun ensureFbo(width: Int, height: Int) {
        if (fboId != 0 && fboWidth == width && fboHeight == height) return
        if (fboId != 0) GLES20.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
        if (fboTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(fboTexId), 0)

        fboWidth = width.coerceAtLeast(64)
        fboHeight = height.coerceAtLeast(64)

        val tex = IntArray(1)
        GLES20.glGenTextures(1, tex, 0)
        fboTexId = tex[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTexId)
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA,
            fboWidth, fboHeight, 0,
            GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null
        )
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        val fbo = IntArray(1)
        GLES20.glGenFramebuffers(1, fbo, 0)
        fboId = fbo[0]
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
        GLES20.glFramebufferTexture2D(
            GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
            GLES20.GL_TEXTURE_2D, fboTexId, 0
        )
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
    }

    private fun drawFrame() {
        val core = eglCore ?: return
        val st = cameraSurfaceTexture ?: return
        val nowNs = System.nanoTime()
        lastRenderNs = nowNs

        val currentParams = params

        // Target FBO matches active output aspect ratio (and resolution while recording)
        val targetW: Int
        val targetH: Int
        if (isRecording && encoderWidth > 0 && encoderHeight > 0) {
            targetW = encoderWidth
            targetH = encoderHeight
        } else {
            val aspect = if (previewWidth > 0 && previewHeight > 0) {
                previewWidth.toFloat() / previewHeight.toFloat()
            } else 0.75f
            if (aspect >= 1f) {
                targetW = 1080
                targetH = (1080f / aspect).toInt().coerceAtLeast(360)
            } else {
                targetH = 1080
                targetW = (1080f * aspect).toInt().coerceAtLeast(360)
            }
        }

        // Always pull latest camera texture buffer if available so Camera2 queue never stalls
        var updatedCamera = false
        if (frameAvailable) {
            frameAvailable = false
            runCatching {
                val activeSurface = if (previewSurface != EGL14.EGL_NO_SURFACE) previewSurface else pbufferSurface
                core.makeCurrent(activeSurface)
                st.updateTexImage()
                st.getTransformMatrix(texMatrix)
                updatedCamera = true
            }
        }

        // Step the discrete 8mm film frame at 12 / 16 / 18 / 24 fps!
        val stepIntervalNs = 1_000_000_000L / currentParams.fps.coerceIn(12, 24)
        val shouldStepFilm = !hasCapturedFirstFrame || (nowNs - lastFilmStepNs >= stepIntervalNs)

        if (shouldStepFilm && (updatedCamera || hasCapturedFirstFrame)) {
            val dtSec = if (lastFilmStepNs == 0L) 1f / currentParams.fps else {
                (nowNs - lastFilmStepNs) / 1_000_000_000f
            }
            lastFilmStepNs = nowNs
            simState.step(currentParams, dtSec)

            val activeSurface = if (previewSurface != EGL14.EGL_NO_SURFACE) previewSurface else pbufferSurface
            core.makeCurrent(activeSurface)
            ensureFbo(targetW, targetH)
            renderCameraToFbo(targetW, targetH)
            hasCapturedFirstFrame = true
        }

        if (!hasCapturedFirstFrame) return

        // 1) Draw held film frame to live viewfinder
        if (previewSurface != EGL14.EGL_NO_SURFACE) {
            core.makeCurrent(previewSurface)
            GLES20.glViewport(0, 0, previewWidth, previewHeight)
            renderFilmPass(previewWidth, previewHeight, currentParams)
            core.swapBuffers(previewSurface)
        }

        // 2) Draw held film frame to hardware MediaCodec encoder Surface
        if (isRecording && !isRecordingPaused && encoderSurface != EGL14.EGL_NO_SURFACE) {
            core.makeCurrent(encoderSurface)
            GLES20.glViewport(0, 0, encoderWidth, encoderHeight)
            renderFilmPass(encoderWidth, encoderHeight, currentParams)
            val ptsNs = (nowNs - recordingStartNs - totalPausedNs).coerceAtLeast(0L)
            core.setPresentationTime(encoderSurface, ptsNs)
            core.swapBuffers(encoderSurface)
            onEncoderFrameDrawn()
        }
    }

    private fun renderCameraToFbo(outW: Int, outH: Int) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
        GLES20.glViewport(0, 0, outW, outH)
        GLES20.glUseProgram(captureProgram)

        // Compute aspect-ratio center-crop scaling cleanly for the active surface orientation
        val dstAspect = outW.toFloat() / outH.toFloat()
        val isPortraitDisplay = displayRotationDeg == 0 || displayRotationDeg == 180
        // Camera2 preview buffers are natively landscape (cameraWidth x cameraHeight)
        val srcAspect = if (isPortraitDisplay) {
            cameraHeight.toFloat() / cameraWidth.toFloat()
        } else {
            cameraWidth.toFloat() / cameraHeight.toFloat()
        }

        var cropX = 1f
        var cropY = 1f
        if (dstAspect > srcAspect) {
            cropY = srcAspect / dstAspect
        } else {
            cropX = dstAspect / srcAspect
        }
        // Android Camera2 SurfaceTexture transform matrix already handles front-camera mirroring.

        // SurfaceTexture.getTransformMatrix already accounts for sensorOrientation relative to
        // natural portrait display (0 deg). When the user rotates the phone, rotate UVs to stay upright.
        val rotDeg = when (displayRotationDeg) {
            90 -> 90.0
            180 -> 180.0
            270 -> -90.0
            else -> 0.0
        }
        val rotRad = Math.toRadians(rotDeg)
        val rotMat = floatArrayOf(
            cos(rotRad).toFloat(), sin(rotRad).toFloat(),
            -sin(rotRad).toFloat(), cos(rotRad).toFloat()
        )

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexId)
        GLES20.glUniform1i(capTexLoc, 0)
        GLES20.glUniformMatrix4fv(capTexMatrixLoc, 1, false, texMatrix, 0)
        GLES20.glUniform2f(capCropScaleLoc, cropX, cropY)
        GLES20.glUniformMatrix2fv(capExtraRotLoc, 1, false, rotMat, 0)

        GLES20.glEnableVertexAttribArray(capPosLoc)
        GLES20.glVertexAttribPointer(capPosLoc, 2, GLES20.GL_FLOAT, false, 0, quadVertices)
        GLES20.glEnableVertexAttribArray(capUvLoc)
        GLES20.glVertexAttribPointer(capUvLoc, 2, GLES20.GL_FLOAT, false, 0, quadTexCoords)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(capPosLoc)
        GLES20.glDisableVertexAttribArray(capUvLoc)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
    }

    private fun renderFilmPass(outW: Int, outH: Int, p: FilmParameters) {
        GLES20.glUseProgram(filmProgram)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTexId)
        GLES20.glUniform1i(filmTexLoc, 0)
        GLES20.glUniform2f(filmResLoc, outW.toFloat(), outH.toFloat())
        GLES20.glUniform1i(filmStockLoc, p.stock.id)
        GLES20.glUniform1i(filmGateLoc, p.gateFormat.id)

        GLES20.glUniform1f(filmGrainLoc, p.grain)
        GLES20.glUniform1f(filmWeaveStrengthLoc, p.weave)
        GLES20.glUniform1f(filmColorStrengthLoc, p.colorStrength)
        GLES20.glUniform1f(filmSoftnessLoc, p.softness)
        GLES20.glUniform1f(filmVignetteLoc, p.vignette)

        GLES20.glUniform1f(filmGrainSeedLoc, simState.grainSeed)
        GLES20.glUniform2f(filmWeaveOffsetLoc, simState.weaveX, simState.weaveY)
        GLES20.glUniform1f(filmWeaveAngleLoc, simState.weaveAngle)
        GLES20.glUniform1f(filmExposureLoc, simState.exposureMul)
        GLES20.glUniform1f(filmSprocketLoc, simState.sprocketOffset)

        GLES20.glUniform4fv(filmDirtLoc, 4, simState.dirtBlobs, 0)
        GLES20.glUniform4fv(filmFibersLoc, 2, simState.fibers, 0)
        GLES20.glUniform4fv(filmScratchesLoc, 3, simState.scratches, 0)

        GLES20.glEnableVertexAttribArray(filmPosLoc)
        GLES20.glVertexAttribPointer(filmPosLoc, 2, GLES20.GL_FLOAT, false, 0, quadVertices)
        GLES20.glEnableVertexAttribArray(filmUvLoc)
        GLES20.glVertexAttribPointer(filmUvLoc, 2, GLES20.GL_FLOAT, false, 0, quadTexCoords)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(filmPosLoc)
        GLES20.glDisableVertexAttribArray(filmUvLoc)
    }

    private fun createFloatBuffer(data: FloatArray): FloatBuffer {
        return ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(data)
                position(0)
            }
    }
}
