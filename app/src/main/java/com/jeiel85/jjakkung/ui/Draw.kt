package com.jeiel85.jjakkung.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.jeiel85.jjakkung.core.Table
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** The light a table lies in. */
class Light(val name: String, ground: Long, mat: Long, ink: Long) { val ground = Color(ground); val mat = Color(mat); val ink = Color(ink) }
val LIGHTS = listOf(Light("아침 판", 0xFFF8EFE2, 0xFFEBDCC6, 0xFF4A3524), Light("한낮 판", 0xFFE6F1EC, 0xFFCFE2D9, 0xFF22443B), Light("노을 판", 0xFFF8E6DE, 0xFFEFCFC2, 0xFF5B2E27), Light("달밤 판", 0xFF1C2436, 0xFF2C3852, 0xFFE9EDF7))
val Table.light get() = LIGHTS[(number - 1) % LIGHTS.size]
/** What each kind of tile shows, as a screen reader says it. Every kind has its own shape and its own colour. */
val NAMES = listOf("해", "달", "별", "구름", "꽃", "잎", "물방울", "하트", "버섯", "포도", "물고기", "집", "우산", "산")
private val INKS = listOf(0xFFF08A3C, 0xFF6C7BD1, 0xFFF2C230, 0xFF7CC4EE, 0xFFEF7FA8, 0xFF58B368, 0xFF3F8FE0, 0xFFE5534B, 0xFFC8553D, 0xFF8E5BC8, 0xFF2BB5A0, 0xFFA87448, 0xFFD9439A, 0xFF6B8794).map { Color(it) }
private val FACE = Color(0xFFFFFAF0); private val EDGE = Color(0xFFD9C4A8)

/** Where the cells of a table lie in [area]; the same for the screen and the touches. A margin is left all round, for the lines that run outside. */
class Plot(val table: Table, area: Rect, most: Float) {
    /** A split screen can leave no room at all; the cells are then small, never of no size. */
    val c = minOf(area.width / (table.wide + 1.1f), area.height / (table.tall + 1.1f), most).coerceAtLeast(4f)
    val left = area.center.x - table.wide * c / 2
    val top = area.center.y - table.tall * c / 2
    fun cellAt(p: Offset): Int? {
        val x = floor((p.x - left) / c).toInt(); val y = floor((p.y - top) / c).toInt()
        return if (x in 0 until table.wide && y in 0 until table.tall) y * table.wide + x else null
    }
    /** The middle of the cell in column [x] and row [y], which need not be whole while a tile slides. */
    fun middle(x: Float, y: Float) = Offset(left + (x + .5f) * c, top + (y + .5f) * c)
    /** A point of a line between two tiles: the middle of a cell, or for one outside the table a spot a third of a cell beyond its edge. */
    fun corner(x: Int, y: Int) = Offset(left + (if (x < 0) -.32f else if (x >= table.wide) table.wide + .32f else x + .5f) * c, top + (if (y < 0) -.32f else if (y >= table.tall) table.tall + .32f else y + .5f) * c)
}

/** The mat the tiles lie on. */
fun DrawScope.mat(plot: Plot, light: Light) {
    val c = plot.c; val rim = c * .5f; val t = plot.table
    drawRoundRect(lerp(light.mat, light.ink, .2f), Offset(plot.left - rim, plot.top - rim + c * .07f), Size(t.wide * c + rim * 2, t.tall * c + rim * 2), CornerRadius(c * .5f))
    drawRoundRect(light.mat, Offset(plot.left - rim, plot.top - rim), Size(t.wide * c + rim * 2, t.tall * c + rim * 2), CornerRadius(c * .5f))
}

/** A tile of [kind] with its middle at [at]. [lift] from 0 to 1 raises it and rings it in [ring]; [alpha] fades it and [grow] scales it. */
fun DrawScope.tile(at: Offset, c: Float, kind: Int, lift: Float = 0f, ring: Color = Color.Unspecified, alpha: Float = 1f, grow: Float = 1f) {
    if (alpha <= 0f || c <= 0f) return
    val s = c * .9f * grow; val o = at - Offset(0f, c * .07f * lift); val round = CornerRadius(s * .2f)
    drawRoundRect(Color.Black.copy(alpha = (.1f + .08f * lift) * alpha), Offset(o.x - s / 2, o.y - s / 2 + s * (.1f + .08f * lift)), Size(s, s), round)
    drawRoundRect(EDGE.copy(alpha = alpha), Offset(o.x - s / 2, o.y - s / 2 + s * .06f), Size(s, s), round)
    drawRoundRect(FACE.copy(alpha = alpha), Offset(o.x - s / 2, o.y - s / 2), Size(s, s), round)
    if (lift > 0f && ring != Color.Unspecified) drawRoundRect(ring.copy(alpha = lift * alpha), Offset(o.x - s / 2, o.y - s / 2), Size(s, s), round, style = Stroke(s * .06f))
    motif(o, s * .74f, kind, alpha)
}

