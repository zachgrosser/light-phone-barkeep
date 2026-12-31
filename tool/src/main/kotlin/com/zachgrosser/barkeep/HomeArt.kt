package com.zachgrosser.barkeep

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// The outlines on either side of the home screen's tiles. They're drawn as if a tile is 100 high,
// each one standing on 0,0.
internal class Outline(val path: Path, val x: Float, val y: Float = SHELF)

// [left] and [right] are placed from their own edge of the tile.
internal class TileArt(val left: List<Outline>, val right: List<Outline>)

private const val SHELF = 95f
private const val LINE = 0.65f
// A tile on the Light Phone III is this wide. A narrower one gets smaller drawings.
private const val TILE_WIDTH = 190f

internal val COLLECTION_ART by lazy {
    TileArt(
        left = listOf(Outline(outline(WINE), 13f), Outline(outline(WHISKY), 34.5f), Outline(outline(BITTERS), 53f)),
        right = listOf(Outline(outline(CHAMPAGNE), 14.5f), Outline(outline(TEQUILA), 37f), Outline(outline(LIQUEUR), 54.5f)),
    )
}

internal val RECIPE_ART by lazy {
    TileArt(
        left = listOf(Outline(outline(SHAKER), 15f), Outline(citrusWheel(11f), 41f, 37f), Outline(outline(ROCKS_GLASS), 41f)),
        right = listOf(Outline(outline(MEXICAN_ELBOW), 30f, 49.5f), Outline(outline(HIGHBALL), 14f), Outline(outline(COUPE), 39f)),
    )
}

internal fun DrawScope.drawArt(art: TileArt, color: Color) {
    val scale = min(size.height / 100f, size.width / TILE_WIDTH)
    val top = (size.height - 100f * scale) / 2
    val stroke = Stroke(LINE, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun draw(outline: Outline, x: Float) = withTransform({
        translate(x, top + outline.y * scale)
        scale(scale, scale, Offset.Zero)
    }) { drawPath(outline.path, color, style = stroke) }
    art.left.forEach { draw(it, it.x * scale) }
    art.right.forEach { draw(it, size.width - it.x * scale) }
}

private fun outline(data: String): Path = PathParser().parsePathString(data).toPath()

private fun citrusWheel(radius: Float) = Path().apply {
    addOval(Rect(Offset.Zero, radius))
    val flesh = radius * 0.8f
    val step = 360f / 8
    val gap = 7f
    repeat(8) { i ->
        val start = i * step + gap
        val middle = Math.toRadians(i * step + step / 2.0).toFloat()
        moveTo(cos(middle) * flesh * 0.22f, sin(middle) * flesh * 0.22f)
        arcTo(Rect(Offset.Zero, flesh), start, step - 2 * gap, forceMoveTo = false)
        close()
    }
}

private const val WINE =
    "M-2.5 -68H2.5V-46C2.5 -41 8 -41 8 -34V-2Q8 0 6 0H-6Q-8 0 -8 -2V-34C-8 -41 -2.5 -41 -2.5 -46Z" +
        "M-2.5 -62H2.5M-8 -26H8M-8 -10H8"
private const val WHISKY =
    "M-3 -44H3V-36Q3 -33 6 -33H8Q10.5 -33 10.5 -30V-2Q10.5 0 8.5 0H-8.5Q-10.5 0 -10.5 -2V-30Q-10.5 -33 -8 -33H-6Q-3 -33 -3 -36Z" +
        "M-4 -51H4V-44H-4ZM-6.5 -23H6.5V-8H-6.5Z"
private const val BITTERS =
    "M-2 -28H2V-23C2 -20 5 -20 5 -17V-1.5Q5 0 3.5 0H-3.5Q-5 0 -5 -1.5V-17C-5 -20 -2 -20 -2 -23Z" +
        "M-2.8 -32H2.8V-28H-2.8ZM-5 -13H5"
private const val CHAMPAGNE =
    "M-2.8 -64H2.8V-52C2.8 -40 9.5 -38 9.5 -24V-2Q9.5 0 7.5 0H-7.5Q-9.5 0 -9.5 -2V-24C-9.5 -38 -2.8 -40 -2.8 -52Z" +
        "M-3.6 -68H3.6V-64H-3.6ZM-3.2 -46L0 -42L3.2 -46M-9.5 -20H9.5M-9.5 -8H9.5"
private const val TEQUILA =
    "M-2.5 -36H2.5V-30C2.5 -27 10 -27 10 -18V-5Q10 0 5 0H-5Q-10 0 -10 -5V-18C-10 -27 -2.5 -27 -2.5 -30Z" +
        "M-3.5 -36V-40Q-3.5 -43 0 -43Q3.5 -43 3.5 -40V-36ZM-5 -12A5 5 0 1 0 5 -12A5 5 0 1 0 -5 -12"
private const val LIQUEUR =
    "M-1.6 -26H1.6V-20C1.6 -15 5 -8 5 -1.5Q5 0 3.5 0H-3.5Q-5 0 -5 -1.5C-5 -8 -1.6 -15 -1.6 -20ZM-2.3 -29.5H2.3V-26H-2.3Z"
private const val SHAKER =
    "M-9.5 -36L-7 -1.5Q-7 0 -5.5 0H5.5Q7 0 7 -1.5L9.5 -36ZM-9.5 -36C-9.5 -44 -5 -46 -4.5 -49H4.5C5 -46 9.5 -44 9.5 -36" +
        "M-4 -49V-55Q-4 -58 0 -58Q4 -58 4 -55V-49"
private const val ROCKS_GLASS =
    "M-10 -22L-8.5 -1.5Q-8.5 0 -7 0H7Q8.5 0 8.5 -1.5L10 -22ZM-9.5 -15H-6M4.5 -15H9.5M-6 -17L2 -19L4.5 -10L-3.5 -8Z"
private const val COUPE =
    "M-12 -36C-12 -26 -6 -23 0 -23C6 -23 12 -26 12 -36ZM-11.2 -32H11.2M0 -23V-2M-7 0H7Q4 -1.5 0 -2Q-4 -1.5 -7 0"
private const val HIGHBALL =
    "M-7 -37L-6 -1.5Q-6 0 -4.5 0H4.5Q6 0 6 -1.5L7 -37ZM-6.7 -29H6.7M1 -29L5 -46M-4 -25H2V-19H-4ZM-3 -15H3.5V-9H-3Z"
// The hand press for limes, open, with a few drops.
private const val MEXICAN_ELBOW =
    "M-20 -8Q-22.5 -8 -22.5 -10.5Q-22.5 -13 -20 -13M-20 -8H-17C-16.5 -1 -13 1.5 -9 1.5C-5 1.5 -1.5 -1 -1 -8H20Q22 -8 22 -6.5Q22 -5 20 -5H-1.5" +
        "M-20 -13L-16.5 -14C-16 -20 -13 -23 -9.5 -23.5C-5.5 -24 -2.5 -22 -1 -18L19 -23.5Q21 -24 21.5 -22.5Q22 -21 20 -20.4L-0.5 -14.8L-16.5 -10.5" +
        "M-11.5 4V5.5M-9 4.5V7M-6.5 4V5.5"
