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
internal fun Modifier.backdropCopy(): Modifier = this.then(BackdropCopyElement)

private data object BackdropCopyElement : ModifierNodeElement<BackdropCopyNode>() {
    override fun create() = BackdropCopyNode()
    override fun update(node: BackdropCopyNode) {}
    override fun InspectorInfo.inspectableProperties() { name = "backdropCopy" }
}

private class BackdropCopyNode : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
    private var pos = Offset.Zero

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val p = coordinates.positionOnScreen()
        if (p != pos) { pos = p; invalidateDraw() }
    }

    override fun ContentDrawScope.draw() {
        val bmp = BackdropCopy.bitmap
        val full = BackdropCopy.size
        if (bmp != null && full.width > 0 && size.width >= 1f && size.height >= 1f) {
            val k = bmp.width / full.width.toFloat()
            val rel = pos - BackdropCopy.origin
            val sw = (size.width * k).roundToInt().coerceIn(1, bmp.width)
            val sh = (size.height * k).roundToInt().coerceIn(1, bmp.height)
            val sx = (rel.x * k).roundToInt().coerceIn(0, bmp.width - sw)
            val sy = (rel.y * k).roundToInt().coerceIn(0, bmp.height - sh)
            drawImage(bmp, srcOffset = IntOffset(sx, sy), srcSize = IntSize(sw, sh),
                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Low)
        }
        drawContent()
    }
}
