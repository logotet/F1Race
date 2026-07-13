package com.vvasilev.f1race.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackPathBuilderTest {

    @Test
    fun `normalizedToCanvas maps corners inside padding`() {
        val w = 1000f
        val h = 500f

        val topLeft = TrackPathBuilder.normalizedToCanvas(0f, 0f, w, h)
        assertEquals(w * TrackPathBuilder.PADDING, topLeft.x, 0.001f)
        assertEquals(h * TrackPathBuilder.PADDING, topLeft.y, 0.001f)

        val bottomRight = TrackPathBuilder.normalizedToCanvas(1f, 1f, w, h)
        assertEquals(w * (1f - TrackPathBuilder.PADDING), bottomRight.x, 0.001f)
        assertEquals(h * (1f - TrackPathBuilder.PADDING), bottomRight.y, 0.001f)
    }

    @Test
    fun `normalizedToCanvas center maps to canvas center`() {
        val center = TrackPathBuilder.normalizedToCanvas(0.5f, 0.5f, 200f, 100f)
        assertEquals(100f, center.x, 0.001f)
        assertEquals(50f, center.y, 0.001f)
    }

    @Test
    fun `normalizedToCanvas keeps all normalized coords within canvas`() {
        val samples = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)
        for (x in samples) for (y in samples) {
            val p = TrackPathBuilder.normalizedToCanvas(x, y, 640f, 480f)
            assertTrue(p.x in 0f..640f)
            assertTrue(p.y in 0f..480f)
        }
    }
}
