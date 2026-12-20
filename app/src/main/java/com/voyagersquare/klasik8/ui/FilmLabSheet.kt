package com.voyagersquare.klasik8.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voyagersquare.klasik8.data.AudioMode
import com.voyagersquare.klasik8.data.ClassicPreset
import com.voyagersquare.klasik8.data.FilmParameters
import com.voyagersquare.klasik8.data.GateFormat
import com.voyagersquare.klasik8.data.RecordingResolution
import com.voyagersquare.klasik8.ui.theme.KlasikPalette
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilmLabSheet(
    params: FilmParameters,
    onParamsChange: (FilmParameters) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = KlasikPalette.MetalDark,
        contentColor = KlasikPalette.Cream,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .width(42.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(KlasikPalette.MetalBorder)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "FILMSKI LABORATORIJ",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                color = KlasikPalette.Brass,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Podesi karakter klasične 8mm vrpce — promjene su odmah vidljive u tražilu.",
                fontSize = 12.sp,
                color = KlasikPalette.CreamMuted
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Quick presets
            SectionLabel("GOTOVI PROFILI")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ClassicPreset.entries.forEach { preset ->
                    OptionChip(
                        text = preset.label,
                        selected = false,
                        modifier = Modifier.weight(1f),
                        onClick = { onParamsChange(FilmParameters.forPreset(preset, params)) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = KlasikPalette.MetalBorder, thickness = 0.8.dp)
            Spacer(modifier = Modifier.height(14.dp))

            // Gate / Frame selector
            SectionLabel("OKVIR (GATE)")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GateFormat.entries.forEach { gate ->
                    OptionChip(
                        text = gate.label,
                        selected = params.gateFormat == gate,
                        onClick = { onParamsChange(params.copy(gateFormat = gate)) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Always 4:3 landscape toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Uvijek klasični horizontalni 4:3",
                        fontSize = 13.sp,
                        color = KlasikPalette.Cream
                    )
                    Text(
                        text = "I kad držiš mobitel uspravno, video se sprema kao klasični vodoravni 4:3",
                        fontSize = 11.sp,
                        color = KlasikPalette.CreamMuted
                    )
                }
                Switch(
                    checked = params.lockLandscape4x3,
                    onCheckedChange = { onParamsChange(params.copy(lockLandscape4x3 = it)) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = KlasikPalette.BodyBlack,
                        checkedTrackColor = KlasikPalette.Brass,
                        uncheckedThumbColor = KlasikPalette.CreamMuted,
                        uncheckedTrackColor = KlasikPalette.MetalPanel
                    )
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // FPS selector
            SectionLabel("BRZINA FILMA (FPS)")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilmParameters.AVAILABLE_FPS.forEach { fps ->
                    val label = when (fps) {
                        16 -> "16 fps*"
                        18 -> "18 fps"
                        else -> "$fps fps"
                    }
                    OptionChip(
                        text = label,
                        selected = params.fps == fps,
                        modifier = Modifier.weight(1f),
                        onClick = { onParamsChange(params.copy(fps = fps)) }
                    )
                }
            }
            Text(
                text = "*16 fps je izvorni standard starih Classic 8mm kamera (Bolex, Brownie)",
                fontSize = 10.sp,
                color = KlasikPalette.CreamMuted,
                modifier = Modifier.padding(top = 4.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Resolution selector
            SectionLabel("REZOLUCIJA")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RecordingResolution.entries.forEach { res ->
                    OptionChip(
                        text = res.label,
                        selected = params.resolution == res,
                        modifier = Modifier.weight(1f),
                        onClick = { onParamsChange(params.copy(resolution = res)) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Audio mode
            SectionLabel("ZVUK")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AudioMode.entries.forEach { mode ->
                    OptionChip(
                        text = mode.label,
                        selected = params.audioMode == mode,
                        onClick = { onParamsChange(params.copy(audioMode = mode)) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = KlasikPalette.MetalBorder, thickness = 0.8.dp)
            Spacer(modifier = Modifier.height(14.dp))

            SectionLabel("KARAKTERISTIKE FILMA")

            FilmSlider(
                label = "Zrno filma (krupnije 8mm)",
                value = params.grain,
                onChange = { onParamsChange(params.copy(grain = it)) }
            )
            FilmSlider(
                label = "Podrhtavanje (gate weave)",
                value = params.weave,
                onChange = { onParamsChange(params.copy(weave = it)) }
            )
            FilmSlider(
                label = "Crne mrlje, prašina i vlakna",
                value = params.dirt,
                onChange = { onParamsChange(params.copy(dirt = it)) }
            )
            FilmSlider(
                label = "Vertikalne crtice i ogrebotine",
                value = params.scratches,
                onChange = { onParamsChange(params.copy(scratches = it)) }
            )
            FilmSlider(
                label = "Treperenje i promjena svjetline (1–2 s)",
                value = params.flicker,
                onChange = { onParamsChange(params.copy(flicker = it)) }
            )
            FilmSlider(
                label = "Intenzitet emulzijskih boja",
                value = params.colorStrength,
                onChange = { onParamsChange(params.copy(colorStrength = it)) }
            )
            FilmSlider(
                label = "Mekoća i zamućenost leće (halacija)",
                value = params.softness,
                onChange = { onParamsChange(params.copy(softness = it)) }
            )
            FilmSlider(
                label = "Vinjeta rubova",
                value = params.vignette,
                onChange = { onParamsChange(params.copy(vignette = it)) }
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.6.sp,
        color = KlasikPalette.CreamMuted,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

@Composable
private fun OptionChip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) KlasikPalette.Brass else KlasikPalette.MetalPanel)
            .border(
                width = 1.dp,
                color = if (selected) KlasikPalette.Brass else KlasikPalette.MetalBorder,
                shape = RoundedCornerShape(6.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) KlasikPalette.BodyBlack else KlasikPalette.Cream,
            maxLines = 1
        )
    }
}

@Composable
private fun FilmSlider(
    label: String,
    value: Float,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = 13.sp,
                color = KlasikPalette.Cream
            )
            Text(
                text = "${(value * 100).roundToInt()}%",
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                color = KlasikPalette.Brass
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            colors = SliderDefaults.colors(
                thumbColor = KlasikPalette.Cream,
                activeTrackColor = KlasikPalette.Brass,
                inactiveTrackColor = KlasikPalette.MetalPanel
            )
        )
    }
}
