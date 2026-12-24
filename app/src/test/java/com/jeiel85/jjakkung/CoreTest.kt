package com.jeiel85.jjakkung

import com.jeiel85.jjakkung.core.Pairing
import com.jeiel85.jjakkung.core.Table
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class CoreTest {
    private val tables = (1..40).map { Table(it) }
    private fun Pairing.lying() = IntArray(table.cells) { tile(it) }
    private fun Pairing.kinds() = IntArray(table.cells) { at(it) }

    /**
     * Whether a line with no more than two corners joins [a] and [b] over empty cells, found here another way than the game does:
     * by walking out from a in straight runs, at most three of them, over the table and the ring of cells around it.
     */
    private fun joined(p: Pairing, a: Int, b: Int): Boolean {
        val w = p.table.wide; val h = p.table.tall
        fun open(x: Int, y: Int) = x < 0 || y < 0 || x >= w || y >= h || p.tile(y * w + x) < 0
        var reach = setOf(a % w to a / w)
        repeat(3) {
            val next = HashSet<Pair<Int, Int>>()
            for ((x, y) in reach) for ((dx, dy) in listOf(0 to 1, 0 to -1, 1 to 0, -1 to 0)) {
                var cx = x + dx; var cy = y + dy
                while (cx in -1..w && cy in -1..h) {
                    if (cx == b % w && cy == b / w) return true
                    if (!open(cx, cy)) break
                    next += cx to cy; cx += dx; cy += dy
                }
            }
            reach = next
        }
        return false
    }

    @Test fun `every table is the same each time, has each kind an even number of times, and grows`() {
        for (table in tables) {
            assertArrayEquals(table.start, Table(table.number).start); assertEquals(table.cells, table.start.size); assertEquals(0, table.cells % 2)
            val counts = table.start.groupBy { it }.mapValues { it.value.size }
            assertEquals((0 until table.kinds).toSet(), counts.keys); assertTrue(table.kinds <= Table.KINDS)
            assertTrue("table ${table.number}: $counts", counts.values.all { it == 4 || it == 2 } && counts.values.count { it == 2 } <= 1)
            assertTrue(table.slide in Table.STAY..Table.RIGHT); if (table.number < 7) assertEquals(Table.STAY, table.slide)
            // Something can be joined from the first touch on, and the tiles lie where the table laid them or were mixed before it.
            val p = Pairing(table); assertNotNull(p.hint()); assertEquals(table.cells, p.left); assertEquals(0, p.count)
        }
        assertEquals(listOf(4 to 4, 4 to 5, 5 to 6, 6 to 6, 6 to 8, 7 to 8), tables.map { it.wide to it.tall }.distinct())
        assertEquals(setOf(Table.STAY, Table.DOWN, Table.LEFT, Table.UP, Table.RIGHT), tables.map { it.slide }.toSet())
        assertEquals(tables.size, tables.map { it.start.toList() }.toSet().size)
    }

    @Test fun `a line is found exactly when one with two corners at most exists, and it runs over empty cells only`() {
        var yes = 0; var no = 0
        for (table in tables.filter { it.number % 3 == 1 }) {
            val p = Pairing(table); val random = Random(table.number)
            while (!p.done) {
                val w = table.wide; val cells = (0 until table.cells).filter { p.tile(it) >= 0 }
                for (a in cells) for (b in cells) {
                    val line = p.line(a, b)
                    if (a == b) { assertNull(line); continue }
                    assertEquals("table ${table.number} after ${p.count}: $a to $b", joined(p, a, b), line != null)
                    if (line == null) { no++; continue }
                    yes++
                    assertEquals(a % w to a / w, line.first()); assertEquals(b % w to b / w, line.last()); assertTrue(line.size in 2..4)
                    for ((s, e) in line.zipWithNext()) {
                        assertTrue("a slanted stretch", s.first == e.first || s.second == e.second); assertNotEquals(s, e)
                        // Every cell of the stretch but the two tiles themselves is empty or outside.
                        val run = if (s.first == e.first) (minOf(s.second, e.second)..maxOf(s.second, e.second)).map { s.first to it } else (minOf(s.first, e.first)..maxOf(s.first, e.first)).map { it to s.second }
                        for ((x, y) in run) { val cell = y * w + x; val inside = x in 0 until w && y in 0 until table.tall; assertTrue(!inside || cell == a || cell == b || p.tile(cell) < 0); assertTrue(x in -1..w && y in -1..table.tall) }
                    }
                    assertEquals(line.first(), p.line(b, a)!!.last()); assertEquals(line.last(), p.line(b, a)!!.first())
                }
                // Where no tile lies, and outside the table, there is nothing to join.
                assertNull(p.line(-1, cells[0])); assertNull(p.line(cells[0], table.cells))
                val (a, b) = p.hint()!!; assertNotNull(p.join(a, b)); if (table.slide == Table.STAY) assertNull(p.line(a, b))
                // A few pairs at random as well, so that the table empties in more than one order.
                repeat(2) { val now = (0 until table.cells).filter { p.tile(it) >= 0 }; if (now.size >= 2) { val x = now.random(random); val y = now.random(random); if (p.can(x, y)) p.join(x, y) } }
            }
        }
        assertTrue("$yes lines found and $no not", yes > 2000 && no > 2000)
    }

    @Test fun `only two tiles of a kind with a line between them are joined, and nothing else changes`() {
        var refused = 0
        for (table in tables.filter { it.slide == Table.STAY }.take(6)) {
            val p = Pairing(table); val random = Random(7L + table.number)
            repeat(400) {
                if (p.done) return@repeat
                val a = random.nextInt(-1, table.cells + 1); val b = random.nextInt(-1, table.cells + 1); val tiles = p.lying(); val kinds = p.kinds(); val left = p.left; val mixes = p.mixes
                val fine = a in 0 until table.cells && b in 0 until table.cells && a != b && tiles[a] >= 0 && tiles[b] >= 0 && kinds[a] == kinds[b] && joined(p, a, b)
                assertEquals(fine, p.can(a, b)); val made = p.join(a, b)
                if (!fine) { refused++; assertNull(made); assertArrayEquals(tiles, p.lying()); assertArrayEquals(kinds, p.kinds()); return@repeat }
                assertEquals(left - 2, p.left); assertEquals(a, made!!.a); assertEquals(b, made.b); assertArrayEquals(tiles, made.before)
                // On a table that does not slide the other tiles stay on their cells.
                tiles[a] = -1; tiles[b] = -1; assertArrayEquals(tiles, made.after); assertArrayEquals(tiles, p.lying())
                if (made.mixed == null) { assertEquals(mixes, p.mixes); kinds[a] = -1; kinds[b] = -1; assertArrayEquals(kinds, p.kinds()) }
            }
        }
        assertTrue(refused > 800)
    }

    @Test fun `after a pair has gone the tiles slide the way of the table, keeping their order`() {
        for (way in listOf(Table.DOWN, Table.LEFT, Table.UP, Table.RIGHT)) {
            val table = tables.first { it.slide == way }; val p = Pairing(table); val w = table.wide; val h = table.tall
            while (!p.done) {
                val (a, b) = p.hint()!!; val made = p.join(a, b)!!
                val lines = if (way == Table.DOWN || way == Table.UP) (0 until w).map { x -> (0 until h).map { it * w + x } } else (0 until h).map { y -> (0 until w).map { y * w + it } }
                for (line in lines) {
                    val was = line.map { made.before[it] }.filter { it >= 0 && it != made.before[a] && it != made.before[b] }; val now = line.map { made.after[it] }
                    assertEquals("the tiles of a line and their order", was, now.filter { it >= 0 })
                    // The gaps are all at the end the tiles slid away from.
                    val packed = if (way == Table.DOWN || way == Table.RIGHT) now.dropWhile { it < 0 } else now.dropLastWhile { it < 0 }
                    assertTrue("table ${table.number}: a gap among the tiles of $line: $now", packed.all { it >= 0 })
                }
                assertArrayEquals(made.mixed ?: made.after, p.lying())
            }
        }
    }

    @Test fun `help joins pairs until the table is empty, and mixing never leaves it stuck`() {
        var mixes = 0
        for (table in tables) {
            val p = Pairing(table); var turns = 0
            while (!p.done) {
                val (a, b) = p.hint() ?: throw AssertionError("table ${table.number}: ${p.left} tiles left and no pair")
                assertTrue(p.can(a, b)); val kinds = p.kinds().filter { it >= 0 }.sorted().toMutableList(); val gone = p.at(a); val made = p.join(a, b)!!; turns++
                // Mixing moves no tile: the same tiles lie on the same cells. And mixed or not, as many of each kind are left as before but for the pair.
                if (made.mixed != null) assertArrayEquals(made.after, made.mixed)
                kinds.remove(gone); kinds.remove(gone); assertEquals(kinds, p.kinds().filter { it >= 0 }.sorted())
                val counts = p.kinds().filter { it >= 0 }.groupBy { it }.mapValues { it.value.size }
                assertTrue("table ${table.number}: an odd tile was left: $counts", counts.values.all { it % 2 == 0 })
            }
            assertEquals(table.cells / 2, turns); assertNull(p.hint()); assertEquals(0, p.left); mixes += p.mixes
            assertNull(p.join(0, 1))
        }
        println("mixes over ${tables.size} tables: $mixes")
    }

    @Test fun `taking back returns the last pair, also across a mixing`() {
        for (table in listOf(tables[3], tables[10], tables[20], tables[33])) {
            val p = Pairing(table); val seen = ArrayList<Triple<List<Int>, List<Int>, String>>()
            assertFalse(p.undo())
            while (!p.done) { seen += Triple(p.lying().toList(), p.kinds().toList(), p.log); val (a, b) = p.hint()!!; p.join(a, b) }
            for (was in seen.reversed()) { assertTrue(p.undo()); assertEquals(was, Triple(p.lying().toList(), p.kinds().toList(), p.log)) }
            assertFalse(p.undo()); assertEquals(0, p.count)
        }
    }

    @Test fun `a table comes back from its log, and a log that could not have been played is not used`() {
        val table = tables[12]; val p = Pairing(table)
        repeat(7) { val (a, b) = p.hint()!!; p.join(a, b) }
        val back = Pairing(table, p.log)
        assertEquals(p.log, back.log); assertArrayEquals(p.lying(), back.lying()); assertArrayEquals(p.kinds(), back.kinds()); assertEquals(7, back.count); assertEquals(p.mixes, back.mixes)
        val fresh = Pairing(table); val (a, b) = fresh.hint()!!
        val other = (0 until table.cells).first { fresh.at(it) != fresh.at(a) }; val apart = (0 until table.cells).flatMap { x -> (0 until table.cells).map { x to it } }.first { (x, y) -> x != y && fresh.at(x) == fresh.at(y) && !fresh.can(x, y) }
        for (bad in listOf("x", "$a", "$a-", "$a-$a", "$a-$other", "${apart.first}-${apart.second}", "-1-$b", "$a-${table.cells}", "$a-$b,$a-$b", "$a-$b-$other", "${p.log},q")) {
            val made = Pairing(table, bad); assertEquals("log $bad", "", made.log); assertArrayEquals(fresh.lying(), made.lying()); assertArrayEquals(fresh.kinds(), made.kinds())
        }
        val whole = Pairing(table); while (!whole.done) whole.hint()!!.let { (x, y) -> whole.join(x, y) }
        assertTrue(Pairing(table, whole.log).done)
    }
}
