package app.stikai.sticker

import kotlin.math.roundToInt

/** Crop aspect mode. [ratio] is width/height in pixels (null for Whole and Free). */
enum class CropMode(val ratio: Float?) {
    Whole(null),
    Free(null),
    Square(1f),
    R4x3(4f / 3f),
    R3x4(3f / 4f),
    R16x9(16f / 9f),
    R9x16(9f / 16f),
}

enum class Corner { TopLeft, TopRight, BottomLeft, BottomRight }

/** Rectangle in 0..1 fractions of the not-rotated source image. */
data class RectFrac(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/**
 * Crop rectangle in fractions (0..1) of the SHOWN picture (after video/EXIF rotation).
 * Pure Kotlin (no Android imports) so it runs in JVM unit tests.
 */
data class Framing(
    val mode: CropMode = CropMode.Whole,
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    /**
     * Switches to [mode] on a picture with shown aspect ratio [ar] (width / height).
     * Whole = full picture; ratio mode = largest rectangle of that ratio centred on the current
     * rectangle and clamped inside; Free = keeps the current rectangle (from Whole: centred 80%).
     */
    fun withMode(mode: CropMode, ar: Float): Framing = when {
        mode == CropMode.Whole -> Framing()
        mode == CropMode.Free -> if (this.mode == CropMode.Whole) {
            Framing(CropMode.Free, FREE_INSET, FREE_INSET, 1f - FREE_INSET, 1f - FREE_INSET)
        } else {
            copy(mode = CropMode.Free)
        }
        else -> {
            val normRatio = mode.ratio!! / safeAr(ar)
            val (w, h) = maxSizeFor(normRatio)
            val cx = (left + right) / 2f
            val cy = (top + bottom) / 2f
            val nl = (cx - w / 2f).coerceIn(0f, (1f - w).coerceAtLeast(0f))
            val nt = (cy - h / 2f).coerceIn(0f, (1f - h).coerceAtLeast(0f))
            Framing(mode, nl, nt, (nl + w).coerceAtMost(1f), (nt + h).coerceAtMost(1f))
        }
    }

    /** Moves the rectangle by ([dx], [dy]) without changing its size, staying inside 0..1. */
    fun movedBy(dx: Float, dy: Float): Framing {
        if (mode == CropMode.Whole) return this
        val w = width
        val h = height
        val nl = (left + dx).coerceIn(0f, (1f - w).coerceAtLeast(0f))
        val nt = (top + dy).coerceIn(0f, (1f - h).coerceAtLeast(0f))
        return copy(
            left = nl,
            top = nt,
            right = (nl + w).coerceAtMost(1f),
            bottom = (nt + h).coerceAtMost(1f),
        )
    }

    /**
     * Moves [corner] by ([dx], [dy]) with the opposite corner fixed. Ratio modes keep the exact
     * pixel ratio. Never leaves 0..1, never flips, and keeps each side >= 10% of the picture.
     */
    fun cornerMoved(corner: Corner, dx: Float, dy: Float, ar: Float): Framing {
        if (mode == CropMode.Whole) return this
        val ax: Float
        val ay: Float
        val mx: Float
        val my: Float
        val sx: Int
        val sy: Int
        when (corner) {
            Corner.TopLeft -> { ax = right; ay = bottom; mx = left; my = top; sx = -1; sy = -1 }
            Corner.TopRight -> { ax = left; ay = bottom; mx = right; my = top; sx = 1; sy = -1 }
            Corner.BottomLeft -> { ax = right; ay = top; mx = left; my = bottom; sx = -1; sy = 1 }
            Corner.BottomRight -> { ax = left; ay = top; mx = right; my = bottom; sx = 1; sy = 1 }
        }
        val availW = if (sx < 0) ax else 1f - ax
        val availH = if (sy < 0) ay else 1f - ay
        val rawW = (mx + dx - ax) * sx
        val rawH = (my + dy - ay) * sy

        val ratio = mode.ratio
        val w: Float
        val h: Float
        if (ratio == null) {
            w = rawW.coerceIn(minOf(MIN_SIDE, availW), availW)
            h = rawH.coerceIn(minOf(MIN_SIDE, availH), availH)
        } else {
            val a = safeAr(ar)
            val normRatio = ratio / a
            val maxH = minOf(availH, availW / normRatio)
            val (_, minH0) = minSizeFor(normRatio)
            val minH = minOf(minH0, maxH)
            // Project onto the ratio diagonal in pixel units so X and Y drags feel balanced.
            val projH = (rawW * a * ratio + rawH) / (ratio * ratio + 1f)
            h = projH.coerceIn(minH, maxH)
            w = (h * normRatio).coerceAtMost(availW)
        }
        val nl = if (sx < 0) (ax - w).coerceAtLeast(0f) else ax
        val nr = if (sx < 0) ax else (ax + w).coerceAtMost(1f)
        val nt = if (sy < 0) (ay - h).coerceAtLeast(0f) else ay
        val nb = if (sy < 0) ay else (ay + h).coerceAtMost(1f)
        return copy(left = nl, top = nt, right = nr, bottom = nb)
    }

    /**
     * Scales the rectangle around its centre by [factor], clamping to 0..1 and the 10% minimum
     * while keeping the mode's ratio (or the current proportion in Free mode).
     */
    fun zoomedBy(factor: Float, ar: Float): Framing {
        if (mode == CropMode.Whole || !factor.isFinite() || factor <= 0f) return this
        val normRatio = mode.ratio?.let { it / safeAr(ar) }
            ?: if (height > 0f) width / height else 1f
        val (minW, minH) = minSizeFor(normRatio)
        val (maxW, maxH) = maxSizeFor(normRatio)
        val nh = (height * factor).coerceIn(minH, maxH)
        val nw = (nh * normRatio).coerceIn(minW, maxW)
        val cx = (left + right) / 2f
        val cy = (top + bottom) / 2f
        val nl = (cx - nw / 2f).coerceIn(0f, (1f - nw).coerceAtLeast(0f))
        val nt = (cy - nh / 2f).coerceIn(0f, (1f - nh).coerceAtLeast(0f))
        return copy(
            left = nl,
            top = nt,
            right = (nl + nw).coerceAtMost(1f),
            bottom = (nt + nh).coerceAtMost(1f),
        )
    }

    /**
     * Same rectangle in not-rotated source fractions. The shown picture is the source turned
     * clockwise by [rotation] degrees (0, 90, 180, 270).
     */
    fun sourceRect(rotation: Int): RectFrac = when (((rotation % 360) + 360) % 360) {
        90 -> RectFrac(top, 1f - right, bottom, 1f - left)
        180 -> RectFrac(1f - right, 1f - bottom, 1f - left, 1f - top)
        270 -> RectFrac(1f - bottom, left, 1f - top, right)
        else -> RectFrac(left, top, right, bottom)
    }

    /** Output pixel size with the longer side equal to [side] and each side at least 1. */
    fun outputSize(dispW: Int, dispH: Int, side: Int): Pair<Int, Int> {
        val s = side.coerceAtLeast(1)
        val cw = (width * dispW).coerceAtLeast(1e-6f)
        val ch = (height * dispH).coerceAtLeast(1e-6f)
        return if (cw >= ch) {
            s to (ch / cw * s).roundToInt().coerceIn(1, s)
        } else {
            (cw / ch * s).roundToInt().coerceIn(1, s) to s
        }
    }

    /**
     * Load bound (max picture side) so the cropped region stays sharp at [side] px,
     * capped at [maxBound]. Whole keeps [side].
     */
    fun loadBound(dispW: Int, dispH: Int, side: Int = 512, maxBound: Int = 2048): Int {
        if (mode == CropMode.Whole) return side
        val frac = if (dispW > 0 && dispH > 0) {
            maxOf(width * dispW, height * dispH) / maxOf(dispW, dispH).toFloat()
        } else {
            maxOf(width, height)
        }
        return if (frac > 0f) (side / frac).roundToInt().coerceIn(side, maxBound) else maxBound
    }

    companion object {
        const val MIN_SIDE = 0.1f
        private const val FREE_INSET = 0.1f

        private fun safeAr(ar: Float): Float = if (ar.isFinite() && ar > 0f) ar else 1f

        private fun maxSizeFor(normRatio: Float): Pair<Float, Float> =
            if (normRatio >= 1f) 1f to (1f / normRatio) else normRatio to 1f

        private fun minSizeFor(normRatio: Float): Pair<Float, Float> {
            val (maxW, maxH) = maxSizeFor(normRatio)
            val (minW, minH) = if (normRatio >= 1f) (MIN_SIDE * normRatio) to MIN_SIDE else MIN_SIDE to (MIN_SIDE / normRatio)
            return if (minW > maxW || minH > maxH) maxW to maxH else minW to minH
        }
    }
}
