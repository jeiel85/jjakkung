package com.jeiel85.jjakkung.core

import kotlin.random.Random

/**
 * What came of joining two tiles: the [line] drawn between them as its end points and corners, each a column and a row that may lie one outside the table;
 * the tiles as they lay [before], and as they lie [after] they slid; and after that, if no pair could be joined any more, as they lie [mixed] (else null).
 * Every tile keeps its own number through all of it: the arrays give, for every cell, the number of the tile there or -1.
 */
class Joined(val a: Int, val b: Int, val line: List<Pair<Int, Int>>, val before: IntArray, val after: IntArray, val mixed: IntArray?)

/** One table being played: the pairs joined so far. [log] is an earlier [Pairing.log]. */
class Pairing(val table: Table, log: String = "") {
    private val wide = table.wide; private val tall = table.tall
    /** For every cell the number of the tile on it, or -1. A tile's number is the cell it lay on at the very start. */
    private val on = IntArray(table.cells)
    /** The kind of every tile, by its number: mixing changes which tile has which kind, never where a tile lies. */
    private val kind = IntArray(table.cells)
    private val moves = ArrayList<Pair<Int, Int>>()
    /** How often the tiles were mixed because nothing could be joined. */
    var mixes = 0; private set

    init {
        reset()
        val sound = log.split(",").filter { it.isNotEmpty() }.all { text ->
            val n = text.split("-").map { it.toIntOrNull() }
            n.size == 2 && n[0] != null && n[1] != null && join(n[0]!!, n[1]!!) != null
        }
        if (!sound) reset()
    }

    /** The number of the tile on [cell], or -1. */
    fun tile(cell: Int) = on[cell]
    /** The kind of the tile on [cell], or -1 where none lies, also for a cell that is not on the table. */
    fun at(cell: Int) = if (cell !in on.indices || on[cell] < 0) -1 else kind[on[cell]]
    /** The kind of tile number [tile] as it is now. */
    fun kindOf(tile: Int) = kind[tile]
    val left get() = on.count { it >= 0 }
    val done get() = left == 0
    val count get() = moves.size
    val log get() = moves.joinToString(",") { "${it.first}-${it.second}" }

    private fun open(x: Int, y: Int) = x < 0 || y < 0 || x >= wide || y >= tall || on[y * wide + x] < 0
    /** Whether every cell strictly between two points on one row or one column is empty. */
    private fun clear(ax: Int, ay: Int, bx: Int, by: Int): Boolean {
        if (ax == bx) { for (y in minOf(ay, by) + 1 until maxOf(ay, by)) if (!open(ax, y)) return false; return true }
        if (ay == by) { for (x in minOf(ax, bx) + 1 until maxOf(ax, bx)) if (!open(x, ay)) return false; return true }
        return false
    }

    /**
     * The shortest line with no more than two corners from the tile on [a] to the tile on [b] over empty cells, as its points; null when there is none.
     * Kinds are not looked at here.
     */
    fun line(a: Int, b: Int): List<Pair<Int, Int>>? {
        if (a == b || a !in on.indices || b !in on.indices || on[a] < 0 || on[b] < 0) return null
        val ax = a % wide; val ay = a / wide; val bx = b % wide; val by = b / wide
        if (clear(ax, ay, bx, by)) return listOf(ax to ay, bx to by)
        var best: List<Pair<Int, Int>>? = null; var least = Int.MAX_VALUE
        fun offer(points: List<Pair<Int, Int>>) {
            val long = points.zipWithNext().sumOf { (p, q) -> kotlin.math.abs(p.first - q.first) + kotlin.math.abs(p.second - q.second) }
            if (long < least) { least = long; best = points }
        }
        // One corner: where a's row meets b's column, or a's column b's row.
        for ((cx, cy) in listOf(bx to ay, ax to by)) if (open(cx, cy) && clear(ax, ay, cx, cy) && clear(cx, cy, bx, by)) offer(listOf(ax to ay, cx to cy, bx to by))
        if (best != null) return best
        // Two corners: straight from a to some empty cell on its row or column, also one outside the table, then on with one corner.
        for (x in -1..wide) if (x != ax && open(x, ay) && clear(ax, ay, x, ay) && open(x, by) && clear(x, ay, x, by) && clear(x, by, bx, by)) offer(listOf(ax to ay, x to ay, x to by, bx to by))
        for (y in -1..tall) if (y != ay && open(ax, y) && clear(ax, ay, ax, y) && open(bx, y) && clear(ax, y, bx, y) && clear(bx, y, bx, by)) offer(listOf(ax to ay, ax to y, bx to y, bx to by))
        return best
    }

