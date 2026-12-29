package com.musmusik.app

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

/** Tests the production material PCM path, not the legacy fallback voice. */
class MaterialSoundTest {
    private fun samples(finish: String, strong: Boolean = false) =
        requireNotNull(MaterialSound.pcm(finish, strong))

    private fun rms(pcm: ShortArray): Double = sqrt(pcm.map {
        it.toDouble() * it.toDouble()
    }.average())

    // Scale independent roughness: high overtones/broadband contact are stronger
    // in the numerator than the low pressure component of a submerged bubble.
    private fun roughness(pcm: ShortArray): Double = sqrt((1 until pcm.size).map {
        val delta = pcm[it].toDouble() - pcm[it - 1].toDouble()
        delta * delta
    }.average()) / rms(pcm)

    @Test fun everyPresetHasAnIndividualBoundedAudibleTransient() {
        val presets = ThemeCatalog.presets
        assertEquals(54, presets.size)
        val signatures = mutableSetOf<Int>()
        for (t in presets) {
            assertTrue(t.name, MaterialSound.hasFinish(t.controlFinish))
            for (strong in listOf(false, true)) {
                val pcm = samples(t.controlFinish, strong)
                val peak = pcm.maxOf { abs(it.toInt()) }
                assertTrue(t.name, pcm.size in 600..2400)
                assertTrue(t.name, peak in 5000..21000)
                assertEquals(t.name, 0, pcm.first().toInt())
                assertEquals(t.name, 0, pcm.last().toInt())
                assertTrue(t.name, rms(pcm) > 250.0)
                // No DC pop or sustained asymmetrical pressure.
                assertTrue(t.name, abs(pcm.map { it.toDouble() }.average()) < .25 * rms(pcm))
                assertTrue(t.name, signatures.add(pcm.contentHashCode()))
                assertArrayEquals(pcm, samples(t.controlFinish, strong))
            }
            assertTrue(t.name, samples(t.controlFinish, true).size > samples(t.controlFinish, false).size)
        }
        assertEquals(108, signatures.size)
        assertFalse(MaterialSound.hasFinish("not-a-material"))
        assertNull(MaterialSound.pcm("auto", false))
    }

    @Test fun materialCharacterChangesNotJustPitchOrVolume() {
        val surface = samples("seafoam")
        val deep = samples("bubble")
        assertTrue("A surface splash has brighter spray than a submerged bubble",
            roughness(surface) > roughness(deep) * 1.5)
        assertTrue("Brushed aluminium has a harder edge than velvet",
            roughness(samples("lathe")) > roughness(samples("velvet")) * 1.4)
        assertTrue("A crystal lens outlasts the quick typographic print key",
            samples("crystal").size > samples("swiss").size * 2)
        assertTrue("A shutter has a wider noisy edge than glazed ceramic",
            roughness(samples("noir")) > roughness(samples("glaze")) * 1.2)
    }
}
