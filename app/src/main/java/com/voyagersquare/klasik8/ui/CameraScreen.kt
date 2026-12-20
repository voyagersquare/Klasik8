package com.voyagersquare.klasik8.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voyagersquare.klasik8.R
import com.voyagersquare.klasik8.camera.CameraCapabilities
import com.voyagersquare.klasik8.data.FilmParameters
import com.voyagersquare.klasik8.data.FilmStock
import com.voyagersquare.klasik8.data.GateFormat
import com.voyagersquare.klasik8.gl.Classic8Renderer
import com.voyagersquare.klasik8.ui.theme.KlasikPalette
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun CameraScreen(
    hasCameraPermission: Boolean,
    renderer: Classic8Renderer,
    params: FilmParameters,
    capabilities: CameraCapabilities,
    isRecording: Boolean,
    isPaused: Boolean,
    recordingElapsedSec: Long,
    currentZoom: Float,
    currentEv: Int,
    torchEnabled: Boolean,
    isLandscape: Boolean,
    latestThumbnail: Bitmap?,
    statusBanner: String?,
    onRequestPermission: () -> Unit,
    onParamsChange: (FilmParameters) -> Unit,
    onRecordToggle: () -> Unit,
    onPauseToggle: () -> Unit,
    onZoomSelected: (Float) -> Unit,
    onEvChange: (Int) -> Unit,
    onTorchToggle: () -> Unit,
    onSwitchCamera: () -> Unit,
    onTapFocus: (Float, Float) -> Unit,
    onOpenFilmLab: () -> Unit,
    onOpenGallery: () -> Unit
) {
    if (!hasCameraPermission) {
        PermissionScreen(onRequestPermission = onRequestPermission)
        return
    }

    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var showFocusUi by remember { mutableStateOf(false) }
    var viewfinderSize by remember { mutableStateOf(IntSize(1, 1)) }

    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            showFocusUi = true
            delay(1800)
            showFocusUi = false
        }
    }

    // Viewfinder aspect matches actual recorded video geometry
    val targetAspect = remember(params.gateFormat, params.lockLandscape4x3, isLandscape) {
        when (params.gateFormat) {
            GateFormat.SQUARE_1_1 -> 1f
            GateFormat.WIDE_16_9 -> if (isLandscape) 16f / 9f else 9f / 16f
            else -> if (params.lockLandscape4x3 || isLandscape) 4f / 3f else 3f / 4f
        }
    }

    // Blinking REC lamp
    val infinite = rememberInfiniteTransition(label = "rec_blink")
    val recAlpha by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rec_alpha"
    )

    // Authentic Regular 8mm film consumption: 264 frames per meter!
    val metersUsed = (recordingElapsedSec * params.fps) / 264.0
    val timerText = formatTimer(recordingElapsedSec)
    val metersText = String.format(Locale.US, "%.1fm", metersUsed)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF141210), KlasikPalette.BodyBlack, Color(0xFF0A0908))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // --- TOP VINTAGE CAMERA PLATE (clean — FPS badge moved to bottom row left of REC) ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .alpha(
                                when {
                                    isRecording && !isPaused -> recAlpha
                                    isRecording && isPaused -> 0.95f
                                    else -> 0.35f
                                }
                            )
                            .clip(CircleShape)
                            .background(
                                if (isRecording && !isPaused) KlasikPalette.RecRedGlow
                                else KlasikPalette.AmberLamp
                            )
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = when {
                                isRecording && isPaused -> "PAUZA  $timerText"
                                isRecording -> "REC  $timerText"
                                else -> "KLASIK 8"
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.8.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            color = when {
                                isRecording && isPaused -> KlasikPalette.AmberLamp
                                isRecording -> KlasikPalette.RecRedGlow
                                else -> KlasikPalette.Cream
                            }
                        )
                        Text(
                            text = if (isRecording) "$metersText  •  ${params.stock.code}"
                            else "${params.gateFormat.shortLabel}  •  ${params.resolution.shortLabel}  •  ${params.audioMode.shortLabel}",
                            fontSize = 9.sp,
                            letterSpacing = 0.8.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = KlasikPalette.CreamMuted
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (capabilities.hasFlash) {
                        IconButton(onClick = onTorchToggle, modifier = Modifier.size(38.dp)) {
                            Icon(
                                painter = painterResource(
                                    if (torchEnabled) R.drawable.ic_flash_on else R.drawable.ic_flash_off
                                ),
                                contentDescription = "Svjetlo",
                                tint = if (torchEnabled) KlasikPalette.AmberLamp else KlasikPalette.CreamMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    IconButton(onClick = onOpenFilmLab, modifier = Modifier.size(38.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_tune),
                            contentDescription = "Filmski laboratorij",
                            tint = KlasikPalette.Cream,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }

            // --- CENTER LIVE 8MM VIEWFINDER (completely clean — zoom & EV sliders sit underneath) ---
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .aspectRatio(targetAspect)
                        .clip(RoundedCornerShape(6.dp))
                        .border(1.dp, KlasikPalette.MetalBorder.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                        .background(Color.Black)
                        .onSizeChanged { viewfinderSize = it }
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                focusPoint = offset
                                val nx = (offset.x / viewfinderSize.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                val ny = (offset.y / viewfinderSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                onTapFocus(nx, ny)
                            }
                        }
                ) {
                    ViewfinderSurface(
                        renderer = renderer,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Subtle brass focus reticle
                    val density = LocalDensity.current
                    val reticleHalfPx = with(density) { 26.dp.roundToPx() }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showFocusUi && focusPoint != null,
                        enter = fadeIn(tween(140)),
                        exit = fadeOut(tween(420))
                    ) {
                        focusPoint?.let { fp ->
                            Box(
                                modifier = Modifier
                                    .offset {
                                        IntOffset(
                                            (fp.x.roundToInt() - reticleHalfPx)
                                                .coerceIn(0, (viewfinderSize.width - reticleHalfPx * 2).coerceAtLeast(0)),
                                            (fp.y.roundToInt() - reticleHalfPx)
                                                .coerceIn(0, (viewfinderSize.height - reticleHalfPx * 2).coerceAtLeast(0))
                                        )
                                    }
                                    .size(52.dp)
                                    .border(1.5.dp, KlasikPalette.Brass, RoundedCornerShape(3.dp))
                            )
                        }
                    }
                }

                // Status / saved toast banner
                androidx.compose.animation.AnimatedVisibility(
                    visible = statusBanner != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                ) {
                    statusBanner?.let { msg ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(KlasikPalette.MetalDark.copy(alpha = 0.92f))
                                .border(1.dp, KlasikPalette.Brass.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = msg,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = KlasikPalette.Cream
                            )
                        }
                    }
                }
            }

            // --- VINTAGE ZOOM & EV RULER SLIDERS BELOW VIEWFINDER ---
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                // ZOOM slider (tap label to reset to 1.0x)
                val minZ = capabilities.minZoom.coerceAtLeast(0.5f)
                val maxZ = capabilities.maxZoom.coerceAtLeast(minZ + 0.5f)
                RulerControlSlider(
                    label = "ZOOM",
                    valueText = String.format(Locale.US, "%.1f×", currentZoom),
                    value = currentZoom.coerceIn(minZ, maxZ),
                    valueRange = minZ..maxZ,
                    centerTickFraction = if (1.0f in minZ..maxZ) (1.0f - minZ) / (maxZ - minZ) else null,
                    onLabelClick = { onZoomSelected(1.0f.coerceIn(minZ, maxZ)) },
                    onValueChange = onZoomSelected
                )

                // EV exposure compensation slider (tap label to reset to 0.0)
                val evEnabled = capabilities.maxEv > capabilities.minEv
                val evStops = currentEv * capabilities.evStep
                val evLabel = when {
                    currentEv > 0 -> String.format(Locale.US, "+%.1f", evStops)
                    currentEv < 0 -> String.format(Locale.US, "%.1f", evStops)
                    else -> " 0.0"
                }
                RulerControlSlider(
                    label = "EV",
                    valueText = evLabel,
                    value = currentEv.toFloat(),
                    valueRange = if (evEnabled) capabilities.minEv.toFloat()..capabilities.maxEv.toFloat() else -1f..1f,
                    centerTickFraction = 0.5f,
                    enabled = evEnabled,
                    onLabelClick = { if (evEnabled) onEvChange(0) },
                    onValueChange = { if (evEnabled) onEvChange(it.roundToInt()) }
                )
            }

            // --- BOTTOM CONTROL DECK ---
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(KlasikPalette.MetalDark.copy(alpha = 0.6f))
                    .padding(top = 12.dp, bottom = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Emulsion / Film Stock selector strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    FilmStock.entries.forEach { stock ->
                        val selected = params.stock == stock
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (selected) KlasikPalette.MetalPanel else Color.Transparent)
                                .border(
                                    width = if (selected) 1.2.dp else 0.8.dp,
                                    color = if (selected) KlasikPalette.Brass else KlasikPalette.MetalBorder,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .clickable { onParamsChange(params.copy(stock = stock)) }
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(stock.badgeColorHex))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stock.code,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontFamily = FontFamily.Monospace,
                                color = if (selected) KlasikPalette.Cream else KlasikPalette.CreamMuted
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Main transport row: Gallery | FPS | Crimson REC | Pause/Resume || | Flip Cam
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 1. Gallery thumbnail button
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(KlasikPalette.MetalPanel)
                            .border(1.2.dp, KlasikPalette.MetalBorder, RoundedCornerShape(10.dp))
                            .clickable(enabled = !isRecording, onClick = onOpenGallery),
                        contentAlignment = Alignment.Center
                    ) {
                        if (latestThumbnail != null) {
                            Image(
                                bitmap = latestThumbnail.asImageBitmap(),
                                contentDescription = "Arhiva snimaka",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_photo_library),
                                contentDescription = "Arhiva snimaka",
                                tint = KlasikPalette.CreamMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // 2. FPS selector box (moved here, left of REC button)
                    Box(
                        modifier = Modifier
                            .width(54.dp)
                            .height(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(KlasikPalette.MetalPanel)
                            .border(
                                width = 1.2.dp,
                                color = if (isRecording) KlasikPalette.MetalBorder.copy(alpha = 0.5f) else KlasikPalette.Brass.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable(enabled = !isRecording) {
                                val list = FilmParameters.AVAILABLE_FPS
                                val next = list[(list.indexOf(params.fps) + 1) % list.size]
                                onParamsChange(params.copy(fps = next))
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "${params.fps}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 14.sp,
                                color = if (isRecording) KlasikPalette.CreamMuted else KlasikPalette.Brass
                            )
                            Text(
                                text = "FPS",
                                fontSize = 8.sp,
                                letterSpacing = 0.8.sp,
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 9.sp,
                                color = KlasikPalette.CreamMuted
                            )
                        }
                    }

                    // 3. Tactile crimson Bolex-style shutter trigger
                    val innerSize by animateDpAsState(
                        targetValue = if (isRecording) 30.dp else 56.dp,
                        animationSpec = tween(180),
                        label = "rec_inner_size"
                    )
                    val innerRadius by animateDpAsState(
                        targetValue = if (isRecording) 7.dp else 28.dp,
                        animationSpec = tween(180),
                        label = "rec_inner_radius"
                    )

                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(KlasikPalette.MetalPanel)
                            .border(
                                3.dp,
                                when {
                                    isRecording && isPaused -> KlasikPalette.AmberLamp
                                    isRecording -> KlasikPalette.RecRedGlow
                                    else -> KlasikPalette.Brass
                                },
                                CircleShape
                            )
                            .clickable(onClick = onRecordToggle),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(innerSize)
                                .clip(RoundedCornerShape(innerRadius))
                                .background(KlasikPalette.RecRed)
                        )
                    }

                    // 4. Pause / Resume button (|| / ▶), right of REC button
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (isRecording && isPaused) KlasikPalette.AmberLamp.copy(alpha = 0.22f)
                                else KlasikPalette.MetalPanel
                            )
                            .border(
                                width = 1.2.dp,
                                color = when {
                                    isRecording && isPaused -> KlasikPalette.AmberLamp
                                    isRecording -> KlasikPalette.Cream.copy(alpha = 0.8f)
                                    else -> KlasikPalette.MetalBorder.copy(alpha = 0.55f)
                                },
                                shape = CircleShape
                            )
                            .clickable(enabled = isRecording, onClick = onPauseToggle),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(
                                if (isRecording && isPaused) R.drawable.ic_play else R.drawable.ic_pause
                            ),
                            contentDescription = if (isPaused) "Nastavi snimanje" else "Pauziraj snimanje",
                            tint = when {
                                isRecording && isPaused -> KlasikPalette.AmberLamp
                                isRecording -> KlasikPalette.Cream
                                else -> KlasikPalette.MetalBorder
                            },
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // 5. Switch front/rear camera
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(KlasikPalette.MetalPanel)
                            .border(1.2.dp, KlasikPalette.MetalBorder, CircleShape)
                            .clickable(enabled = !isRecording && capabilities.hasFrontCamera, onClick = onSwitchCamera),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_cameraswitch),
                            contentDescription = "Promijeni kameru",
                            tint = if (isRecording) KlasikPalette.MetalBorder else KlasikPalette.Cream,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RulerControlSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    centerTickFraction: Float?,
    enabled: Boolean = true,
    onLabelClick: () -> Unit,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                fontFamily = FontFamily.Monospace,
                color = if (enabled) KlasikPalette.CreamMuted else KlasikPalette.MetalBorder,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(enabled = enabled, onClick = onLabelClick)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
            Text(
                text = valueText,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = if (enabled) KlasikPalette.Brass else KlasikPalette.MetalBorder,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(enabled = enabled, onClick = onLabelClick)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp),
            contentAlignment = Alignment.Center
        ) {
            // Subtle vintage cine-lens ruler tick marks peeking above & below the track
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .padding(horizontal = 10.dp)
            ) {
                val ticks = 20
                val midY = size.height / 2f
                for (i in 0..ticks) {
                    val frac = i.toFloat() / ticks
                    val x = size.width * frac
                    val isMajor = i % 5 == 0
                    val isCenter = centerTickFraction != null && kotlin.math.abs(frac - centerTickFraction) < 0.04f
                    val tickHalf = when {
                        isCenter -> size.height * 0.48f
                        isMajor -> size.height * 0.38f
                        else -> size.height * 0.24f
                    }
                    val color = when {
                        isCenter -> KlasikPalette.Brass.copy(alpha = 0.90f)
                        isMajor -> KlasikPalette.CreamMuted.copy(alpha = 0.65f)
                        else -> KlasikPalette.MetalBorder.copy(alpha = 0.85f)
                    }
                    drawLine(
                        color = color,
                        start = Offset(x, midY - tickHalf),
                        end = Offset(x, midY + tickHalf),
                        strokeWidth = if (isCenter) 2.4f else if (isMajor) 1.7f else 1.1f
                    )
                }
            }

            Slider(
                value = value,
                onValueChange = onValueChange,
                valueRange = valueRange,
                enabled = enabled,
                colors = SliderDefaults.colors(
                    thumbColor = KlasikPalette.Cream,
                    activeTrackColor = KlasikPalette.Brass.copy(alpha = 0.85f),
                    inactiveTrackColor = KlasikPalette.MetalBorder.copy(alpha = 0.45f),
                    disabledThumbColor = KlasikPalette.MetalBorder,
                    disabledActiveTrackColor = KlasikPalette.MetalBorder.copy(alpha = 0.3f),
                    disabledInactiveTrackColor = KlasikPalette.MetalBorder.copy(alpha = 0.3f)
                )
            )
        }
    }
}

@Composable
private fun PermissionScreen(onRequestPermission: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(KlasikPalette.BodyBlack)
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(KlasikPalette.MetalPanel)
                .border(1.5.dp, KlasikPalette.Brass, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_videocam),
                contentDescription = null,
                tint = KlasikPalette.Brass,
                modifier = Modifier.size(38.dp)
            )
        }
        Spacer(modifier = Modifier.height(22.dp))
        Text(
            text = "KLASIK 8",
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 4.sp,
            fontFamily = FontFamily.Monospace,
            color = KlasikPalette.Cream
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Aplikacija treba dozvolu za kameru kako bi prikazala i snimala autentični klasični 8mm film uživo.",
            fontSize = 14.sp,
            color = KlasikPalette.CreamMuted,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(26.dp))
        Button(
            onClick = onRequestPermission,
            colors = ButtonDefaults.buttonColors(
                containerColor = KlasikPalette.Brass,
                contentColor = KlasikPalette.BodyBlack
            ),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text(
                text = "DOZVOLI KAMERU",
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

private fun formatTimer(totalSec: Long): String {
    val m = totalSec / 60L
    val s = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", m, s)
}
