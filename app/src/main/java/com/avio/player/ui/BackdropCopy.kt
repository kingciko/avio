package com.avio.player.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer
import dev.chrisbanes.haze.hazeSource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.avio.player.data.ThemeSetting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Glass without real blur (before Android 12, weak devices): the static backdrop is copied
 * once, small and softly blurred. Each glass panel then only draws its own cut-out of that
 * copy under its tint, which costs no more than drawing a picture.
 */
object BackdropCopy {
    /** Width of the blurred copy in pixels; panels scale their cut-out up (bilinear). */
    private const val WIDTH = 160

    var bitmap: ImageBitmap? by mutableStateOf(null)
        private set
    /** Where the backdrop lies on the screen and how big it is (pixels). */
    internal var origin: Offset = Offset.Zero
    internal var size: IntSize = IntSize.Zero

    /** Pictures over the backdrop (film / series art): panels over them show their blurred copy. */
    class Layer {
        var bitmap: ImageBitmap? by mutableStateOf(null)
        var origin: Offset = Offset.Zero
        var size: IntSize = IntSize.Zero
    }
    val layers = androidx.compose.runtime.mutableStateListOf<Layer>()

    internal fun blurSmall(src: Bitmap): ImageBitmap {
        val soft = if (src.config == Bitmap.Config.ARGB_8888) src else src.copy(Bitmap.Config.ARGB_8888, false)
        val h = (WIDTH * src.height / src.width.toFloat()).roundToInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(soft, WIDTH, h, true).let {
            if (it === soft || !it.isMutable) it.copy(Bitmap.Config.ARGB_8888, true) else it
        }
        boxBlur(small, 4, 3)
        return small.asImageBitmap()
    }

    /** The soft colour light of the ambient backdrop (also drawn on screen). */
    fun DrawScope.drawAmbient(dark: Boolean, accent: Color) {
        val a = if (dark) 0.42f else 0.28f
        fun blob(color: Color, cx: Float, cy: Float, r: Float) = drawRect(
            Brush.radialGradient(listOf(color.copy(alpha = a), color.copy(alpha = 0f)),
                center = Offset(size.width * cx, size.height * cy), radius = size.maxDimension * r)
        )
        blob(accent, 0.12f, 0.08f, 0.55f)
        blob(Color(0xFF1E6FD0), 0.92f, 0.22f, 0.5f)
        blob(Color(0xFFA3214A), 0.62f, 1.0f, 0.55f)
        blob(Color(0xFF12807A), 0.05f, 0.95f, 0.4f)
    }

