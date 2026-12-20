package com.voyagersquare.klasik8.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("klasik8_prefs", Context.MODE_PRIVATE)

    fun load(): FilmParameters {
        val stockId = prefs.getInt("stock_id", FilmStock.KODA_50.id)
        val gateId = prefs.getInt("gate_id", GateFormat.ROUNDED_4_3.id)
        val fps = prefs.getInt("fps", 16).takeIf { it in FilmParameters.AVAILABLE_FPS } ?: 16
        val resName = prefs.getString("resolution", RecordingResolution.FHD_1080.name)
        val audioName = prefs.getString("audio_mode", AudioMode.SILENT.name)

        // One-time migration for upgrades from v1.0.0 (which defaulted lock_landscape_4x3 to false)
        val migratedV11 = prefs.getBoolean("migrated_v11_ratio", false)
        val lock4x3 = if (!migratedV11) {
            prefs.edit()
                .putBoolean("lock_landscape_4x3", true)
                .putBoolean("migrated_v11_ratio", true)
                .apply()
            true
        } else {
            prefs.getBoolean("lock_landscape_4x3", true)
        }

        return FilmParameters(
            stock = FilmStock.entries.firstOrNull { it.id == stockId } ?: FilmStock.KODA_50,
            gateFormat = GateFormat.entries.firstOrNull { it.id == gateId } ?: GateFormat.ROUNDED_4_3,
            fps = fps,
            resolution = runCatching { RecordingResolution.valueOf(resName ?: "") }
                .getOrDefault(RecordingResolution.FHD_1080),
            audioMode = runCatching { AudioMode.valueOf(audioName ?: "") }
                .getOrDefault(AudioMode.SILENT),
            lockLandscape4x3 = lock4x3,
            grain = prefs.getFloat("grain", 0.72f).coerceIn(0f, 1f),
            weave = prefs.getFloat("weave", 0.62f).coerceIn(0f, 1f),
            dirt = prefs.getFloat("dirt", 0.65f).coerceIn(0f, 1f),
            scratches = prefs.getFloat("scratches", 0.46f).coerceIn(0f, 1f),
            flicker = prefs.getFloat("flicker", 0.60f).coerceIn(0f, 1f),
            colorStrength = prefs.getFloat("color_strength", 1.0f).coerceIn(0f, 1f),
            softness = prefs.getFloat("softness", 0.24f).coerceIn(0f, 1f),
            vignette = prefs.getFloat("vignette", 0.46f).coerceIn(0f, 1f)
        )
    }

    fun save(params: FilmParameters) {
        prefs.edit()
            .putInt("stock_id", params.stock.id)
            .putInt("gate_id", params.gateFormat.id)
            .putInt("fps", params.fps)
            .putString("resolution", params.resolution.name)
            .putString("audio_mode", params.audioMode.name)
            .putBoolean("lock_landscape_4x3", params.lockLandscape4x3)
            .putFloat("grain", params.grain)
            .putFloat("weave", params.weave)
            .putFloat("dirt", params.dirt)
            .putFloat("scratches", params.scratches)
            .putFloat("flicker", params.flicker)
            .putFloat("color_strength", params.colorStrength)
            .putFloat("softness", params.softness)
            .putFloat("vignette", params.vignette)
            .apply()
    }

    fun loadCustomPresets(): List<SavedPreset> {
        val raw = prefs.getString("custom_presets_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = obj.optString("name").trim().takeIf { it.isNotEmpty() } ?: continue
                    val p = obj.getJSONObject("params")
                    val stockId = p.optInt("stock_id", FilmStock.KODA_50.id)
                    val gateId = p.optInt("gate_id", GateFormat.ROUNDED_4_3.id)
                    val fps = p.optInt("fps", 16).takeIf { it in FilmParameters.AVAILABLE_FPS } ?: 16
                    val resName = p.optString("resolution", RecordingResolution.FHD_1080.name)
                    val audioName = p.optString("audio_mode", AudioMode.SILENT.name)

                    add(
                        SavedPreset(
                            id = id,
                            name = name,
                            params = FilmParameters(
                                stock = FilmStock.entries.firstOrNull { it.id == stockId } ?: FilmStock.KODA_50,
                                gateFormat = GateFormat.entries.firstOrNull { it.id == gateId } ?: GateFormat.ROUNDED_4_3,
                                fps = fps,
                                resolution = runCatching { RecordingResolution.valueOf(resName) }
                                    .getOrDefault(RecordingResolution.FHD_1080),
                                audioMode = runCatching { AudioMode.valueOf(audioName) }
                                    .getOrDefault(AudioMode.SILENT),
                                lockLandscape4x3 = p.optBoolean("lock_landscape_4x3", true),
                                grain = p.optDouble("grain", 0.72).toFloat().coerceIn(0f, 1f),
                                weave = p.optDouble("weave", 0.62).toFloat().coerceIn(0f, 1f),
                                dirt = p.optDouble("dirt", 0.65).toFloat().coerceIn(0f, 1f),
                                scratches = p.optDouble("scratches", 0.46).toFloat().coerceIn(0f, 1f),
                                flicker = p.optDouble("flicker", 0.60).toFloat().coerceIn(0f, 1f),
                                colorStrength = p.optDouble("color_strength", 1.0).toFloat().coerceIn(0f, 1f),
                                softness = p.optDouble("softness", 0.24).toFloat().coerceIn(0f, 1f),
                                vignette = p.optDouble("vignette", 0.46).toFloat().coerceIn(0f, 1f)
                            )
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveCustomPresets(presets: List<SavedPreset>) {
        val arr = JSONArray()
        presets.forEach { preset ->
            val p = preset.params
            val pObj = JSONObject().apply {
                put("stock_id", p.stock.id)
                put("gate_id", p.gateFormat.id)
                put("fps", p.fps)
                put("resolution", p.resolution.name)
                put("audio_mode", p.audioMode.name)
                put("lock_landscape_4x3", p.lockLandscape4x3)
                put("grain", p.grain.toDouble())
                put("weave", p.weave.toDouble())
                put("dirt", p.dirt.toDouble())
                put("scratches", p.scratches.toDouble())
                put("flicker", p.flicker.toDouble())
                put("color_strength", p.colorStrength.toDouble())
                put("softness", p.softness.toDouble())
                put("vignette", p.vignette.toDouble())
            }
            arr.put(
                JSONObject().apply {
                    put("id", preset.id)
                    put("name", preset.name.trim())
                    put("params", pObj)
                }
            )
        }
        prefs.edit().putString("custom_presets_json", arr.toString()).apply()
    }
}
