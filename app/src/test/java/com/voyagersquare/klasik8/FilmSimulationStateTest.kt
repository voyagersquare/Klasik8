package com.voyagersquare.klasik8

import com.voyagersquare.klasik8.data.ClassicPreset
import com.voyagersquare.klasik8.data.FilmParameters
import com.voyagersquare.klasik8.gl.FilmSimulationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FilmSimulationStateTest {

    @Test
    fun `exposure fluctuates noticeably over two seconds`() {
        val state = FilmSimulationState()
        val params = FilmParameters(flicker = 0.85f)
        var minExp = Float.MAX_VALUE
        var maxExp = Float.MIN_VALUE

        // Simulate 4 seconds at 16 fps (64 film frames)
        repeat(64) {
            state.step(params, 1f / 16f)
            minExp = minOf(minExp, state.exposureMul)
            maxExp = maxOf(maxExp, state.exposureMul)
            assertTrue("Exposure out of safe bounds: ${state.exposureMul}", state.exposureMul in 0.68f..1.38f)
        }
        assertTrue("Expected noticeable brightness variation, got min=$minExp max=$maxExp", (maxExp - minExp) > 0.14f)
    }

    @Test
    fun `irregular black dirt blotches appear sporadically`() {
        val state = FilmSimulationState()
        val params = FilmParameters(dirt = 0.75f, scratches = 0.55f)
        var dirtFrames = 0
        var scratchFrames = 0

        repeat(80) {
            state.step(params, 1f / 16f)
            val hasDirt = (0 until 4).any { state.dirtBlobs[it * 4 + 3] > 0f }
            val hasScratch = (0 until 3).any { state.scratches[it * 4] >= 0f }
            if (hasDirt) dirtFrames++
            if (hasScratch) scratchFrames++
        }
        assertTrue("Expected sporadic black dirt blotches across frames, got $dirtFrames", dirtFrames > 10)
        assertTrue("Expected sporadic vertical scratches across frames, got $scratchFrames", scratchFrames > 5)
    }

    @Test
    fun `authentic preset keeps lens softness subtle and grain strong`() {
        val auth = FilmParameters.forPreset(ClassicPreset.AUTHENTIC, FilmParameters())
        assertTrue("Regular 8mm grain should be stronger than 0.65", auth.grain >= 0.65f)
        assertTrue("Lens softness should stay subtle (<= 0.30)", auth.softness <= 0.30f)
        assertEquals(16, auth.fps)
    }

    @Test
    fun `saved preset summary and equality work accurately`() {
        val custom = FilmParameters(
            stock = com.voyagersquare.klasik8.data.FilmStock.KODA_II,
            gateFormat = com.voyagersquare.klasik8.data.GateFormat.SQUARE_1_1,
            fps = 18,
            resolution = com.voyagersquare.klasik8.data.RecordingResolution.HD_720,
            softness = 0.85f
        )
        val saved = com.voyagersquare.klasik8.data.SavedPreset(id = "p_1", name = "Plastična 18", params = custom)
        assertEquals("KODA II • 18 fps • 1:1 • 720p", saved.summary())
        assertEquals(custom, saved.params)
    }
}
