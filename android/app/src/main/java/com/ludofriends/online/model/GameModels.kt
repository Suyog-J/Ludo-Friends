package com.ludofriends.online.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class PlayerColor(val hex: Long, val label: String) {
    RED(0xFFEF4444, "Red"),
    GREEN(0xFF22C55E, "Green"),
    YELLOW(0xFFFACC15, "Yellow"),
    BLUE(0xFF3B82F6, "Blue");

    companion object {
        fun fromString(value: String): PlayerColor =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: RED
    }
}

val AVATAR_EMOJIS = listOf(
    "🦁", "🐯", "🐼", "🦊", "🐨", "🐸",
    "🦄", "🐉", "🦅", "🦉", "👑", "🚀"
)

val DEFAULT_PRESET_MESSAGES = listOf(
    "Good game!",
    "Nice move!",
    "Your turn!",
    "Haha!",
    "Oops!",
    "Well played!",
    "Lucky six!",
    "So close!"
)

val DEFAULT_ALLOWED_EMOJIS = listOf(
    "🎉", "😂", "🔥", "👏", "😮", "😢", "😎", "🎲", "👑", "💥"
)

@Serializable
data class GuestAuthRequest(
    val nickname: String,
    @SerialName("avatar_id") val avatarId: Int = 0,
    @SerialName("existing_token") val existingToken: String? = null
)

@Serializable
data class GuestAuthResponse(
    @SerialName("player_id") val playerId: String,
    val nickname: String,
    @SerialName("avatar_id") val avatarId: Int,
    @SerialName("session_token") val sessionToken: String,
    @SerialName("total_matches") val totalMatches: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    @SerialName("tokens_captured") val tokensCaptured: Int = 0
)

@Serializable
data class CreateRoomRequest(
    @SerialName("preferred_color") val preferredColor: String? = "RED",
    @SerialName("max_players") val maxPlayers: Int = 4,
    @SerialName("forfeit_on_three_sixes") val forfeitOnThreeSixes: Boolean = true
)

@Serializable
data class JoinRoomRequest(
    @SerialName("preferred_color") val preferredColor: String? = null
)

@Serializable
data class RoomPlayer(
    @SerialName("player_id") val playerId: String,
    val nickname: String,
    @SerialName("avatar_id") val avatarId: Int = 0,
    val color: String,
    @SerialName("is_host") val isHost: Boolean = false,
    @SerialName("is_ready") val isReady: Boolean = false,
    @SerialName("is_connected") val isConnected: Boolean = true,
    @SerialName("rematch_requested") val rematchRequested: Boolean = false
)

@Serializable
data class ChatEntry(
    @SerialName("message_id") val messageId: String,
    @SerialName("player_id") val playerId: String,
    val nickname: String,
    val color: String,
    val text: String,
    @SerialName("is_preset") val isPreset: Boolean = false,
    @SerialName("timestamp_ms") val timestampMs: Long = 0L
)

@Serializable
data class RoomSnapshot(
    @SerialName("room_code") val roomCode: String,
    val status: String,
    @SerialName("host_player_id") val hostPlayerId: String,
    @SerialName("max_players") val maxPlayers: Int = 4,
    @SerialName("forfeit_on_three_sixes") val forfeitOnThreeSixes: Boolean = true,
    @SerialName("invite_url") val inviteUrl: String = "",
    @SerialName("qr_url") val qrUrl: String = "",
    @SerialName("available_colors") val availableColors: List<String> = emptyList(),
    val players: List<RoomPlayer> = emptyList(),
    @SerialName("chat_history") val chatHistory: List<ChatEntry> = emptyList(),
    @SerialName("server_time_ms") val serverTimeMs: Long = 0L
)

@Serializable
data class TokenSnapshot(
    @SerialName("token_id") val tokenId: Int,
    val step: Int,
    @SerialName("track_index") val trackIndex: Int? = null
)

@Serializable
data class PlayerGameSnapshot(
    @SerialName("player_id") val playerId: String,
    val color: String,
    @SerialName("captures_made") val capturesMade: Int = 0,
    @SerialName("times_captured") val timesCaptured: Int = 0,
    @SerialName("sixes_rolled") val sixesRolled: Int = 0,
    @SerialName("turns_taken") val turnsTaken: Int = 0,
    @SerialName("finished_count") val finishedCount: Int = 0,
    @SerialName("base_count") val baseCount: Int = 4,
    @SerialName("finish_rank") val finishRank: Int? = null,
    val tokens: List<TokenSnapshot> = emptyList()
)

@Serializable
data class GameEventSnapshot(
    @SerialName("event_type") val eventType: String,
    @SerialName("player_id") val playerId: String,
    val color: String,
    @SerialName("token_id") val tokenId: Int? = null,
    @SerialName("from_step") val fromStep: Int? = null,
    @SerialName("to_step") val toStep: Int? = null,
    @SerialName("dice_value") val diceValue: Int? = null,
    @SerialName("captured_player_id") val capturedPlayerId: String? = null,
    @SerialName("captured_color") val capturedColor: String? = null,
    @SerialName("captured_token_id") val capturedTokenId: Int? = null,
    @SerialName("track_index") val trackIndex: Int? = null
)

@Serializable
data class GameSnapshot(
    val phase: String,
    @SerialName("current_turn_player_id") val currentTurnPlayerId: String? = null,
    @SerialName("current_turn_color") val currentTurnColor: String? = null,
    @SerialName("last_dice") val lastDice: Int? = null,
    @SerialName("consecutive_sixes") val consecutiveSixes: Int = 0,
    @SerialName("legal_token_ids") val legalTokenIds: List<Int> = emptyList(),
    val rankings: List<String> = emptyList(),
    @SerialName("winner_id") val winnerId: String? = null,
    @SerialName("move_sequence") val moveSequence: Int = 0,
    @SerialName("turn_number") val turnNumber: Int = 1,
    @SerialName("forfeit_on_three_sixes") val forfeitOnThreeSixes: Boolean = true,
    val players: List<PlayerGameSnapshot> = emptyList(),
    @SerialName("last_events") val lastEvents: List<GameEventSnapshot> = emptyList(),
    @SerialName("room_code") val roomCode: String = "",
    @SerialName("server_time_ms") val serverTimeMs: Long = 0L
)

@Serializable
data class MatchFinishResult(
    val rank: Int,
    @SerialName("player_id") val playerId: String,
    val nickname: String,
    @SerialName("avatar_id") val avatarId: Int = 0,
    val color: String,
    @SerialName("captures_made") val capturesMade: Int = 0,
    @SerialName("sixes_rolled") val sixesRolled: Int = 0,
    @SerialName("finished_tokens") val finishedTokens: Int = 0
)

@Serializable
data class GameFinishedPayload(
    @SerialName("room_code") val roomCode: String,
    @SerialName("winner_id") val winnerId: String? = null,
    @SerialName("turns_count") val turnsCount: Int = 0,
    val results: List<MatchFinishResult> = emptyList(),
    @SerialName("timestamp_ms") val timestampMs: Long = 0L
)

@Serializable
data class EmojiReactionEvent(
    @SerialName("player_id") val playerId: String,
    val nickname: String,
    val color: String,
    val emoji: String,
    @SerialName("timestamp_ms") val timestampMs: Long = 0L
)

@Serializable
data class ServerHealthResponse(
    val status: String,
    val service: String = "",
    val env: String = "",
    @SerialName("active_rooms") val activeRooms: Int = 0
)

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING
}
