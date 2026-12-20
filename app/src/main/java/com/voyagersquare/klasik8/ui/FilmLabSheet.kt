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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voyagersquare.klasik8.data.AudioMode
import com.voyagersquare.klasik8.data.ClassicPreset
import com.voyagersquare.klasik8.data.FilmParameters
import com.voyagersquare.klasik8.data.GateFormat
import com.voyagersquare.klasik8.data.RecordingResolution
import com.voyagersquare.klasik8.data.SavedPreset
import com.voyagersquare.klasik8.ui.theme.KlasikPalette
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilmLabSheet(
    params: FilmParameters,
    customPresets: List<SavedPreset>,
    onParamsChange: (FilmParameters) -> Unit,
    onSaveCustomPreset: (String, FilmParameters) -> Unit,
    onUpdateCustomPreset: (String, FilmParameters) -> Unit,
    onDeleteCustomPreset: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showSaveDialog by remember { mutableStateOf(false) }
    var presetNameInput by remember { mutableStateOf("") }
    var presetToDelete by remember { mutableStateOf<SavedPreset?>(null) }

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

            // Quick built-in presets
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

            // Custom user-saved presets section
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SectionLabel("MOJI PRESETI")
                Row(
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(KlasikPalette.MetalPanel)
                        .border(1.dp, KlasikPalette.Brass.copy(alpha = 0.85f), RoundedCornerShape(6.dp))
                        .clickable {
                            presetNameInput = ""
                            showSaveDialog = true
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = KlasikPalette.Brass,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Spremi trenutne",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = KlasikPalette.Brass
                    )
                }
            }

            if (customPresets.isEmpty()) {
                Text(
                    text = "Još nemaš spremljenih preseta. Podesi klizače i dodirni „+ Spremi trenutne“.",
                    fontSize = 11.sp,
                    color = KlasikPalette.CreamMuted,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    customPresets.forEach { saved ->
                        val isActive = saved.params == params
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isActive) KlasikPalette.Brass.copy(alpha = 0.16f)
                                    else KlasikPalette.MetalPanel
                                )
                                .border(
                                    width = if (isActive) 1.3.dp else 0.9.dp,
                                    color = if (isActive) KlasikPalette.Brass else KlasikPalette.MetalBorder,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable { onParamsChange(saved.params) }
                                .padding(start = 12.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(saved.params.stock.badgeColorHex))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = saved.name,
                                    fontSize = 13.sp,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (isActive) KlasikPalette.Brass else KlasikPalette.Cream,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = saved.summary(),
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = KlasikPalette.CreamMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!isActive) {
                                IconButton(
                                    onClick = { onUpdateCustomPreset(saved.id, params) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Ažuriraj preset trenutnim postavkama",
                                        tint = KlasikPalette.CreamMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = { presetToDelete = saved },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Obriši preset",
                                    tint = KlasikPalette.CreamMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = KlasikPalette.MetalBorder, thickness = 0.8.dp)
            Spacer(modifier = Modifier.height(14.dp))

            // Save custom preset dialog
            if (showSaveDialog) {
                AlertDialog(
                    onDismissRequest = { showSaveDialog = false },
                    containerColor = KlasikPalette.MetalDark,
                    titleContentColor = KlasikPalette.Brass,
                    textContentColor = KlasikPalette.Cream,
                    title = {
                        Text(
                            text = "Spremi novi preset",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    },
                    text = {
                        Column {
                            Text(
                                text = "Sprema trenutni film, okvir, FPS, rezoluciju, zvuk i sve klizače.",
                                fontSize = 12.sp,
                                color = KlasikPalette.CreamMuted,
                                modifier = Modifier.padding(bottom = 10.dp)
                            )
                            OutlinedTextField(
                                value = presetNameInput,
                                onValueChange = { if (it.length <= 32) presetNameInput = it },
                                singleLine = true,
                                placeholder = {
                                    Text("npr. Ljeto 1963", color = KlasikPalette.CreamMuted)
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = KlasikPalette.Brass,
                                    unfocusedBorderColor = KlasikPalette.MetalBorder,
                                    focusedTextColor = KlasikPalette.Cream,
                                    unfocusedTextColor = KlasikPalette.Cream,
                                    cursorColor = KlasikPalette.Brass
                                )
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                val clean = presetNameInput.trim()
                                if (clean.isNotEmpty()) {
                                    onSaveCustomPreset(clean, params)
                                    showSaveDialog = false
                                }
                            },
                            enabled = presetNameInput.trim().isNotEmpty()
                        ) {
                            Text(
                                text = "SPREMI",
                                color = if (presetNameInput.trim().isNotEmpty()) KlasikPalette.Brass else KlasikPalette.MetalBorder,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showSaveDialog = false }) {
                            Text("Odustani", color = KlasikPalette.CreamMuted)
                        }
                    }
                )
            }

            // Confirm delete preset dialog
            presetToDelete?.let { target ->
                AlertDialog(
                    onDismissRequest = { presetToDelete = null },
                    containerColor = KlasikPalette.MetalDark,
                    titleContentColor = KlasikPalette.Cream,
                    textContentColor = KlasikPalette.CreamMuted,
                    title = {
                        Text("Obrisati preset?", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    },
                    text = {
                        Text("Želiš li trajno obrisati preset „${target.name}“?", fontSize = 13.sp)
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            onDeleteCustomPreset(target.id)
                            presetToDelete = null
                        }) {
                            Text(
                                text = "OBRIŠI",
                                color = KlasikPalette.RecRedGlow,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { presetToDelete = null }) {
                            Text("Odustani", color = KlasikPalette.CreamMuted)
                        }
                    }
                )
            }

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
                label = "Mekoća i efekt plastične leće",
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
