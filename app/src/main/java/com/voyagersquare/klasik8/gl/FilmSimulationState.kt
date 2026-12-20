package com.voyagersquare.klasik8.gl

import com.voyagersquare.klasik8.data.FilmParameters
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Per-film-frame simulation state stepped strictly at the selected 8mm camera rate
 * (e.g., 16 fps or 18 fps). Locking weave, flicker, grain seed, dust, fibers, and
 * scratches to each discrete film frame is essential to authentic Regular 8mm motion.
 */
class FilmSimulationState {
    private val rng = Random(19580808L)

    var frameIndex: Long = 0L
        private set
    var grainSeed: Float = 0f
        private set
    var weaveX: Float = 0f
        private set
    var weaveY: Float = 0f
        private set
    var weaveAngle: Float = 0f
        private set
    var exposureMul: Float = 1.0f
        private set
    var sprocketOffset: Float = 0f
        private set

    // 4 irregular black dirt blotches: (x, y, radius, activeSeedOrNeg)
    val dirtBlobs = FloatArray(16)

    // 2 organic curved hair/lint fibers: (x, y, angle, activeLengthOrNeg)
    val fibers = FloatArray(8)

    // 3 drifting vertical film scratches: (x, width, alphaSigned, dashSeed)
    // alphaSigned > 0 = dark emulsion scratch, < 0 = pale base scratch
    val scratches = FloatArray(12)

    private data class PersistentBlob(
        var x: Float,
        var y: Float,
        var size: Float,
        var seed: Float,
        var ttl: Int
    )

    private data class PersistentFiber(
        var x: Float,
        var y: Float,
        var angle: Float,
        var length: Float,
        var ttl: Int
    )

    private data class ScratchTrack(
        var x: Float,
        var drift: Float,
        var width: Float,
        var alpha: Float,
        var isLight: Boolean,
        var dashSeed: Float,
        var ttl: Int
    )

    private val activeBlobs = ArrayList<PersistentBlob>(4)
    private val activeFibers = ArrayList<PersistentFiber>(2)
    private val activeScratches = arrayOfNulls<ScratchTrack>(3)

    // Smooth breathing wave state (simulates 1–2s brighter/darker film fluctuations)
    private var breathPhase: Double = 0.0
    private var breathSpeed: Double = 3.2
    private var slowWaveState: Float = 0f
    private var weaveDriftX: Float = 0f
    private var weaveDriftY: Float = 0f
    private var driftTime: Double = 0.0
    private var brightnessEpisodeTtl: Int = 0
    private var brightnessEpisodeTarget: Float = 0f