/** The picture of [kind] in a square of side [s] about [o]. */
fun DrawScope.motif(o: Offset, s: Float, kind: Int, alpha: Float = 1f) {
    val ink = INKS[kind.mod(INKS.size)].copy(alpha = alpha); val dark = lerp(INKS[kind.mod(INKS.size)], Color.Black, .22f).copy(alpha = alpha); val pale = lerp(INKS[kind.mod(INKS.size)], Color.White, .5f).copy(alpha = alpha)
    val white = Color.White.copy(alpha = alpha); val cream = Color(0xFFF6E7C8).copy(alpha = alpha)
    fun p(x: Float, y: Float) = Offset(o.x + x * s, o.y + y * s)
    fun shape(vararg xy: Float) = Path().apply { moveTo(o.x + xy[0] * s, o.y + xy[1] * s); for (i in 2 until xy.size step 2) lineTo(o.x + xy[i] * s, o.y + xy[i + 1] * s); close() }
    when (kind.mod(NAMES.size)) {
        0 -> { // sun
            for (k in 0 until 8) { val a = k * PI.toFloat() / 4; drawLine(ink, p(cos(a) * .3f, sin(a) * .3f), p(cos(a) * .42f, sin(a) * .42f), s * .07f, StrokeCap.Round) }
            drawCircle(ink, s * .22f, o); drawCircle(pale, s * .08f, p(-.07f, -.07f))
        }
        1 -> { // moon: a disc with a bite out of it
            val whole = Path().apply { addOval(Rect(p(0f, 0f), s * .36f)) }; val bite = Path().apply { addOval(Rect(p(.17f, -.1f), s * .3f)) }
            drawPath(Path.combine(PathOperation.Difference, whole, bite), ink)
        }
        2 -> drawPath(Path().apply { for (k in 0 until 10) { val a = -PI.toFloat() / 2 + k * PI.toFloat() / 5; val r = if (k % 2 == 0) .4f else .17f; val q = p(cos(a) * r, sin(a) * r); if (k == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y) }; close() }, ink) // star
        3 -> { // cloud
            drawCircle(ink, s * .16f, p(-.2f, .06f)); drawCircle(ink, s * .22f, p(-.02f, -.06f)); drawCircle(ink, s * .16f, p(.2f, .05f))
            drawRoundRect(ink, p(-.36f, .04f), Size(s * .72f, s * .18f), CornerRadius(s * .09f)); drawCircle(pale, s * .07f, p(-.08f, -.12f))
        }
        4 -> { for (k in 0 until 5) { val a = -PI.toFloat() / 2 + k * 2 * PI.toFloat() / 5; drawCircle(ink, s * .16f, p(cos(a) * .22f, sin(a) * .22f)) }; drawCircle(Color(0xFFF7D154).copy(alpha = alpha), s * .12f, o) } // flower
        5 -> { // leaf
            drawPath(Path().apply { moveTo(p(-.32f, .32f).x, p(-.32f, .32f).y); quadraticTo(p(-.36f, -.3f).x, p(-.36f, -.3f).y, p(.32f, -.34f).x, p(.32f, -.34f).y); quadraticTo(p(.36f, .28f).x, p(.36f, .28f).y, p(-.32f, .32f).x, p(-.32f, .32f).y); close() }, ink)
            drawLine(pale, p(-.24f, .24f), p(.2f, -.22f), s * .045f, StrokeCap.Round)
        }
        6 -> { // drop
            drawPath(Path().apply { val t = p(0f, -.4f); moveTo(t.x, t.y)
                cubicTo(p(.1f, -.16f).x, p(.1f, -.16f).y, p(.28f, 0f).x, p(.28f, 0f).y, p(.28f, .14f).x, p(.28f, .14f).y); cubicTo(p(.28f, .31f).x, p(.28f, .31f).y, p(.14f, .4f).x, p(.14f, .4f).y, p(0f, .4f).x, p(0f, .4f).y)
                cubicTo(p(-.14f, .4f).x, p(-.14f, .4f).y, p(-.28f, .31f).x, p(-.28f, .31f).y, p(-.28f, .14f).x, p(-.28f, .14f).y); cubicTo(p(-.28f, 0f).x, p(-.28f, 0f).y, p(-.1f, -.16f).x, p(-.1f, -.16f).y, t.x, t.y); close() }, ink)
            drawOval(pale, p(-.17f, .04f), Size(s * .1f, s * .16f))
        }
        7 -> drawPath(Path().apply { val b = p(0f, .36f); moveTo(b.x, b.y) // heart
            cubicTo(p(-.52f, 0f).x, p(-.52f, 0f).y, p(-.28f, -.46f).x, p(-.28f, -.46f).y, p(0f, -.16f).x, p(0f, -.16f).y); cubicTo(p(.28f, -.46f).x, p(.28f, -.46f).y, p(.52f, 0f).x, p(.52f, 0f).y, b.x, b.y); close() }, ink)
        8 -> { // mushroom
            drawRoundRect(cream, p(-.12f, -.04f), Size(s * .24f, s * .42f), CornerRadius(s * .1f))
            drawPath(Path().apply { arcTo(Rect(p(-.38f, -.38f), p(.38f, .3f)), 180f, 180f, true); close() }, ink)
            drawCircle(white, s * .06f, p(-.16f, -.16f)); drawCircle(white, s * .05f, p(.12f, -.22f)); drawCircle(white, s * .04f, p(.02f, -.06f))
        }
        9 -> { // grapes
            drawLine(Color(0xFF58B368).copy(alpha = alpha), p(0f, -.26f), p(.07f, -.4f), s * .06f, StrokeCap.Round)
            for ((x, y) in listOf(-.22f to -.14f, 0f to -.14f, .22f to -.14f, -.11f to .06f, .11f to .06f, 0f to .26f)) { drawCircle(ink, s * .125f, p(x, y)); drawCircle(pale, s * .035f, p(x - .04f, y - .04f)) }
        }
        10 -> { // fish
            drawPath(shape(.1f, 0f, .38f, -.22f, .38f, .22f), dark); drawOval(ink, p(-.38f, -.2f), Size(s * .58f, s * .4f))
            drawCircle(white, s * .055f, p(-.2f, -.04f)); drawCircle(Color(0xFF33261A).copy(alpha = alpha), s * .028f, p(-.2f, -.04f))
        }
        11 -> { drawRect(ink, p(-.24f, -.04f), Size(s * .48f, s * .38f)); drawPath(shape(-.38f, -.02f, 0f, -.38f, .38f, -.02f), dark); drawRoundRect(cream, p(-.07f, .12f), Size(s * .14f, s * .22f), CornerRadius(s * .03f)) } // house
        12 -> { // umbrella
            drawPath(Path().apply { arcTo(Rect(p(-.38f, -.36f), p(.38f, .4f)), 180f, 180f, true); close() }, ink)
            drawPath(Path().apply { moveTo(p(0f, 0f).x, p(0f, 0f).y); lineTo(p(0f, .3f).x, p(0f, .3f).y); quadraticTo(p(0f, .4f).x, p(0f, .4f).y, p(-.11f, .36f).x, p(-.11f, .36f).y) }, dark, style = Stroke(s * .06f, cap = StrokeCap.Round))
        }
        else -> { drawPath(shape(.02f, .32f, .22f, -.04f, .42f, .32f), pale); drawPath(shape(-.42f, .32f, -.1f, -.34f, .22f, .32f), ink); drawPath(shape(-.1f, -.34f, -.2f, -.13f, -.1f, -.18f, -.02f, -.1f, .0f, -.14f), white) } // mountains
    }
}

/** A table as it lay at the start, as a picture for the album. */
fun portrait(table: Table, side: Int = 420) = ImageBitmap(side, side).also {
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(side.toFloat(), side.toFloat())) {
        val plot = Plot(table, Rect(0f, 0f, side.toFloat(), side.toFloat()), side.toFloat())
        mat(plot, table.light)
        for (cell in 0 until table.cells) tile(plot.middle((cell % table.wide).toFloat(), (cell / table.wide).toFloat()), plot.c, table.start[cell])
    }
}
