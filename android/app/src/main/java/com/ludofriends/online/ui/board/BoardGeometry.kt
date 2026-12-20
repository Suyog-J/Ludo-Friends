package com.ludofriends.online.ui.board

import com.ludofriends.online.model.PlayerColor

data class GridPoint(val col: Float, val row: Float)

/**
 * Exact 15x15 symmetrical Ludo board coordinate map matching server/app/ludo_engine.py.
 *
 * Player bases:
 *   RED    -> bottom-left  (cols 0..5, rows 9..14), start index 0  = (6, 13)
 *   GREEN  -> top-left     (cols 0..5, rows 0..5),  start index 13 = (1, 6)
 *   YELLOW -> top-right    (cols 9..14, rows 0..5), start index 26 = (8, 1)
 *   BLUE   -> bottom-right (cols 9..14, rows 9..14),start index 39 = (13, 8)
 */
object BoardGeometry {
    const val GRID_SIZE = 15
    const val FINISH_STEP = 56
    const val HOME_LANE_START_STEP = 51

    val COMMON_TRACK: List<Pair<Int, Int>> = listOf(
        // 0..4 (UP from Red start)
        6 to 13, 6 to 12, 6 to 11, 6 to 10, 6 to 9,
        // 5..10 (LEFT along bottom side of left arm)
        5 to 8, 4 to 8, 3 to 8, 2 to 8, 1 to 8, 0 to 8,
        // 11..12 (UP left edge)
        0 to 7, 0 to 6,
        // 13..17 (RIGHT from Green start)
        1 to 6, 2 to 6, 3 to 6, 4 to 6, 5 to 6,
        // 18..23 (UP along left side of top arm)
        6 to 5, 6 to 4, 6 to 3, 6 to 2, 6 to 1, 6 to 0,
        // 24..25 (RIGHT top edge)
        7 to 0, 8 to 0,
        // 26..30 (DOWN from Yellow start)
        8 to 1, 8 to 2, 8 to 3, 8 to 4, 8 to 5,
        // 31..36 (RIGHT along top side of right arm)
        9 to 6, 10 to 6, 11 to 6, 12 to 6, 13 to 6, 14 to 6,
        // 37..38 (DOWN right edge)
        14 to 7, 14 to 8,
        // 39..43 (LEFT from Blue start)
        13 to 8, 12 to 8, 11 to 8, 10 to 8, 9 to 8,
        // 44..49 (DOWN along right side of bottom arm)
        8 to 9, 8 to 10, 8 to 11, 8 to 12, 8 to 13, 8 to 14,
        // 50..51 (LEFT bottom edge back to 0)
        7 to 14, 6 to 14
    )

    val START_INDEX: Map<PlayerColor, Int> = mapOf(
        PlayerColor.RED to 0,
        PlayerColor.GREEN to 13,
        PlayerColor.YELLOW to 26,
        PlayerColor.BLUE to 39
    )

    val SAFE_TRACK_INDICES: Set<Int> = setOf(0, 8, 13, 21, 26, 34, 39, 47)

    val STAR_TRACK_INDICES: Set<Int> = setOf(8, 21, 34, 47)

    val HOME_LANES: Map<PlayerColor, List<Pair<Int, Int>>> = mapOf(
        PlayerColor.RED to listOf(7 to 13, 7 to 12, 7 to 11, 7 to 10, 7 to 9),
        PlayerColor.GREEN to listOf(1 to 7, 2 to 7, 3 to 7, 4 to 7, 5 to 7),
        PlayerColor.YELLOW to listOf(7 to 1, 7 to 2, 7 to 3, 7 to 4, 7 to 5),
        PlayerColor.BLUE to listOf(13 to 7, 12 to 7, 11 to 7, 10 to 7, 9 to 7)
    )

    val BASE_SLOTS: Map<PlayerColor, List<GridPoint>> = mapOf(
        PlayerColor.RED to listOf(
            GridPoint(1.85f, 10.85f), GridPoint(4.15f, 10.85f),
            GridPoint(1.85f, 13.15f), GridPoint(4.15f, 13.15f)
        ),
        PlayerColor.GREEN to listOf(
            GridPoint(1.85f, 1.85f), GridPoint(4.15f, 1.85f),
            GridPoint(1.85f, 4.15f), GridPoint(4.15f, 4.15f)
        ),
        PlayerColor.YELLOW to listOf(
            GridPoint(10.85f, 1.85f), GridPoint(13.15f, 1.85f),
            GridPoint(10.85f, 4.15f), GridPoint(13.15f, 4.15f)
        ),
        PlayerColor.BLUE to listOf(
            GridPoint(10.85f, 10.85f), GridPoint(13.15f, 10.85f),
            GridPoint(10.85f, 13.15f), GridPoint(13.15f, 13.15f)
        )
    )

    fun finishPoint(color: PlayerColor, tokenId: Int): GridPoint {
        val jitter = (tokenId - 1.5f) * 0.16f
        return when (color) {
            PlayerColor.RED -> GridPoint(7.5f + jitter, 8.28f)
            PlayerColor.GREEN -> GridPoint(6.72f, 7.5f + jitter)
            PlayerColor.YELLOW -> GridPoint(7.5f + jitter, 6.72f)
            PlayerColor.BLUE -> GridPoint(8.28f, 7.5f + jitter)
        }
    }

    /** Returns cell-center coordinate in grid units [0..15] for a token at `step`. */
    fun tokenGridPoint(color: PlayerColor, tokenId: Int, step: Int): GridPoint {
        return when {
            step < 0 -> BASE_SLOTS.getValue(color)[tokenId.coerceIn(0, 3)]
            step < HOME_LANE_START_STEP -> {
                val trackIdx = (START_INDEX.getValue(color) + step) % COMMON_TRACK.size
                val (col, row) = COMMON_TRACK[trackIdx]
                GridPoint(col + 0.5f, row + 0.5f)
            }
            step < FINISH_STEP -> {
                val laneIdx = (step - HOME_LANE_START_STEP).coerceIn(0, 4)
                val (col, row) = HOME_LANES.getValue(color)[laneIdx]
                GridPoint(col + 0.5f, row + 0.5f)
            }
            else -> finishPoint(color, tokenId)
        }
    }
}
