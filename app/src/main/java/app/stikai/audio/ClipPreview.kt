package app.stikai.audio

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.Build
import android.view.Surface
import android.view.TextureView
import android.widget.ImageView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.stikai.R
import app.stikai.sticker.Corner
import app.stikai.sticker.CropMode
import app.stikai.sticker.Framing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

private enum class DragMode { Move, Resize, Zoom }

/**
 * Square preview showing the whole picture fitted inside, with an interactive crop overlay on top
 * in any mode except [CropMode.Whole]: drag inside to move, drag corners to resize, pinch to zoom.
 * When [playing] is true it plays only the trimmed part and then calls [onFinished].
 *
 * Video uses a TextureView (a SurfaceView cannot be clipped to the square). The MediaPlayers are UI
 * runtime objects: this composable owns and releases them.
 */
@Composable
fun ClipPreview(
    kind: VisualKind,
    visual: Media,
    audio: Media?,
    range: ClosedFloatingPointRange<Float>,
    framing: Framing,
    playing: Boolean,
    onFinished: () -> Unit,
    onFraming: (Framing) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var videoPlayer by remember(visual.uri, audio?.uri) { mutableStateOf<MediaPlayer?>(null) }
    val soundPlayer = remember(audio?.uri) { audio?.let { a -> try { MediaPlayer.create(context, a.uri) } catch (e: Exception) { null } } }
    DisposableEffect(soundPlayer) { onDispose { soundPlayer?.release() } }
    val finished by rememberUpdatedState(onFinished)
    val latestFraming by rememberUpdatedState(framing)
    val latestOnFraming by rememberUpdatedState(onFraming)
    val latestPlaying by rememberUpdatedState(playing)

    // Show the first frame of the trimmed part when the start handle moves.
    LaunchedEffect(videoPlayer, range.start, playing) {
        if (!playing) videoPlayer?.let { if (it.isPlaying) it.pause(); it.seekPrecise(range.start.toLong()) }
    }

    // Play from start to end, then stop.
    LaunchedEffect(playing, videoPlayer, soundPlayer) {
        if (!playing) { soundPlayer?.takeIf { it.isPlaying }?.pause(); return@LaunchedEffect }
        val start = range.start.toLong()
        val end = range.endInclusive.toInt()
        val v = videoPlayer
        if (soundPlayer != null) {
            soundPlayer.seekTo(start.toInt()); soundPlayer.start()
            v?.let { it.seekTo(0); it.start() }
            while (soundPlayer.isPlaying && soundPlayer.currentPosition < end) delay(40)
            soundPlayer.pause(); v?.pause()
        } else if (v != null) {
            v.seekPrecise(start); v.start()
            while (v.isPlaying && v.currentPosition < end) delay(40)
            v.pause()
        }
        finished()
    }

    BoxWithConstraints(
        modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp))
            .background(Checker).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        val side = maxWidth
        val ar = visual.aspectRatio(kind)
        val latestAr by rememberUpdatedState(ar)
        val (cw, ch) = if (ar > 1f) side to (side / ar) else (side * ar) to side
        val density = LocalDensity.current
        val content = Modifier.size(cw, ch)

        when (kind) {
            VisualKind.Video -> key(visual.uri, audio?.uri) {
                AndroidView(
                    modifier = content,
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                    val mp = MediaPlayer()
                                    try {
                                        mp.setDataSource(ctx, visual.uri)
                                        mp.setSurface(Surface(st))
                                        if (audio != null) mp.setVolume(0f, 0f) // separate sound: the video is silent
                                        mp.isLooping = audio != null
                                        mp.setOnPreparedListener { p -> p.seekPrecise(range.start.toLong()); videoPlayer = p }
                                        mp.prepareAsync()
                                        tag = mp
                                    } catch (e: Exception) { mp.release() }
                                }
                                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                    (tag as? MediaPlayer)?.release(); tag = null; videoPlayer = null
                                    return true
                                }
                                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                            }
                        }
                    },
                    onRelease = { v -> (v.tag as? MediaPlayer)?.release(); v.tag = null },
                )
            }
            VisualKind.Gif -> AndroidView(
                modifier = content,
                factory = { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_XY } },
                update = { iv ->
                    if (iv.tag != visual.uri) {
                        iv.tag = visual.uri
                        val d = try {
                            if (Build.VERSION.SDK_INT >= 28) android.graphics.ImageDecoder.decodeDrawable(
                                android.graphics.ImageDecoder.createSource(iv.context.contentResolver, visual.uri),
                            ) else null
                        } catch (e: Exception) { null }
                        iv.setImageDrawable(d)
                        (d as? android.graphics.drawable.Animatable)?.start()
                    }
                },
            )
            VisualKind.Image -> {
                val px = with(density) { side.roundToPx() }
                val bmp by produceState<ImageBitmap?>(null, visual.uri) {
                    value = withContext(Dispatchers.IO) {
                        app.stikai.sticker.AnimatedWebp.loadImage(context, visual.uri, maxOf(px, 512))?.asImageBitmap()
                    }
                }
                bmp?.let { Image(it, null, content, contentScale = ContentScale.FillBounds) }
            }
        }

        if (framing.mode != CropMode.Whole) {
            Box(Modifier.size(cw, ch)) {
                Canvas(Modifier.fillMaxSize()) {
                    val l = framing.left * size.width
                    val t = framing.top * size.height
                    val r = framing.right * size.width
                    val b = framing.bottom * size.height
                    val w = r - l
                    val h = b - t
                    // Dimmed region strictly over the picture outside the crop rectangle.
                    if (t > 0f) drawRect(Scrim, Offset(0f, 0f), Size(size.width, t))
                    if (b < size.height) drawRect(Scrim, Offset(0f, b), Size(size.width, size.height - b))
                    if (l > 0f && h > 0f) drawRect(Scrim, Offset(0f, t), Size(l, h))
                    if (r < size.width && h > 0f) drawRect(Scrim, Offset(r, t), Size(size.width - r, h))
                    // Crop border.
                    drawRect(Color.White, Offset(l, t), Size(w, h), style = Stroke(width = 1.5.dp.toPx()))
                    // Corner handles (hidden while playing).
                    if (!playing) {
                        val arm = minOf(20.dp.toPx(), w * 0.35f, h * 0.35f)
                        val thick = 3.5.dp.toPx()
                        val d = thick / 2f
                        val lx = l + d; val rx = r - d; val ty = t + d; val by = b - d
                        drawLine(Color.White, Offset(lx, ty), Offset(lx + arm, ty), thick, StrokeCap.Round)
                        drawLine(Color.White, Offset(lx, ty), Offset(lx, ty + arm), thick, StrokeCap.Round)
                        drawLine(Color.White, Offset(rx - arm, ty), Offset(rx, ty), thick, StrokeCap.Round)
                        drawLine(Color.White, Offset(rx, ty), Offset(rx, ty + arm), thick, StrokeCap.Round)
                        drawLine(Color.White, Offset(lx, by), Offset(lx + arm, by), thick, StrokeCap.Round)
                        drawLine(Color.White, Offset(lx, by - arm), Offset(lx, by), thick, StrokeCap.Round)
                        drawLine(Color.White, Offset(rx - arm, by), Offset(rx, by), thick, StrokeCap.Round)
                        drawLine(Color.White, Offset(rx, by - arm), Offset(rx, by), thick, StrokeCap.Round)
                    }
                }
                if (!playing) {
                    val handleDesc = stringResource(R.string.cd_crop_handle)
                    listOf(
                        framing.left to framing.top,
                        framing.right to framing.top,
                        framing.left to framing.bottom,
                        framing.right to framing.bottom,
                    ).forEach { (fx, fy) ->
                        Box(
                            Modifier
                                .offset(x = cw * fx - 20.dp, y = ch * fy - 20.dp)
                                .size(40.dp)
                                .semantics { contentDescription = handleDesc },
                        )
                    }
                }
            }
        }

        // Gesture layer spans the whole square so corner handles at the picture edges still have >= 40dp touch targets.
        val sidePx = with(density) { side.toPx() }
        val picW = with(density) { cw.toPx() }
        val picH = with(density) { ch.toPx() }
        val picLeft = (sidePx - picW) / 2f
        val picTop = (sidePx - picH) / 2f
        val hitRadiusPx = with(density) { 24.dp.toPx() }
        Box(
            Modifier.matchParentSize().pointerInput(sidePx, ar) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val f0 = latestFraming
                    if (f0.mode == CropMode.Whole || picW <= 0f || picH <= 0f) return@awaitEachGesture

                    val rectL = picLeft + f0.left * picW
                    val rectT = picTop + f0.top * picH
                    val rectR = picLeft + f0.right * picW
                    val rectB = picTop + f0.bottom * picH
                    val p = down.position
                    val corner = if (latestPlaying) null else hitCorner(p, rectL, rectT, rectR, rectB, hitRadiusPx)
                    val inside = p.x in rectL..rectR && p.y in rectT..rectB
                    // Leave touches outside the rectangle unconsumed so the surrounding vertical scroll still works.
                    if (corner == null && !inside) return@awaitEachGesture

                    down.consume()
                    var current = f0
                    val startPos = p
                    var dragMode = if (corner != null) DragMode.Resize else DragMode.Move
                    var prevSpan = 0f

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) {
                            event.changes.forEach { it.consume() }
                            break
                        }
                        if (pressed.size >= 2) {
                            val span = (pressed[0].position - pressed[1].position).getDistance()
                            if (dragMode != DragMode.Zoom) {
                                dragMode = DragMode.Zoom
                                prevSpan = span
                            } else if (prevSpan > 1f && span > 1f) {
                                val next = current.zoomedBy(span / prevSpan, latestAr)
                                if (next != current) {
                                    current = next
                                    latestOnFraming(next)
                                }
                                prevSpan = span
                            }
                            event.changes.forEach { it.consume() }
                        } else {
                            val c = pressed[0]
                            if (dragMode == DragMode.Zoom) {
                                event.changes.forEach { it.consume() }
                                continue
                            }
                            val delta = c.position - c.previousPosition
                            if (delta != Offset.Zero) {
                                val next = when (dragMode) {
                                    DragMode.Resize -> {
                                        val total = c.position - startPos
                                        f0.cornerMoved(corner!!, total.x / picW, total.y / picH, latestAr)
                                    }
                                    DragMode.Move -> current.movedBy(delta.x / picW, delta.y / picH)
                                    DragMode.Zoom -> current
                                }
                                if (next != current) {
                                    current = next
                                    latestOnFraming(next)
                                }
                            }
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
            },
        )
    }
}

