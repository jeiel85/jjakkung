package com.jeiel85.jjakkung.core

import kotlin.random.Random

/**
 * Table [number]: tiles laid out in rows, each kind on four of them (the last kind on two when the cells do not divide by four).
 * Two tiles of a kind are a pair when a line can be drawn from one to the other over empty cells with no more than two corners;
 * the line may run around the outside of the table. The same number always gives the same table.
 */
class Table(val number: Int) {
    val wide = when { number <= 5 -> 4; number <= 9 -> 5; number <= 24 -> 6; else -> 7 }
    val tall = when { number <= 2 -> 4; number <= 5 -> 5; number <= 15 -> 6; else -> 8 }
    val cells get() = wide * tall
    val kinds = (cells + 3) / 4
    /** Where the tiles slide after a pair has gone: nowhere on the first tables, then a different way from table to table. */
    val slide = if (number < 7) STAY else listOf(DOWN, STAY, LEFT, DOWN, UP, STAY, RIGHT)[(number - 7) % 7]
    /** The kind of the tile on every cell at the start, row by row. */
    val start: IntArray

    init {
        val tiles = IntArray(cells) { it / 4 }; val random = Random(number * 7919L + 5)
        tiles.shuffle(random)
        start = tiles
    }

    companion object { const val STAY = 0; const val DOWN = 1; const val LEFT = 2; const val UP = 3; const val RIGHT = 4; const val KINDS = 14 }
}
