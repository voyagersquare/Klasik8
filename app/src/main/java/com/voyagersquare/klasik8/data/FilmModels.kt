package com.voyagersquare.klasik8.data

/**
 * Film stocks calibrated from the 15 Classic 8mm reference frames and
 * historical Regular 8mm (Double 8) emulsions.
 */
enum class FilmStock(
    val id: Int,
    val code: String,
    val label: String,
    val description: String,
    val badgeColorHex: Long
) {
    KODA_50(
        id = 0,
        code = "KODA 50",
        label = "Kodachrome 50D",
        description = "Vanjsko svjetlo — bogata crvena, duboka plava, kremasti bijeli tonovi",
        badgeColorHex = 0xFFC83C2E
    ),
    KODA_II(
        id = 1,
        code = "KODA II",
        label = "Kodachrome II",
        description = "Unutrašnje scene — kraljevska plava, topla koža, hladne duboke sjene",
        badgeColorHex = 0xFF2B59A2
    ),
    AGFA_58(
        id = 2,
        code = "AGFA 58",
        label = "Arhivska 1958",
        description = "Blago izblijedjela emulzija — zlatno nebo, prašnjavo plave sjene",
        badgeColorHex = 0xFFC99A3B
    ),
    TRIX_8(
        id = 3,
        code = "TRI-X 8",
        label = "Tri-X 8mm C/B",
        description = "Klasični crno-bijeli film visokog kontrasta s izraženim srebrenim zrnom",
        badgeColorHex = 0xFF8C8A84
    )
}

enum class GateFormat(
    val id: Int,
    val shortLabel: String,
    val label: String,
    val aspectW: Int,
    val aspectH: Int
) {
    ROUNDED_4_3(0, "4:3 OKV", "4:3 Zaobljeni rubovi", 4, 3),
    FULL_4_3(1, "4:3", "Puni 4:3 (arhivski)", 4, 3),
    SPROCKET_8MM(2, "PERF 8", "Traka s perforacijom", 4, 3),
    WIDE_16_9(3, "16:9", "Široki 16:9", 16, 9),
    SQUARE_1_1(4, "1:1", "1:1 Kvadrat (iste strane)", 1, 1)
}

enum class AudioMode(
    val shortLabel: String,
    val label: String,
    val needsMicPermission: Boolean
) {
    SILENT("NIJEMO", "Nijemo (autentično 8mm)", false),
    MOTOR("MOTOR", "Zvuk motora 8mm", false),
    VINTAGE_MIC("VINT MIC", "Mikrofon (vintage EQ)", true),
    CLEAN_MIC("MIC", "Mikrofon (čisti)", true)
}

enum class RecordingResolution(
    val shortLabel: String,
    val label: String,
    val shortEdgePx: Int,
    val bitrateBps: Int
) {
    HD_720("720p", "720p (autentično)", 720, 6_500_000),
    FHD_1080("1080p", "1080p (visoka)", 1080, 12_000_000)
}

enum class ClassicPreset(val label: String) {
    LIGHT("Blago"),
    AUTHENTIC("Autentično"),
    AGED_REEL("Stara rola")
}

data class SavedPreset(
    val id: String,
    val name: String,
    val params: FilmParameters
) {
    fun summary(): String =
        "${params.stock.code} • ${params.fps} fps • ${params.gateFormat.shortLabel} • ${params.resolution.shortLabel}"
}

data class FilmParameters(
    val stock: FilmStock = FilmStock.KODA_50,
    val gateFormat: GateFormat = GateFormat.ROUNDED_4_3,
    val fps: Int = 16,
    val resolution: RecordingResolution = RecordingResolution.FHD_1080,
    val audioMode: AudioMode = AudioMode.SILENT,
    /** Classic Regular 8mm film is always horizontal 4:3 (not tall portrait 3:4). */
    val lockLandscape4x3: Boolean = true,
    /** Coarser Regular 8mm grain — default slightly stronger than Super 8 (0.72). */
    val grain: Float = 0.72f,
    /** Mechanical gate weave & occasional sprocket hop (0.62). */
    val weave: Float = 0.62f,
    /** Irregular black organic dirt specks, blotches & lint fibers (0.65). */
    val dirt: Float = 0.65f,
    /** Drifting vertical scratches (0.46). */
    val scratches: Float = 0.46f,
    /** Frame flicker + 1–2s slow brightness breathing wave (0.60). */
    val flicker: Float = 0.60f,
    /** Color emulation strength (1.0 = full Kodachrome look). */
    val colorStrength: Float = 1.0f,
    /** Vintage D-mount optical softness — subtle at default (0.24), strong dreamy blur at 1.00. */
    val softness: Float = 0.24f,
    /** Natural lens vignette (0.46). */
    val vignette: Float = 0.46f
) {
    companion object {
        val AVAILABLE_FPS = listOf(12, 16, 18, 24)

        fun forPreset(preset: ClassicPreset, current: FilmParameters): FilmParameters =
            when (preset) {
                ClassicPreset.LIGHT -> current.copy(
                    grain = 0.42f,
                    weave = 0.34f,
                    dirt = 0.28f,
                    scratches = 0.18f,
                    flicker = 0.30f,
                    colorStrength = 0.90f,
                    softness = 0.14f,
                    vignette = 0.30f
                )
                ClassicPreset.AUTHENTIC -> current.copy(
                    grain = 0.72f,
                    weave = 0.62f,
                    dirt = 0.65f,
                    scratches = 0.46f,
                    flicker = 0.60f,
                    colorStrength = 1.0f,
                    softness = 0.24f,
                    vignette = 0.46f
                )
                ClassicPreset.AGED_REEL -> current.copy(
                    grain = 0.94f,
                    weave = 0.88f,
                    dirt = 0.92f,
                    scratches = 0.82f,
                    flicker = 0.86f,
                    colorStrength = 1.0f,
                    softness = 0.42f,
                    vignette = 0.66f
                )
            }
    }
}