    fun step(params: FilmParameters, dtSeconds: Float) {
        frameIndex++
        val dt = dtSeconds.coerceIn(0.01f, 0.25f)
        driftTime += dt

        // Update grain seed every film frame
        grainSeed = rng.nextFloat() * 1000.0f

        // --- 1. Gate weave (stronger than Super 8: dual drift + sprocket claw hops) ---
        val w = params.weave
        weaveDriftX = (weaveDriftX * 0.72f) + ((rng.nextFloat() - 0.5f) * 2f) * 0.28f
        weaveDriftY = (weaveDriftY * 0.72f) + ((rng.nextFloat() - 0.5f) * 2f) * 0.28f

        val sineDriftX = sin(driftTime * 2.1).toFloat() * 0.35f + sin(driftTime * 5.7).toFloat() * 0.2f
        val sineDriftY = cos(driftTime * 1.7).toFloat() * 0.45f + sin(driftTime * 7.3).toFloat() * 0.25f

        val hopX = if (rng.nextFloat() < 0.22f) (rng.nextFloat() - 0.5f) * 0.013f else 0f
        val hopY = if (rng.nextFloat() < 0.30f) (rng.nextFloat() - 0.5f) * 0.020f else 0f

        weaveX = ((weaveDriftX * 0.0085f + sineDriftX * 0.0045f + hopX) * w)
        weaveY = ((weaveDriftY * 0.0125f + sineDriftY * 0.0070f + hopY) * w)
        weaveAngle = (((rng.nextFloat() - 0.5f) * 0.008f + sin(driftTime * 2.8).toFloat() * 0.003f) * w)
        sprocketOffset = ((frameIndex % 1000L).toFloat() * 0.0035f + weaveY * 3.5f)

        // --- 2. Exposure flicker + 1–2 second slow breathing fluctuation ---
        val fl = params.flicker
        breathSpeed += (rng.nextDouble() - 0.5) * 0.25
        breathSpeed = breathSpeed.coerceIn(2.0, 5.2) // ~1.2s to 3.1s full wave cycle
        breathPhase += breathSpeed * dt

        if (brightnessEpisodeTtl <= 0) {
            // Sporadically enter a 1–2 second slightly brighter or darker stretch
            if (rng.nextFloat() < 0.06f) {
                brightnessEpisodeTtl = rng.nextInt(14, 38) // ~0.9s - 2.3s at 16fps
                brightnessEpisodeTarget = if (rng.nextBoolean()) {
                    0.10f + rng.nextFloat() * 0.14f // noticeably brighter
                } else {
                    -(0.10f + rng.nextFloat() * 0.13f) // noticeably darker
                }
            } else {
                brightnessEpisodeTarget = 0f
            }
        } else {
            brightnessEpisodeTtl--
            if (brightnessEpisodeTtl == 0) {
                brightnessEpisodeTarget = 0f
            }
        }
        slowWaveState = slowWaveState * 0.84f + brightnessEpisodeTarget * 0.16f

        val breathWave = (sin(breathPhase) * 0.075 + sin(breathPhase * 0.43 + 1.1) * 0.045).toFloat()
        val microFlicker = (rng.nextFloat() - 0.5f) * 0.085f
        exposureMul = (1.0f + (slowWaveState + breathWave + microFlicker) * fl).coerceIn(0.68f, 1.38f)

        // --- 3. Sporadic irregular black dirt blotches (small & larger, 1–2 frames) ---
        val d = params.dirt
        activeBlobs.removeAll { blob ->
            blob.ttl--
            blob.ttl <= 0
        }
        if (d > 0.02f) {
            // Small frequent specks
            val spawnChance = 0.28f + d * 0.62f
            val tries = if (d > 0.6f) 3 else 2
            repeat(tries) {
                if (activeBlobs.size < 4 && rng.nextFloat() < spawnChance) {
                    val isLarge = rng.nextFloat() < (0.14f + d * 0.22f)
                    val size = if (isLarge) {
                        0.011f + rng.nextFloat() * 0.022f // occasional larger irregular black blotch
                    } else {
                        0.003f + rng.nextFloat() * 0.0085f // small dust specks
                    }
                    val ttl = if (rng.nextFloat() < 0.30f) 2 else 1
                    activeBlobs += PersistentBlob(
                        x = 0.08f + rng.nextFloat() * 0.84f,
                        y = 0.06f + rng.nextFloat() * 0.88f,
                        size = size,
                        seed = 1.0f + rng.nextFloat() * 199.0f,
                        ttl = ttl
                    )
                }
            }
        }
        for (i in 0 until 4) {
            val base = i * 4
            if (i < activeBlobs.size && d > 0.01f) {
                val b = activeBlobs[i]
                dirtBlobs[base] = b.x
                dirtBlobs[base + 1] = b.y
                dirtBlobs[base + 2] = b.size * (0.65f + d * 0.55f)
                dirtBlobs[base + 3] = b.seed
            } else {
                dirtBlobs[base] = -10f
                dirtBlobs[base + 1] = -10f
                dirtBlobs[base + 2] = 0f
                dirtBlobs[base + 3] = -1f
            }
        }

        // --- 4. Sporadic curved hair/lint fibers ---
        activeFibers.removeAll { f ->
            f.ttl--
            f.ttl <= 0
        }
        if (d > 0.08f && activeFibers.size < 2 && rng.nextFloat() < (0.04f + d * 0.14f)) {
            val nearEdge = rng.nextFloat() < 0.45f
            val fx = if (nearEdge) {
                if (rng.nextBoolean()) 0.04f + rng.nextFloat() * 0.12f else 0.84f + rng.nextFloat() * 0.12f
            } else {
                0.15f + rng.nextFloat() * 0.70f
            }
            activeFibers += PersistentFiber(
                x = fx,
                y = 0.10f + rng.nextFloat() * 0.80f,
                angle = rng.nextFloat() * (2f * PI.toFloat()),
                length = 0.025f + rng.nextFloat() * 0.052f,
                ttl = rng.nextInt(1, 3)
            )
        }
        for (i in 0 until 2) {
            val base = i * 4
            if (i < activeFibers.size && d > 0.01f) {
                val f = activeFibers[i]
                fibers[base] = f.x
                fibers[base + 1] = f.y
                fibers[base + 2] = f.angle
                fibers[base + 3] = f.length
            } else {
                fibers[base] = -10f
                fibers[base + 1] = -10f
                fibers[base + 2] = 0f
                fibers[base + 3] = -1f
            }
        }

        // --- 5. Drifting vertical film scratches (dark emulsion + faint pale base) ---
        val sc = params.scratches
        for (i in 0 until 3) {
            val track = activeScratches[i]
            if (track == null) {
                val spawnProb = when (i) {
                    0 -> 0.04f + sc * 0.12f
                    1 -> 0.02f + sc * 0.08f
                    else -> 0.01f + sc * 0.05f
                }
                if (sc > 0.03f && rng.nextFloat() < spawnProb) {
                    val isLight = rng.nextFloat() < 0.25f
                    activeScratches[i] = ScratchTrack(
                        x = 0.06f + rng.nextFloat() * 0.88f,
                        drift = (rng.nextFloat() - 0.5f) * 0.0045f,
                        width = if (isLight) 0.0010f + rng.nextFloat() * 0.0012f else 0.0009f + rng.nextFloat() * 0.0019f,
                        alpha = (0.30f + rng.nextFloat() * 0.55f) * sc,
                        isLight = isLight,
                        dashSeed = rng.nextFloat() * 50f,
                        ttl = rng.nextInt(10, 58)
                    )
                }
            } else {
                track.ttl--
                track.x += track.drift + (rng.nextFloat() - 0.5f) * 0.0015f
                if (track.ttl <= 0 || track.x < 0.01f || track.x > 0.99f) {
                    activeScratches[i] = null
                }
            }

            val base = i * 4
            val t = activeScratches[i]
            if (t != null && sc > 0.01f) {
                scratches[base] = t.x
                scratches[base + 1] = t.width
                val flickerMod = 0.65f + rng.nextFloat() * 0.45f
                val signedAlpha = (t.alpha * flickerMod).coerceIn(0f, 0.92f)
                scratches[base + 2] = if (t.isLight) -signedAlpha else signedAlpha
                scratches[base + 3] = t.dashSeed + (frameIndex % 17L) * 0.13f
            } else {
                scratches[base] = -10f
                scratches[base + 1] = 0f
                scratches[base + 2] = 0f
                scratches[base + 3] = 0f
            }
        }
    }
}