private fun hitCorner(p: Offset, l: Float, t: Float, r: Float, b: Float, radius: Float): Corner? {
    val w = r - l
    val h = b - t
    // Keep a small central move area when the crop box is very small so it can still be dragged.
    if (w < radius * 2f || h < radius * 2f) {
        val cx = (l + r) / 2f
        val cy = (t + b) / 2f
        if (abs(p.x - cx) < w * 0.25f && abs(p.y - cy) < h * 0.25f) return null
    }
    var best: Corner? = null
    var bestDist = radius
    fun check(c: Corner, x: Float, y: Float) {
        val d = (p - Offset(x, y)).getDistance()
        if (d <= bestDist) {
            bestDist = d
            best = c
        }
    }
    check(Corner.TopLeft, l, t)
    check(Corner.TopRight, r, t)
    check(Corner.BottomLeft, l, b)
    check(Corner.BottomRight, r, b)
    return best
}

/** Seeks to the exact frame where the phone supports it (Android 8+). */
private fun MediaPlayer.seekPrecise(ms: Long) {
    try {
        if (Build.VERSION.SDK_INT >= 26) seekTo(ms, MediaPlayer.SEEK_CLOSEST) else seekTo(ms.toInt())
    } catch (_: Exception) {}
}

/** Dark grey "transparent" background, like an image editor. */
private val Checker = Color(0xFF2A2D31)
private val Scrim = Color(0x99000000)
