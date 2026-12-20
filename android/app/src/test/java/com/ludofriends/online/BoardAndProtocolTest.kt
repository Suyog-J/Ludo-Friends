package com.ludofriends.online

import com.ludofriends.online.model.GameSnapshot
import com.ludofriends.online.model.PlayerColor
import com.ludofriends.online.ui.board.BoardGeometry
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BoardAndProtocolTest {

    @Test
    fun commonTrackHas52UniqueAdjacentCells() {
        val track = BoardGeometry.COMMON_TRACK
        assertEquals(52, track.size)
        assertEquals(52, track.toSet().size)
        val innerCornerIndices = setOf(4, 17, 30, 43)
        for (i in track.indices) {
            val (x1, y1) = track[i]
            val (x2, y2) = track[(i + 1) % 52]
            val dx = abs(x1 - x2)
            val dy = abs(y1 - y2)
            if (i in innerCornerIndices) {
                // Inner corners wrap diagonally around the central 3x3 home triangle.
                assertEquals("Corner step $i dx must be 1", 1, dx)
                assertEquals("Corner step $i dy must be 1", 1, dy)
            } else {
                assertEquals("Step $i -> ${(i + 1) % 52} must be orthogonally adjacent", 1, dx + dy)
            }
        }
    }

    @Test
    fun homeLaneEntriesMatchLastCommonTrackSquare() {
        PlayerColor.entries.forEach { color ->
            val lastTrackIdx = (BoardGeometry.START_INDEX.getValue(color) + 50) % 52
            val (tx, ty) = BoardGeometry.COMMON_TRACK[lastTrackIdx]
            val (hx, hy) = BoardGeometry.HOME_LANES.getValue(color).first()
            assertEquals("Entry into home lane for $color must be adjacent", 1, abs(tx - hx) + abs(ty - hy))
        }
    }

    @Test
    fun gameSnapshotDeserializesBackendPayload() {
        val sample = """
            {
              "phase": "WAITING_FOR_MOVE",
              "current_turn_player_id": "p_1",
              "current_turn_color": "RED",
              "last_dice": 6,
              "consecutive_sixes": 1,
              "legal_token_ids": [0, 1, 2, 3],
              "rankings": [],
              "winner_id": null,
              "move_sequence": 3,
              "turn_number": 1,
              "players": [
                {
                  "player_id": "p_1",
                  "color": "RED",
                  "tokens": [{"token_id": 0, "step": -1, "track_index": null}]
                }
              ]
            }
        """.trimIndent()
        val parsed = Json { ignoreUnknownKeys = true }.decodeFromString<GameSnapshot>(sample)
        assertEquals("WAITING_FOR_MOVE", parsed.phase)
        assertEquals(6, parsed.lastDice)
        assertTrue(parsed.legalTokenIds.contains(0))
    }
}
