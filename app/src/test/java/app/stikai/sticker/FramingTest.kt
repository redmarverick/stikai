package app.stikai.sticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FramingTest {
    private val ratioModes = CropMode.entries.filter { it.ratio != null }

    @Test fun withMode_ratios_landscapeAndPortrait() {
        val aspects = listOf(16f / 9f, 4f / 3f, 2f, 1f, 3f / 4f, 9f / 16f, 0.5f)
        for (ar in aspects) {
            for (mode in ratioModes) {
                val f = Framing().withMode(mode, ar)
                assertEquals(mode, f.mode)
                assertInside(f)
                assertPixelRatio(f, ar, mode.ratio!!)
                // Largest rectangle of that ratio touches at least one pair of opposite edges.
                assertTrue("expected max size for $mode on ar=$ar: $f", f.width >= 1f - 1e-4f || f.height >= 1f - 1e-4f)
            }
        }
    }

    @Test fun withMode_centresOnCurrentAndClampsInside() {
        val ar = 16f / 9f
        val base = Framing(CropMode.Free, 0.7f, 0.1f, 0.95f, 0.4f) // centre x = 0.825
        val sq = base.withMode(CropMode.Square, ar) // width = 9/16 = 0.5625 -> clamped against right edge 1.0
        assertInside(sq)
        assertPixelRatio(sq, ar, 1f)
        assertEquals(1f, sq.right, 1e-5f)
        assertEquals(1f - 9f / 16f, sq.left, 1e-5f)
    }

    @Test fun withMode_wholeAndFree() {
        val fromWhole = Framing().withMode(CropMode.Free, 16f / 9f)
        assertEquals(CropMode.Free, fromWhole.mode)
        assertEquals(0.1f, fromWhole.left, 1e-5f)
        assertEquals(0.1f, fromWhole.top, 1e-5f)
        assertEquals(0.9f, fromWhole.right, 1e-5f)
        assertEquals(0.9f, fromWhole.bottom, 1e-5f)

        val sq = Framing().withMode(CropMode.Square, 16f / 9f)
        val freeFromSq = sq.withMode(CropMode.Free, 16f / 9f)
        assertEquals(CropMode.Free, freeFromSq.mode)
        assertEquals(sq.left, freeFromSq.left, 1e-5f)
        assertEquals(sq.top, freeFromSq.top, 1e-5f)
        assertEquals(sq.right, freeFromSq.right, 1e-5f)
        assertEquals(sq.bottom, freeFromSq.bottom, 1e-5f)

        val backToWhole = freeFromSq.withMode(CropMode.Whole, 16f / 9f)
        assertEquals(Framing(), backToWhole)
    }

    @Test fun movedBy_clampsWithoutChangingSize() {
        val f = Framing(CropMode.Free, 0.2f, 0.3f, 0.6f, 0.7f)
        val moved = f.movedBy(0.1f, -0.1f)
        assertEquals(0.3f, moved.left, 1e-5f)
        assertEquals(0.2f, moved.top, 1e-5f)
        assertEquals(f.width, moved.width, 1e-5f)
        assertEquals(f.height, moved.height, 1e-5f)

        for ((dx, dy) in listOf(5f to 5f, -5f to -5f, 5f to -5f, -5f to 5f)) {
            val clamped = f.movedBy(dx, dy)
            assertInside(clamped)
            assertEquals(f.width, clamped.width, 1e-5f)
            assertEquals(f.height, clamped.height, 1e-5f)
        }
        assertEquals(Framing(), Framing().movedBy(0.5f, 0.5f))
    }

    @Test fun cornerMoved_free_keepsOppositeCornerAndLimits() {
        val base = Framing(CropMode.Free, 0.25f, 0.25f, 0.75f, 0.75f)
        val deltas = listOf(
            -10f to -10f, -10f to 10f, 10f to -10f, 10f to 10f,
            0.1f to 0.1f, -0.1f to -0.1f, 0.45f to 0.45f, -0.45f to -0.45f,
        )
        for (corner in Corner.entries) {
            for ((dx, dy) in deltas) {
                val res = base.cornerMoved(corner, dx, dy, 16f / 9f)
                assertInside(res)
                assertOppositeFixed(base, res, corner)
                assertTrue("width < min: $res", res.width >= Framing.MIN_SIDE - 1e-5f)
                assertTrue("height < min: $res", res.height >= Framing.MIN_SIDE - 1e-5f)
            }
        }
    }

    @Test fun cornerMoved_ratio_keepsRatioOppositeCornerAndMinimum_hugeDrags() {
        val deltas = listOf(
            -10f to -10f, -10f to 0f, -10f to 10f,
            0f to -10f, 0f to 10f,
            10f to -10f, 10f to 0f, 10f to 10f,
            0.05f to -0.05f, -0.05f to 0.05f,
        )
        for (ar in listOf(16f / 9f, 9f / 16f)) {
            for (mode in ratioModes) {
                val start = Framing().withMode(mode, ar).zoomedBy(0.6f, ar)
                for (corner in Corner.entries) {
                    for ((dx, dy) in deltas) {
                        val res = start.cornerMoved(corner, dx, dy, ar)
                        assertInside(res)
                        assertOppositeFixed(start, res, corner)
                        assertPixelRatio(res, ar, mode.ratio!!)
                        assertTrue("width < min for $mode ar=$ar $corner: $res", res.width >= Framing.MIN_SIDE - 1e-5f)
                        assertTrue("height < min for $mode ar=$ar $corner: $res", res.height >= Framing.MIN_SIDE - 1e-5f)
                    }
                }
            }
        }
    }

    @Test fun zoomedBy_limitsAndRatio() {
        val ar = 16f / 9f
        for (mode in ratioModes) {
            val start = Framing().withMode(mode, ar).zoomedBy(0.5f, ar)
            val tiny = start.zoomedBy(0.01f, ar)
            assertInside(tiny)
            assertPixelRatio(tiny, ar, mode.ratio!!)
            assertTrue(tiny.width >= Framing.MIN_SIDE - 1e-5f && tiny.height >= Framing.MIN_SIDE - 1e-5f)
            assertTrue(tiny.width <= Framing.MIN_SIDE + 1e-4f || tiny.height <= Framing.MIN_SIDE + 1e-4f)

            val huge = start.zoomedBy(100f, ar)
            assertInside(huge)
            assertPixelRatio(huge, ar, mode.ratio!!)
            assertTrue(huge.width >= 1f - 1e-4f || huge.height >= 1f - 1e-4f)
        }

        // Free mode preserves its current proportion while clamping to limits.
        val free = Framing(CropMode.Free, 0.2f, 0.3f, 0.6f, 0.5f) // 0.4 x 0.2 (proportion 2:1)
        val zOut = free.zoomedBy(10f, ar)
        assertInside(zOut)
        assertEquals(2f, zOut.width / zOut.height, 1e-4f)
        assertEquals(1f, zOut.width, 1e-4f)

        val zIn = free.zoomedBy(0.01f, ar)
        assertInside(zIn)
        assertEquals(2f, zIn.width / zIn.height, 1e-4f)
        assertEquals(Framing.MIN_SIDE, zIn.height, 1e-4f)

        // Off-centre zoom clamps inside 0..1 without distorting the ratio.
        val cornerRect = Framing().withMode(CropMode.Square, ar).zoomedBy(0.5f, ar).movedBy(-1f, -1f)
        val grown = cornerRect.zoomedBy(2f, ar)
        assertInside(grown)
        assertPixelRatio(grown, ar, 1f)
    }

    @Test fun sourceRect_rotations_asymmetric() {
        val f = Framing(CropMode.Free, left = 0.1f, top = 0.2f, right = 0.6f, bottom = 0.9f)

        val r0 = f.sourceRect(0)
        assertRect(RectFrac(0.1f, 0.2f, 0.6f, 0.9f), r0)

        val r90 = f.sourceRect(90)
        assertRect(RectFrac(0.2f, 0.4f, 0.9f, 0.9f), r90)

        val r180 = f.sourceRect(180)
        assertRect(RectFrac(0.4f, 0.1f, 0.9f, 0.8f), r180)

        val r270 = f.sourceRect(270)
        assertRect(RectFrac(0.1f, 0.1f, 0.8f, 0.6f), r270)

        assertRect(r0, f.sourceRect(360))
        assertRect(r270, f.sourceRect(-90))
    }

    @Test fun outputSize_longerSideAndMinimumOne() {
        assertEquals(512 to 288, Framing().outputSize(1920, 1080, 512))
        assertEquals(288 to 512, Framing().outputSize(1080, 1920, 512))
        assertEquals(512 to 512, Framing().withMode(CropMode.Square, 16f / 9f).outputSize(1920, 1080, 512))
        assertEquals(512 to 1, Framing().outputSize(10000, 10, 512))
        assertEquals(1 to 512, Framing().outputSize(10, 10000, 512))
        assertEquals(256 to 512, Framing(CropMode.Free, 0.1f, 0.2f, 0.3f, 0.6f).outputSize(1000, 1000, 512))
    }

    @Test fun loadBound_keepsSharpnessAndCaps() {
        assertEquals(512, Framing().loadBound(4000, 1000))
        assertEquals(2048, Framing().withMode(CropMode.Square, 4f).loadBound(4000, 1000))
        assertEquals(1024, Framing(CropMode.Free, 0.25f, 0.25f, 0.75f, 0.75f).loadBound(1000, 1000))
        assertEquals(2048, Framing(CropMode.Free, 0.45f, 0.45f, 0.55f, 0.55f).loadBound(1000, 1000))
    }

    private fun assertInside(f: Framing) {
        assertTrue("left < 0: $f", f.left >= -1e-6f)
        assertTrue("top < 0: $f", f.top >= -1e-6f)
        assertTrue("right > 1: $f", f.right <= 1f + 1e-6f)
        assertTrue("bottom > 1: $f", f.bottom <= 1f + 1e-6f)
        assertTrue("flipped x: $f", f.left < f.right)
        assertTrue("flipped y: $f", f.top < f.bottom)
    }

    private fun assertPixelRatio(f: Framing, ar: Float, expectedRatio: Float) {
        val actual = (f.width / f.height) * ar
        assertEquals("ratio mismatch for $f on ar=$ar", expectedRatio, actual, 1e-4f)
    }

    private fun assertOppositeFixed(before: Framing, after: Framing, corner: Corner) {
        when (corner) {
            Corner.TopLeft -> {
                assertEquals(before.right, after.right, 1e-5f)
                assertEquals(before.bottom, after.bottom, 1e-5f)
            }
            Corner.TopRight -> {
                assertEquals(before.left, after.left, 1e-5f)
                assertEquals(before.bottom, after.bottom, 1e-5f)
            }
            Corner.BottomLeft -> {
                assertEquals(before.right, after.right, 1e-5f)
                assertEquals(before.top, after.top, 1e-5f)
            }
            Corner.BottomRight -> {
                assertEquals(before.left, after.left, 1e-5f)
                assertEquals(before.top, after.top, 1e-5f)
            }
        }
    }

    private fun assertRect(expected: RectFrac, actual: RectFrac) {
        assertEquals(expected.left, actual.left, 1e-5f)
        assertEquals(expected.top, actual.top, 1e-5f)
        assertEquals(expected.right, actual.right, 1e-5f)
        assertEquals(expected.bottom, actual.bottom, 1e-5f)
    }
}
