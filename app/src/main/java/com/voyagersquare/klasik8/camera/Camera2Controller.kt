package com.voyagersquare.klasik8.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.MeteringRectangle
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Range
import android.util.Size
import android.view.Surface
import kotlin.math.abs

data class CameraCapabilities(
    val minZoom: Float = 1.0f,
    val maxZoom: Float = 4.0f,
    val minEv: Int = -6,
    val maxEv: Int = 6,
    val evStep: Float = 0.33f,
    val hasFlash: Boolean = false,
    val hasFrontCamera: Boolean = true,
    val quickZoomStops: List<Float> = listOf(1.0f, 2.0f)
)

class Camera2Controller(
    private val context: Context,
    private val onCapabilitiesChanged: (CameraCapabilities) -> Unit,
    private val onCameraOpened: (width: Int, height: Int, isFront: Boolean) -> Unit,
    private val onError: (String) -> Unit
) {
    private val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val bgThread = HandlerThread("Klasik8-Cam2").apply { start() }
    private val bgHandler = Handler(bgThread.looper)

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewRequestBuilder: CaptureRequest.Builder? = null
    private var previewSurface: Surface? = null
    private var targetSurfaceTexture: SurfaceTexture? = null

    private var useFrontCamera: Boolean = false
    private var currentZoom: Float = 1.0f
    private var currentEv: Int = 0
    private var torchEnabled: Boolean = false
    private var capabilities: CameraCapabilities = CameraCapabilities()
    private var currentCharacteristics: CameraCharacteristics? = null
    private var activeSize: Size = Size(1440, 1080)

    fun attachSurfaceTexture(surfaceTexture: SurfaceTexture) {
        bgHandler.post {
            targetSurfaceTexture = surfaceTexture
            openCameraInternal()
        }
    }

    fun switchCamera() {
        bgHandler.post {
            useFrontCamera = !useFrontCamera
            torchEnabled = false
            currentZoom = 1.0f
            currentEv = 0
            closeCameraInternal()
            openCameraInternal()
        }
    }

    fun reopenIfNeeded() {
        bgHandler.post {
            if (cameraDevice == null && targetSurfaceTexture != null) {
                openCameraInternal()
            }
        }
    }

    fun close() {
        bgHandler.post {
            closeCameraInternal()
        }
    }

    fun setZoom(zoom: Float) {
        bgHandler.post {
            currentZoom = zoom.coerceIn(capabilities.minZoom, capabilities.maxZoom)
            applyZoomToBuilder()
            updateRepeatingRequest()
        }
    }

    fun setEv(evIndex: Int) {
        bgHandler.post {
            currentEv = evIndex.coerceIn(capabilities.minEv, capabilities.maxEv)
            previewRequestBuilder?.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, currentEv)
            updateRepeatingRequest()
        }
    }

    fun setTorch(enabled: Boolean) {
        bgHandler.post {
            if (!capabilities.hasFlash || useFrontCamera) return@post
            torchEnabled = enabled
            previewRequestBuilder?.set(
                CaptureRequest.FLASH_MODE,
                if (enabled) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
            )
            updateRepeatingRequest()
        }
    }

    fun focusAt(normX: Float, normY: Float) {
        bgHandler.post {
            val builder = previewRequestBuilder ?: return@post
            val session = captureSession ?: return@post
            val chars = currentCharacteristics ?: return@post
            val activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return@post

            val maxAfRegions = chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0
            val maxAeRegions = chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0

            val boxW = (activeArray.width() * 0.14f).toInt().coerceAtLeast(32)
            val boxH = (activeArray.height() * 0.14f).toInt().coerceAtLeast(32)
            val cx = (normX.coerceIn(0.08f, 0.92f) * activeArray.width()).toInt()
            val cy = (normY.coerceIn(0.08f, 0.92f) * activeArray.height()).toInt()
            val left = (cx - boxW / 2).coerceIn(0, activeArray.width() - boxW)
            val top = (cy - boxH / 2).coerceIn(0, activeArray.height() - boxH)
            val rect = MeteringRectangle(left, top, boxW, boxH, MeteringRectangle.METERING_WEIGHT_MAX - 1)

            if (maxAfRegions > 0) {
                builder.set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(rect))
            }
            if (maxAeRegions > 0) {
                builder.set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(rect))
            }
            builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
            builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START)

            runCatching {
                session.capture(builder.build(), null, bgHandler)
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_IDLE)
                builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                session.setRepeatingRequest(builder.build(), null, bgHandler)
            }
        }
    }

    fun release() {
        bgHandler.post {
            closeCameraInternal()
            targetSurfaceTexture = null
            bgThread.quitSafely()
        }
    }

    private fun findCameraId(front: Boolean): String? {
        val desiredFacing = if (front) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        return manager.cameraIdList.firstOrNull { id ->
            val chars = manager.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.LENS_FACING) == desiredFacing
        } ?: manager.cameraIdList.firstOrNull()
    }

    private fun hasCameraFacing(facing: Int): Boolean {
        return manager.cameraIdList.any { id ->
            manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == facing
        }
    }

    @SuppressLint("MissingPermission")
    private fun openCameraInternal() {
        val st = targetSurfaceTexture ?: return
        val cameraId = findCameraId(useFrontCamera)
        if (cameraId == null) {
            onError("Kamera nije pronađena na uređaju.")
            return
        }

        try {
            val chars = manager.getCameraCharacteristics(cameraId)
            currentCharacteristics = chars

            val zoomRange = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            } else null
            val minZ = zoomRange?.lower ?: 1.0f
            val maxZ = (zoomRange?.upper ?: 4.0f).coerceAtMost(8.0f)
            val stops = buildList {
                if (minZ <= 0.72f) add(0.6f)
                add(1.0f)
                if (maxZ >= 2.0f) add(2.0f)
                if (maxZ >= 3.0f) add(3.0f)
            }

            val evRange = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE) ?: Range(0, 0)
            val evStep = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toFloat() ?: 0.33f
            val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true

            capabilities = CameraCapabilities(
                minZoom = minZ,
                maxZoom = maxZ,
                minEv = evRange.lower.coerceAtLeast(-12),
                maxEv = evRange.upper.coerceAtMost(12),
                evStep = evStep,
                hasFlash = hasFlash && !useFrontCamera,
                hasFrontCamera = hasCameraFacing(CameraCharacteristics.LENS_FACING_FRONT),
                quickZoomStops = stops
            )
            onCapabilitiesChanged(capabilities)

            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val sizes = map?.getOutputSizes(SurfaceTexture::class.java)?.toList().orEmpty()
            activeSize = chooseOptimalPreviewSize(sizes)
            st.setDefaultBufferSize(activeSize.width, activeSize.height)

            val actualFront = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
            onCameraOpened(activeSize.width, activeSize.height, actualFront)

            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    createPreviewSession(camera, st, chars)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    cameraDevice = null
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    cameraDevice = null
                    onError("Greška kamere ($error)")
                }
            }, bgHandler)
        } catch (se: SecurityException) {
            onError("Dozvola za kameru nije odobrena.")
        } catch (t: Throwable) {
            onError("Otvaranje kamere nije uspjelo: ${t.message}")
        }
    }

    private fun chooseOptimalPreviewSize(sizes: List<Size>): Size {
        if (sizes.isEmpty()) return Size(1440, 1080)
        // Prefer crisp 4:3 sizes around 1440x1080 or 1280x960 (ideal native match for Regular 8mm gate!)
        val fourByThree = sizes.filter { s ->
            val r = s.width.toFloat() / s.height.toFloat()
            abs(r - 4f / 3f) < 0.08f && s.width in 960..1920
        }.sortedBy { abs(it.width - 1440) }
        if (fourByThree.isNotEmpty()) return fourByThree.first()

        // Fallback to any good HD/FHD size
        val goodHd = sizes.filter { it.width in 960..1920 && it.height in 720..1440 }
            .sortedBy { abs(it.width - 1440) }
        return goodHd.firstOrNull() ?: sizes.maxByOrNull { it.width * it.height } ?: Size(1280, 960)
    }

    private fun createPreviewSession(
        camera: CameraDevice,
        surfaceTexture: SurfaceTexture,
        chars: CameraCharacteristics
    ) {
        val surface = Surface(surfaceTexture)
        previewSurface = surface

        val builder = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
            addTarget(surface)
            set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, currentEv)
            // Keep video stabilization OFF so our authentic 8mm mechanical weave feels real
            // and the framing doesn't fight the sensor crop!
            set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF)
            // Prefer steady 30 fps camera input
            val fpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            val bestRange = fpsRanges?.firstOrNull { it.lower == 30 && it.upper == 30 }
                ?: fpsRanges?.filter { it.upper == 30 }?.maxByOrNull { it.lower }
            if (bestRange != null) {
                set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, bestRange)
            }
        }
        previewRequestBuilder = builder
        applyZoomToBuilder()

        @Suppress("DEPRECATION")
        camera.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                if (cameraDevice == null) return
                captureSession = session
                updateRepeatingRequest()
            }

            override fun onConfigureFailed(session: CameraCaptureSession) {
                onError("Konfiguracija kamera sesije nije uspjela.")
            }
        }, bgHandler)
    }

    private fun applyZoomToBuilder() {
        val builder = previewRequestBuilder ?: return
        val chars = currentCharacteristics ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, currentZoom)
        } else {
            val active = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return
            val w = (active.width() / currentZoom).toInt()
            val h = (active.height() / currentZoom).toInt()
            val x = (active.width() - w) / 2
            val y = (active.height() - h) / 2
            builder.set(CaptureRequest.SCALER_CROP_REGION, android.graphics.Rect(x, y, x + w, y + h))
        }
    }

    private fun updateRepeatingRequest() {
        val session = captureSession ?: return
        val builder = previewRequestBuilder ?: return
        runCatching {
            session.setRepeatingRequest(builder.build(), null, bgHandler)
        }
    }

    private fun closeCameraInternal() {
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { previewSurface?.release() }
        previewSurface = null
        previewRequestBuilder = null
    }
}