    /**
     * Records where the backdrop is and builds its blurred copy. [image] is the wallpaper
     * file, [resource] a drawable (brand picture); both null: ambient colours.
     */
    @Composable
    fun Source(modifier: Modifier, image: String?, resource: Int?, dimmed: Boolean): Modifier {
        val context = LocalContext.current
        var area by remember { mutableStateOf(IntSize.Zero) }
        val dark = ThemeSetting.isDark
        val accent = Az.Accent
        val bg = Az.Bg
        LaunchedEffect(area, image, resource, dark, accent, dimmed) {
            if (area.width <= 0 || area.height <= 0) return@LaunchedEffect
            val w = WIDTH
            val h = (WIDTH * area.height / area.width.toFloat()).roundToInt().coerceAtLeast(1)
            val built = withContext(Dispatchers.Default) {
                runCatching {
                    val out = ImageBitmap(w, h)
                    val canvas = androidx.compose.ui.graphics.Canvas(out)
                    val source: Bitmap? = when {
                        image != null -> decodeSmall({ BitmapFactory.decodeFile(image, it) }, w, h)
                        resource != null -> decodeSmall({ BitmapFactory.decodeResource(context.resources, resource, it) }, w, h)
                        else -> null
                    }
                    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, canvas, Size(w.toFloat(), h.toFloat())) {
                        drawRect(bg)
                        if (source != null) {
                            // Centre crop, like ContentScale.Crop on screen.
                            val scale = maxOf(w / source.width.toFloat(), h / source.height.toFloat())
                            val sw = (w / scale).roundToInt().coerceIn(1, source.width)
                            val sh = (h / scale).roundToInt().coerceIn(1, source.height)
                            drawImage(source.asImageBitmap(),
                                srcOffset = IntOffset((source.width - sw) / 2, (source.height - sh) / 2),
                                srcSize = IntSize(sw, sh), dstSize = IntSize(w, h), filterQuality = FilterQuality.Low)
                            if (dimmed) drawRect(Color.Black.copy(alpha = 0.35f))
                        } else drawAmbient(dark, accent)
                    }
                    source?.recycle()
                    boxBlur(out.asAndroidBitmap(), 4, 3)
                    out
                }.getOrNull()
            }
            bitmap = built
        }
        return modifier.onGloballyPositioned { c ->
            origin = c.positionOnScreen()
            size = c.size
            if (area != c.size) area = c.size
        }
    }

    private fun decodeSmall(decode: (BitmapFactory.Options) -> Bitmap?, w: Int, h: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decode(bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= w * 2 && bounds.outHeight / (sample * 2) >= h * 2) sample *= 2
        return decode(BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** A few box-blur passes in place (close to a Gaussian); the bitmap is tiny, so this is quick. */
    private fun boxBlur(bmp: Bitmap, radius: Int, passes: Int) {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        repeat(passes) {
            blurLine(px, tmp, w, h, radius, horizontal = true)
            blurLine(tmp, px, w, h, radius, horizontal = false)
        }
        bmp.setPixels(px, 0, w, 0, 0, w, h)
    }

    private fun blurLine(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val div = 2 * r + 1
        for (line in 0 until lines) {
            fun at(i: Int): Int {
                val k = i.coerceIn(0, len - 1)
                return if (horizontal) line * w + k else k * w + line
            }
            var a = 0; var rr = 0; var g = 0; var b = 0
            for (i in -r..r) { val c = src[at(i)]; a += c ushr 24; rr += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255 }
            for (i in 0 until len) {
                dst[at(i)] = ((a / div) shl 24) or ((rr / div) shl 16) or ((g / div) shl 8) or (b / div)
                val out = src[at(i - r)]; val inn = src[at(i + r + 1)]
                a += (inn ushr 24) - (out ushr 24)
                rr += ((inn shr 16) and 255) - ((out shr 16) and 255)
                g += ((inn shr 8) and 255) - ((out shr 8) and 255)
                b += (inn and 255) - (out and 255)
            }
        }
    }
}

/** Draws the panel's cut-out of the blurred backdrop copy behind its content. */
internal fun Modifier.backdropCopy(): Modifier = this.then(BackdropCopyElement(1f, 1f))

/** Like [backdropCopy], but fading out left to right between [solid] and [clear] (fractions of the width). */
internal fun Modifier.fadingBackdropCopy(solid: Float, clear: Float): Modifier = this.then(BackdropCopyElement(solid, clear))

private data class BackdropCopyElement(val solid: Float, val clear: Float) : ModifierNodeElement<BackdropCopyNode>() {
    override fun create() = BackdropCopyNode(solid, clear)
    override fun update(node: BackdropCopyNode) { node.solid = solid; node.clear = clear; node.invalidateDraw() }
    override fun InspectorInfo.inspectableProperties() { name = "backdropCopy" }
}

private class BackdropCopyNode(var solid: Float, var clear: Float) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
    private var pos = Offset.Zero

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val p = coordinates.positionOnScreen()
        if (p != pos) { pos = p; invalidateDraw() }
    }

    override fun ContentDrawScope.draw() {
        if (solid >= 1f) drawCopies(0f, size.width, 1f)
        else {
            // Fade without an offscreen layer: solid part, then strips of falling opacity.
            drawCopies(0f, size.width * solid, 1f)
            val steps = 10
            val from = size.width * solid
            val step = (size.width * clear - from) / steps
            for (i in 0 until steps) drawCopies(from + i * step, from + (i + 1) * step, 1f - (i + 0.5f) / steps)
        }
        drawContent()
    }

    private fun ContentDrawScope.drawCopies(x0: Float, x1: Float, alpha: Float) {
        if (x1 - x0 < 0.5f) return
        clipRect(left = x0, top = 0f, right = x1, bottom = size.height) {
            BackdropCopy.bitmap?.let { drawCut(it, BackdropCopy.origin, BackdropCopy.size, alpha) }
            for (layer in BackdropCopy.layers) layer.bitmap?.let { drawCut(it, layer.origin, layer.size, alpha) }
        }
    }

    /** Draws the part of [bmp] (covering [origin]/[area] on screen) that lies under this panel. */
    private fun DrawScope.drawCut(bmp: ImageBitmap, origin: Offset, area: IntSize, alpha: Float = 1f) {
        if (area.width <= 0 || area.height <= 0 || size.width < 1f || size.height < 1f) return
        val left = maxOf(pos.x, origin.x); val top = maxOf(pos.y, origin.y)
        val right = minOf(pos.x + size.width, origin.x + area.width)
        val bottom = minOf(pos.y + size.height, origin.y + area.height)
        if (right - left < 1f || bottom - top < 1f) return
        val k = bmp.width / area.width.toFloat()
        val sx = ((left - origin.x) * k).roundToInt().coerceIn(0, bmp.width - 1)
        val sy = ((top - origin.y) * k).roundToInt().coerceIn(0, bmp.height - 1)
        val sw = ((right - left) * k).roundToInt().coerceIn(1, bmp.width - sx)
        val sh = ((bottom - top) * k).roundToInt().coerceIn(1, bmp.height - sy)
        drawImage(bmp, srcOffset = IntOffset(sx, sy), srcSize = IntSize(sw, sh),
            dstOffset = IntOffset((left - pos.x).roundToInt(), (top - pos.y).roundToInt()),
            dstSize = IntSize((right - left).roundToInt(), (bottom - top).roundToInt()),
            alpha = alpha, filterQuality = FilterQuality.Low)
    }
}

/**
 * Film / series art behind a screen: glass panels over it show it blurred. Android 12+
 * blurs it live; before, the drawn area is copied after every picture change and blurred
 * small, and the panels draw their cut-out of that copy.
 */
@Composable
fun Modifier.glassBackdrop(key: Any?): Modifier {
    val state = GlassRoot.state
    if (state != null && state.blurEnabled) return this.hazeSource(state, zIndex = 0.4f)
    val layer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val entry = remember { BackdropCopy.Layer() }
    androidx.compose.runtime.DisposableEffect(entry) {
        BackdropCopy.layers.add(entry)
        onDispose { BackdropCopy.layers.remove(entry) }
    }
    val dark = ThemeSetting.isDark
    LaunchedEffect(key, dark) {
        // Twice: once the picture is usually there, and again for slow loads and cross-fades.
        for (wait in longArrayOf(450L, 1200L)) {
            kotlinx.coroutines.delay(wait)
            if (layer.size.width <= 0 || layer.size.height <= 0) continue
            val shot = runCatching { layer.toImageBitmap() }.getOrNull() ?: continue
            entry.bitmap = withContext(Dispatchers.Default) {
                runCatching { BackdropCopy.blurSmall(shot.asAndroidBitmap()) }.getOrNull()
            } ?: entry.bitmap
        }
    }
    return this
        .onGloballyPositioned { entry.origin = it.positionOnScreen(); entry.size = it.size }
        .drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        }
}
