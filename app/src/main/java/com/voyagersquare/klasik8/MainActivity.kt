package com.voyagersquare.klasik8

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.view.Surface
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.content.ContextCompat
import com.voyagersquare.klasik8.camera.Camera2Controller
import com.voyagersquare.klasik8.camera.CameraCapabilities
import com.voyagersquare.klasik8.camera.SoundFeedback
import com.voyagersquare.klasik8.camera.VideoRecorderEngine
import com.voyagersquare.klasik8.data.FilmParameters
import com.voyagersquare.klasik8.data.GateFormat
import com.voyagersquare.klasik8.data.MediaGalleryStore
import com.voyagersquare.klasik8.data.RecordedClip
import com.voyagersquare.klasik8.data.SettingsStore
import com.voyagersquare.klasik8.gl.Classic8Renderer
import com.voyagersquare.klasik8.ui.CameraScreen
import com.voyagersquare.klasik8.ui.FilmLabSheet
import com.voyagersquare.klasik8.ui.GallerySheet
import com.voyagersquare.klasik8.ui.theme.Klasik8Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private lateinit var settingsStore: SettingsStore
    private var renderer: Classic8Renderer? = null
    private var cameraController: Camera2Controller? = null
    @Volatile private var activeRecorder: VideoRecorderEngine? = null

    private var cameraSizeW = 1440
    private var cameraSizeH = 1080
    private var cameraIsFront = false

    private var onUiRecordingStopped: ((String?) -> Unit)? = null
    private var onUiStatusMessage: ((String) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        settingsStore = SettingsStore(this)

        setContent {
            Klasik8Theme {
                val scope = rememberCoroutineScope()
                val config = LocalConfiguration.current
                val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE

                var hasCameraPermission by remember {
                    mutableStateOf(
                        ContextCompat.checkSelfPermission(
                            this, Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED
                    )
                }

                var params by remember { mutableStateOf(settingsStore.load()) }
                var customPresets by remember { mutableStateOf(settingsStore.loadCustomPresets()) }
                var capabilities by remember { mutableStateOf(CameraCapabilities()) }
                var isRecording by remember { mutableStateOf(false) }
                var isPaused by remember { mutableStateOf(false) }
                var recordingElapsedSec by remember { mutableLongStateOf(0L) }
                var currentZoom by remember { mutableStateOf(1.0f) }
                var currentEv by remember { mutableIntStateOf(0) }
                var torchEnabled by remember { mutableStateOf(false) }
                var showFilmLab by remember { mutableStateOf(false) }
                var showGallery by remember { mutableStateOf(false) }
                var clips by remember { mutableStateOf<List<RecordedClip>>(emptyList()) }
                var latestThumb by remember { mutableStateOf<Bitmap?>(null) }
                var statusBanner by remember { mutableStateOf<String?>(null) }

                fun showBanner(msg: String) {
                    statusBanner = msg
                    scope.launch {
                        delay(2600)
                        if (statusBanner == msg) statusBanner = null
                    }
                }

                fun refreshGallery() {
                    scope.launch {
                        val loaded = withContext(Dispatchers.IO) { MediaGalleryStore.loadClips(this@MainActivity) }
                        clips = loaded
                        latestThumb = loaded.firstOrNull()?.let { first ->
                            withContext(Dispatchers.IO) {
                                MediaGalleryStore.loadThumbnail(this@MainActivity, first.uri, 160, 160)
                            }
                        }
                    }
                }

                val camPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    hasCameraPermission = granted
                    if (granted) {
                        cameraController?.reopenIfNeeded()
                        refreshGallery()
                    }
                }

                val micPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    if (!granted) {
                        showBanner("Mikrofon nije odobren — snimam nijemo.")
                    }
                }

                val glRenderer = remember {
                    Classic8Renderer(
                        onCameraSurfaceReady = { st ->
                            if (ContextCompat.checkSelfPermission(
                                    this@MainActivity, Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                            ) {
                                cameraController?.attachSurfaceTexture(st)
                            } else {
                                // Store surface texture so reopening after grant works immediately
                                cameraController?.let { ctrl ->
                                    runOnUiThread {
                                        if (hasCameraPermission) ctrl.attachSurfaceTexture(st)
                                    }
                                }
                            }
                        },
                        onEncoderFrameDrawn = {
                            activeRecorder?.drainVideo(endOfStream = false)
                        },
                        onError = { err ->
                            runOnUiThread { showBanner(err) }
                        }
                    ).also {
                        it.updateParameters(params)
                        renderer = it
                    }
                }

                val camController = remember {
                    Camera2Controller(
                        context = this@MainActivity,
                        onCapabilitiesChanged = { caps ->
                            runOnUiThread { capabilities = caps }
                        },
                        onCameraOpened = { w, h, front ->
                            cameraSizeW = w
                            cameraSizeH = h
                            cameraIsFront = front
                            glRenderer.updateCameraInfo(w, h, front, currentDisplayRotationDeg())
                        },
                        onError = { err ->
                            runOnUiThread { showBanner(err) }
                        }
                    ).also { cameraController = it }
                }

                // Keep GL renderer updated whenever display orientation changes
                LaunchedEffect(config.orientation) {
                    glRenderer.updateCameraInfo(
                        cameraSizeW, cameraSizeH, cameraIsFront, currentDisplayRotationDeg()
                    )
                }

                // Keep parameters synced to GL renderer & persisted
                LaunchedEffect(params) {
                    glRenderer.updateParameters(params)
                    settingsStore.save(params)
                }

                // Load gallery clips on startup
                LaunchedEffect(hasCameraPermission) {
                    if (hasCameraPermission) {
                        refreshGallery()
                    }
                }

                // Elapsed recording timer (pauses cleanly while recording is paused!)
                LaunchedEffect(isRecording) {
                    if (isRecording) recordingElapsedSec = 0L
                }
                LaunchedEffect(isRecording, isPaused) {
                    while (isRecording && !isPaused) {
                        delay(1000)
                        recordingElapsedSec++
                    }
                }

                // Wire callbacks for onPause safety stop
                LaunchedEffect(Unit) {
                    onUiRecordingStopped = { msg ->
                        isRecording = false
                        isPaused = false
                        msg?.let { showBanner(it) }
                        refreshGallery()
                    }
                    onUiStatusMessage = { msg -> showBanner(msg) }
                }

                DisposableEffect(Unit) {
                    onDispose {
                        stopRecordingSafe()
                        camController.release()
                        glRenderer.release()
                    }
                }

                CameraScreen(
                    hasCameraPermission = hasCameraPermission,
                    renderer = glRenderer,
                    params = params,
                    capabilities = capabilities,
                    isRecording = isRecording,
                    isPaused = isPaused,
                    recordingElapsedSec = recordingElapsedSec,
                    currentZoom = currentZoom,
                    currentEv = currentEv,
                    torchEnabled = torchEnabled,
                    isLandscape = isLandscape,
                    latestThumbnail = latestThumb,
                    statusBanner = statusBanner,
                    onRequestPermission = {
                        camPermissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    onParamsChange = { updated ->
                        if (updated.audioMode.needsMicPermission &&
                            ContextCompat.checkSelfPermission(
                                this@MainActivity, Manifest.permission.RECORD_AUDIO
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                        params = updated
                    },
                    onRecordToggle = {
                        if (isRecording) {
                            stopRecordingSafe()
                        } else {
                            val effectiveAudio = if (params.audioMode.needsMicPermission &&
                                ContextCompat.checkSelfPermission(
                                    this@MainActivity, Manifest.permission.RECORD_AUDIO
                                ) != PackageManager.PERMISSION_GRANTED
                            ) {
                                com.voyagersquare.klasik8.data.AudioMode.SILENT
                            } else {
                                params.audioMode
                            }
                            val started = startRecording(params.copy(audioMode = effectiveAudio), isLandscape)
                            if (started) {
                                isRecording = true
                                isPaused = false
                                SoundFeedback.playShutterClick(start = true)
                            } else {
                                showBanner("Pokretanje snimanja nije uspjelo.")
                            }
                        }
                    },
                    onPauseToggle = {
                        if (isRecording) {
                            val nextPaused = !isPaused
                            isPaused = nextPaused
                            glRenderer.setRecordingPaused(nextPaused)
                            activeRecorder?.setPaused(nextPaused)
                            SoundFeedback.playShutterClick(start = !nextPaused)
                        }
                    },
                    onZoomSelected = { z ->
                        currentZoom = z
                        camController.setZoom(z)
                    },
                    onEvChange = { ev ->
                        currentEv = ev
                        camController.setEv(ev)
                    },
                    onTorchToggle = {
                        torchEnabled = !torchEnabled
                        camController.setTorch(torchEnabled)
                    },
                    onSwitchCamera = {
                        torchEnabled = false
                        currentZoom = 1.0f
                        currentEv = 0
                        camController.switchCamera()
                    },
                    onTapFocus = { nx, ny ->
                        camController.focusAt(nx, ny)
                    },
                    onOpenFilmLab = { showFilmLab = true },
                    onOpenGallery = {
                        refreshGallery()
                        showGallery = true
                    }
                )

                if (showFilmLab) {
                    FilmLabSheet(
                        params = params,
                        customPresets = customPresets,
                        onParamsChange = { updated ->
                            if (updated.audioMode.needsMicPermission &&
                                ContextCompat.checkSelfPermission(
                                    this@MainActivity, Manifest.permission.RECORD_AUDIO
                                ) != PackageManager.PERMISSION_GRANTED
                            ) {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                            params = updated
                        },
                        onSaveCustomPreset = { name, currentParams ->
                            val existingIndex = customPresets.indexOfFirst {
                                it.name.equals(name, ignoreCase = true)
                            }
                            val updatedList = if (existingIndex >= 0) {
                                customPresets.toMutableList().apply {
                                    this[existingIndex] = this[existingIndex].copy(
                                        name = name,
                                        params = currentParams
                                    )
                                }
                            } else {
                                customPresets + com.voyagersquare.klasik8.data.SavedPreset(
                                    id = "p_${System.currentTimeMillis()}",
                                    name = name,
                                    params = currentParams
                                )
                            }
                            customPresets = updatedList
                            settingsStore.saveCustomPresets(updatedList)
                            showBanner("Preset „$name“ spremljen.")
                        },
                        onUpdateCustomPreset = { id, currentParams ->
                            val targetName = customPresets.firstOrNull { it.id == id }?.name ?: "Preset"
                            val updatedList = customPresets.map {
                                if (it.id == id) it.copy(params = currentParams) else it
                            }
                            customPresets = updatedList
                            settingsStore.saveCustomPresets(updatedList)
                            showBanner("Preset „$targetName“ ažuriran.")
                        },
                        onDeleteCustomPreset = { id ->
                            val targetName = customPresets.firstOrNull { it.id == id }?.name ?: "Preset"
                            val updatedList = customPresets.filterNot { it.id == id }
                            customPresets = updatedList
                            settingsStore.saveCustomPresets(updatedList)
                            showBanner("Preset „$targetName“ obrisan.")
                        },
                        onDismiss = { showFilmLab = false }
                    )
                }

                if (showGallery) {
                    GallerySheet(
                        clips = clips,
                        onDeleteClip = { clip ->
                            scope.launch {
                                val deleted = withContext(Dispatchers.IO) {
                                    MediaGalleryStore.deleteClip(this@MainActivity, clip.uri)
                                }
                                if (deleted) {
                                    showBanner("Snimka obrisana.")
                                    refreshGallery()
                                }
                            }
                        },
                        onDismiss = { showGallery = false }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            cameraController?.reopenIfNeeded()
        }
    }

    override fun onPause() {
        if (activeRecorder != null) {
            stopRecordingSafe()
        }
        cameraController?.close()
        super.onPause()
    }

    private fun startRecording(params: FilmParameters, isLandscape: Boolean): Boolean {
        val r = renderer ?: return false
        val shortEdge = params.resolution.shortEdgePx
        val (outW, outH) = computeOutputDimensions(
            gate = params.gateFormat,
            shortEdge = shortEdge,
            isLandscape = isLandscape,
            lockLandscape4x3 = params.lockLandscape4x3
        )
        val recorder = VideoRecorderEngine(
            context = this,
            width = outW,
            height = outH,
            bitrateBps = params.resolution.bitrateBps,
            audioMode = params.audioMode,
            filmFps = params.fps,
            stockCode = params.stock.code
        )
        if (!recorder.prepare()) {
            return false
        }
        val surface = recorder.inputSurface ?: run {
            recorder.abort()
            return false
        }
        activeRecorder = recorder
        r.startRecordingEncoder(surface, outW, outH, System.nanoTime())
        return true
    }

    private fun stopRecordingSafe() {
        val recorder = activeRecorder ?: return
        val r = renderer ?: run {
            activeRecorder = null
            recorder.finish()
            return
        }
        SoundFeedback.playShutterClick(start = false)
        r.stopRecordingEncoder {
            activeRecorder = null
            val saved = recorder.finish()
            runOnUiThread {
                val msg = if (saved != null) "Spremljeno u Movies/Klasik8" else "Greška pri spremanju videa."
                onUiRecordingStopped?.invoke(msg)
            }
        }
    }

    private fun computeOutputDimensions(
        gate: GateFormat,
        shortEdge: Int,
        isLandscape: Boolean,
        lockLandscape4x3: Boolean
    ): Pair<Int, Int> {
        val evenShort = (shortEdge / 8) * 8
        if (gate == GateFormat.SQUARE_1_1) {
            return evenShort to evenShort
        }
        val isWide = gate == GateFormat.WIDE_16_9
        val ratio = if (isWide) 16.0 / 9.0 else 4.0 / 3.0
        val longEdge = ((shortEdge * ratio).toInt() + 4) / 8 * 8
        return when {
            lockLandscape4x3 && !isWide -> longEdge to evenShort
            isLandscape -> longEdge to evenShort
            else -> evenShort to longEdge
        }
    }

    @Suppress("DEPRECATION")
    private fun currentDisplayRotationDeg(): Int {
        val rot = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            display?.rotation ?: Surface.ROTATION_0
        } else {
            windowManager.defaultDisplay.rotation
        }
        return when (rot) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
    }
}