    /** Whether the tiles on [a] and [b] are a pair that can be joined now. */
    fun can(a: Int, b: Int) = at(a) >= 0 && at(a) == at(b) && line(a, b) != null

    /** Joins the tiles on [a] and [b] when they are of a kind and a line can be drawn: they go, the rest slide, and if nothing can be joined then, the tiles are mixed. */
    fun join(a: Int, b: Int): Joined? {
        if (!can(a, b)) return null
        val line = line(a, b)!!; val before = on.copyOf()
        on[a] = -1; on[b] = -1; moves += a to b
        slide()
        val after = on.copyOf()
        val mixed = if (!done && hint() == null) { mix(); on.copyOf() } else null
        return Joined(a, b, line, before, after, mixed)
    }

    /** The tiles close up the way the table slides: each column or row keeps its order and loses its gaps. */
    private fun slide() {
        val lines = when (table.slide) {
            Table.DOWN -> (0 until wide).map { x -> (tall - 1 downTo 0).map { it * wide + x } }
            Table.UP -> (0 until wide).map { x -> (0 until tall).map { it * wide + x } }
            Table.LEFT -> (0 until tall).map { y -> (0 until wide).map { y * wide + it } }
            Table.RIGHT -> (0 until tall).map { y -> (wide - 1 downTo 0).map { y * wide + it } }
            else -> return
        }
        for (line in lines) { val tiles = line.map { on[it] }.filter { it >= 0 }; for ((i, cell) in line.withIndex()) on[cell] = tiles.getOrElse(i) { -1 } }
    }

    /**
     * The tiles that are left change kinds among themselves, where they lie, until some pair can be joined. If chance does not find such a way,
     * two tiles between which a line can be drawn are made a pair: there always are two, since the topmost tiles of two columns can be joined around the outside.
     */
    private fun mix() {
        mixes++
        val random = Random(table.number * 7919L + 31L * moves.size + mixes); val tiles = on.filter { it >= 0 }
        repeat(300) {
            val kinds = tiles.map { kind[it] }.shuffled(random); for ((i, t) in tiles.withIndex()) kind[t] = kinds[i]
            if (hint() != null) return
        }
        val cells = on.indices.filter { on[it] >= 0 }
        for (a in cells) for (b in cells) if (a < b && line(a, b) != null) {
            // A tile of a's kind other than a itself gives its kind to b and takes b's.
            val other = tiles.first { it != on[a] && kind[it] == kind[on[a]] }; val was = kind[on[b]]; kind[on[b]] = kind[other]; kind[other] = was
            return
        }
    }

    /** A pair that can be joined now, the two cells in order; null when there is none. */
    fun hint(): Pair<Int, Int>? {
        val cells = on.indices.filter { on[it] >= 0 }
        for (i in cells.indices) for (j in i + 1 until cells.size) if (kind[on[cells[i]]] == kind[on[cells[j]]] && line(cells[i], cells[j]) != null) return cells[i] to cells[j]
        return null
    }

    /** Takes the last pair back, by playing the table again from its start without it; false when nothing was joined. */
    fun undo(): Boolean {
        if (moves.isEmpty()) return false
        val kept = moves.dropLast(1); reset(); for ((a, b) in kept) join(a, b)
        return true
    }

    fun reset() {
        for (i in on.indices) { on[i] = i; kind[i] = table.start[i] }
        moves.clear(); mixes = 0
        // A table on which nothing can be joined from the start is mixed before the first touch.
        if (hint() == null) mix()
    }
}
