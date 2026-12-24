package com.jeiel85.jjakkung.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.jjakkung.core.Joined
import com.jeiel85.jjakkung.core.Pairing
import com.jeiel85.jjakkung.core.Table
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        val sp = getSharedPreferences("play", Context.MODE_PRIVATE)
        setContent {
            var number by remember { mutableIntStateOf(sp.getInt("table", 1)) }
            var album by rememberSaveable { mutableStateOf(false) }
            var on by remember { mutableStateOf(sp.getBoolean("sound", true)) }
            val pairing = remember(number) { Pairing(Table(number), sp.getString("log", "").orEmpty()) }
            val hour = if (album) LIGHTS[0] else pairing.table.light
            sound.on = on
            LaunchedEffect(hour) { (if (hour.ground.luminance() < .4f) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)).let { enableEdgeToEdge(it, it) } }
            MaterialTheme(lightColorScheme(primary = hour.ink, surface = hour.ground, onSurface = hour.ink)) {
                Box(Modifier.fillMaxSize().background(hour.ground)) {
                    if (album) Album(if (pairing.done) number else number - 1, hour) { album = false }
                    else key(number) {
                        Play(pairing, sound, on, { on = !on; sp.edit { putBoolean("sound", on) } }, { sp.edit { putString("log", it) } }, { album = true }) {
                            sp.edit { putInt("table", number + 1); putString("log", "") }; number++
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private val WORDS = listOf("짝은 돌아가도 만나요.", "막힌 길 옆에 트인 길이 있어요.", "하나를 치우면 다음이 보여요.", "천천히 둘러봐도 괜찮아요.", "오늘도 가지런히 비웠어요.")
private val SLIDES = listOf("", "아래로 모여요", "왼쪽으로 모여요", "위로 모여요", "오른쪽으로 모여요")

/** A pair that has just been joined: the two tiles, where they lay, and the line between them, shown for a moment while they fade. [t] runs from 0 to 1. */
private class Leave(val made: Joined, val kind: Int, val from: Offset, val to: Offset) { var t = 0f }
private class Mote(var at: Offset, val speed: Offset, var life: Float, val size: Float, val beat: Float)

@Composable
private fun Play(pairing: Pairing, sound: Sound, soundOn: Boolean, setSound: () -> Unit, save: (String) -> Unit, album: () -> Unit, next: () -> Unit) {
    val table = pairing.table; val light = table.light
    val haptic = LocalHapticFeedback.current
    var version by remember { mutableIntStateOf(0) }
    var time by remember { mutableFloatStateOf(0f) }
    var finished by remember { mutableStateOf(pairing.done) }
    // The cell whose tile is chosen, or -1.
    var picked by remember { mutableIntStateOf(-1) }
    // Where every tile is shown, by its number, in cells: it glides to the cell it lies on.
    val sx = remember { FloatArray(table.cells) { (it % table.wide).toFloat() } }; val sy = remember { FloatArray(table.cells) { (it / table.wide).toFloat() } }
    remember { for (cell in 0 until table.cells) { val id = pairing.tile(cell); if (id >= 0) { sx[id] = (cell % table.wide).toFloat(); sy[id] = (cell / table.wide).toFloat() } }; 0 }
    val leaving = remember { ArrayList<Leave>() }
    // Tiles of a kind that were tried but have no line between them shake their heads: by number, how far the shake has got from 0 to 1.
    val shakes = remember { HashMap<Int, Float>() }
    val motes = remember { ArrayList<Mote>() }
    // Counts the mixings shown, and for a moment after one the screen says so.
    var mixed by remember { mutableIntStateOf(0) }; var telling by remember { mutableStateOf(false) }
    LaunchedEffect(mixed) { if (mixed > 0) { telling = true; delay(2600); telling = false } }

    /** Joins the tiles on [a] and [b] when they are a pair, and the screen follows; false when they are not. */
    fun join(a: Int, b: Int): Boolean {
        val kind = pairing.at(a); val made = pairing.join(a, b) ?: return false
        leaving += Leave(made, kind, Offset(sx[made.before[a]], sy[made.before[a]]), Offset(sx[made.before[b]], sy[made.before[b]]))
        picked = -1; version++; save(pairing.log); sound.place(pairing.count); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (made.mixed != null) mixed++
        return true
    }

    /** A touch on [cell]: it chooses a tile, joins it to the one chosen before, or chooses it instead. */
    fun touch(cell: Int) {
        if (pairing.done) return
        if (pairing.at(cell) < 0 || picked == cell) { picked = -1; version++; return }
        if (picked < 0) { picked = cell; sound.tok(.1f); version++; return }
        if (join(picked, cell)) return
        // Of a kind but with no line between them: both shake, and the one touched last stays chosen.
        if (pairing.at(picked) == pairing.at(cell)) { shakes[pairing.tile(picked)] = 0f; shakes[pairing.tile(cell)] = 0f; sound.tok(.18f) } else sound.tok(.1f)
        picked = cell; version++
    }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val px = LocalDensity.current.density
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val wide = w > h; val bar = 60 * px; val gap = 4 * px
        // On a screen wider than tall the table takes the whole height and both bars stand in the column beside it.
        val area = if (wide) Rect(gap, gap, w * .58f, h - gap) else Rect(gap, bar, w - gap, h - bar - 4 * px)
        val plot = remember(w, h) { Plot(table, area, 70 * px) }
        val c = plot.c

        LaunchedEffect(w, h) {
            var last = 0L
            while (true) withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.04f); last = t
                var gliding = false
                for (cell in 0 until table.cells) {
                    val id = pairing.tile(cell); if (id < 0) continue
                    val tx = (cell % table.wide).toFloat(); val ty = (cell / table.wide).toFloat()
                    if (abs(sx[id] - tx) > .004f || abs(sy[id] - ty) > .004f) { val k = minOf(1f, dt * 14f); sx[id] += (tx - sx[id]) * k; sy[id] += (ty - sy[id]) * k; gliding = true } else { sx[id] = tx; sy[id] = ty }
                }
                // The table is drawn anew only while something on it moves.
                if (gliding || leaving.isNotEmpty() || shakes.isNotEmpty() || finished || motes.isNotEmpty()) time += dt
                leaving.removeAll { l -> l.t += dt / .42f; l.t >= 1f }
                for (id in shakes.keys.toList()) { val v = shakes.getValue(id) + dt / .35f; if (v >= 1f) shakes.remove(id) else shakes[id] = v }
                if (pairing.done && leaving.isEmpty() && !finished) { finished = true; sound.bowl(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                motes.removeAll { f -> f.at += f.speed * dt; f.life -= dt * .14f; f.life <= 0 }
                if (finished && motes.size < 26 && Random.nextFloat() < dt * 5) motes += Mote(Offset(Random.nextFloat() * w, h * (.1f + Random.nextFloat() * .7f)), Offset((Random.nextFloat() - .5f) * 24 * px, (10 + Random.nextFloat() * 22) * px), 1f, (1.8f + Random.nextFloat() * 2.2f) * px, Random.nextFloat() * 6f)
            }
        }

        val saying = if (version >= 0 && finished) "${table.number}번째 판의 짝 ${table.cells / 2}쌍을 모두 맞췄어요" else "${table.number}번째 판, 가로 ${table.wide}칸 세로 ${table.tall}칸, 패 ${pairing.left}개 남음"
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = saying }.pointerInput(w, h) {
            awaitEachGesture {
                val down = awaitFirstDown(); down.consume()
                val cell = plot.cellAt(down.position); var up: Offset? = null
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    // A touch that the system takes away comes as a lift already used up: it touches no tile.
                    if (!change.pressed) { if (!change.isConsumed) up = change.position; change.consume(); break }
                    change.consume()
                }
                if (cell != null && up != null && plot.cellAt(up) == cell) touch(cell)
            }
        }) {
            time; version
            mat(plot, light)
            for (cell in 0 until table.cells) {
                val id = pairing.tile(cell); if (id < 0 || cell == picked) continue
                val shake = shakes[id]?.let { sin(it * 6 * Math.PI.toFloat()) * (1f - it) * .07f } ?: 0f
                tile(plot.middle(sx[id] + shake, sy[id]), c, pairing.kindOf(id))
            }
            // The chosen tile is above its neighbours.
            if (picked >= 0) pairing.tile(picked).let { id -> if (id >= 0) { val shake = shakes[id]?.let { sin(it * 6 * Math.PI.toFloat()) * (1f - it) * .07f } ?: 0f; tile(plot.middle(sx[id] + shake, sy[id]), c, pairing.kindOf(id), lift = 1f, ring = light.ink) } }
            // A pair that has just been joined: the line between the two, and the two fading.
            for (l in leaving) {
                val a = (1f - l.t * l.t).coerceIn(0f, 1f); val points = l.made.line.map { (x, y) -> plot.corner(x, y) }
                val path = Path().apply { moveTo(points[0].x, points[0].y); for (q in points.drop(1)) lineTo(q.x, q.y) }
                drawPath(path, light.ink.copy(alpha = .55f * a), style = Stroke(c * .09f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                tile(plot.middle(l.from.x, l.from.y), c, l.kind, lift = 1f, ring = light.ink, alpha = a, grow = 1f + .12f * l.t); tile(plot.middle(l.to.x, l.to.y), c, l.kind, lift = 1f, ring = light.ink, alpha = a, grow = 1f + .12f * l.t)
            }
            for (f in motes) { val a = (f.life * 3).coerceAtMost(1f); drawCircle(Color.White.copy(alpha = .85f * a), f.size * (.8f + .2f * sin(time * 3f + f.beat)), f.at + Offset(sin(time * 1.3f + f.beat) * 6 * px, 0f)) }
        }
        // The table as a screen reader meets it: every tile with what it shows.
        if (version >= 0 && !pairing.done) for (cell in 0 until table.cells) {
            val kind = pairing.at(cell); if (kind < 0) continue
            val words = "${cell / table.wide + 1}행 ${cell % table.wide + 1}열 ${NAMES[kind]}" + if (cell == picked) ", 고름" else ""
            val m = plot.middle((cell % table.wide).toFloat(), (cell / table.wide).toFloat())
            Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset((m.x - c / 2).roundToInt(), (m.y - c / 2).roundToInt()) }.size((c / px).dp).semantics {
                contentDescription = words
                onClick("고르기") { touch(cell); true }
            })
        }
        Row(Modifier.align(Alignment.TopEnd).fillMaxWidth(if (wide) .42f else 1f).height(60.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            // The count and the way the tiles close up stand under the title: beside it, on a narrow phone, the way was cut off, and it is said nowhere else.
            Column(Modifier.weight(1f)) {
                Text("${table.number}번째 판", fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = light.ink, maxLines = 1, softWrap = false)
                Text(if (version >= 0) "${pairing.left / 2}쌍 남음 · ${if (table.slide == Table.STAY) light.name.substringBefore(' ') else SLIDES[table.slide]}" else "", color = light.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Tool(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", light.ink, setSound)
            Tool(Icons.Outlined.GridView, "지나온 판 보기", light.ink, album)
        }
        if (!finished) Row(Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).fillMaxWidth(if (wide) .42f else 1f).height(60.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (telling) "이을 짝이 없어 패를 섞었어요" else if (table.number < 3) "같은 그림 둘을 눌러요. 두 번까지 꺾는 길로 이어지면 짝이에요" else "",
                Modifier.weight(1f).padding(start = 4.dp), color = light.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Tool(Icons.AutoMirrored.Outlined.Undo, "하나 되돌리기", light.ink) {
                if (!pairing.undo()) return@Tool
                // The two tiles are back at once and glide to their cells from where they faded.
                leaving.clear(); shakes.clear(); picked = -1; version++; save(pairing.log); sound.tok(.18f)
            }
            Tool(Icons.Outlined.Lightbulb, "하나 이어 주기", light.ink) { pairing.hint()?.let { (a, b) -> join(a, b) } }
        }
        // On a wide screen the panel stays under the top bar, so the sound and album buttons can still be pressed.
        AnimatedVisibility(finished, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter).padding(top = if (wide) 60.dp else 0.dp).fillMaxWidth(if (wide) .42f else 1f), enter = slideInVertically { it / 2 } + fadeIn()) {
            Column(Modifier.verticalScroll(rememberScrollState()).background(light.ground.copy(alpha = .9f)).padding(24.dp)) {
                Text("${table.cells / 2}쌍을 모두\n맞췄어요", color = light.ink, fontSize = 30.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                Text((if (pairing.mixes == 0) "한 번도 섞지 않았어요. " else "${pairing.mixes}번 섞었지만 괜찮아요. ") + WORDS[table.number % WORDS.size], Modifier.padding(top = 8.dp, bottom = 20.dp), color = light.ink, fontSize = 16.sp)
                Button(next, Modifier.widthIn(max = 360.dp).fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(light.ink, light.ground)) { Text("다음 판으로", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, name: String, ink: Color, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, name, tint = ink) }

@Composable
private fun Album(done: Int, hour: Light, back: () -> Unit) {
    BackHandler(onBack = back)
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = WindowInsets.safeDrawing.add(WindowInsets(16.dp, 0.dp, 16.dp, 24.dp)).asPaddingValues(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 8.dp)) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = hour.ink) }
                Text(if (done == 0) "아직 비운 판이\n없어요" else "비운 판\n${done}개", fontSize = 28.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, color = hour.ink)
            }
        }
        items(done) { k ->
            val i = done - k
            // Drawn once and off the main thread, so that scrolling only moves pictures.
            val card by produceState<Pair<Table, ImageBitmap>?>(null, i) { value = withContext(Dispatchers.Default) { Table(i).let { it to portrait(it) } } }
            val light = card?.first?.light ?: hour
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(if (card == null) hour.ink.copy(alpha = .08f) else lerpGround(light))) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "${i}번째 판" }) {
                    card?.let { drawImage(it.second, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium) }
                }
                Text("${i}번째 · ${light.name}", Modifier.padding(start = 14.dp, bottom = 12.dp), color = if (card == null) hour.ink else light.ink, fontSize = 14.sp)
            }
        }
    }
}

/** A card is a little apart from the page it lies on, also when both have the same light. */
private fun lerpGround(hour: Light) = androidx.compose.ui.graphics.lerp(hour.ground, hour.ink, .07f)
