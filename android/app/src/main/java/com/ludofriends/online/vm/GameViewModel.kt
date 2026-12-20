package com.ludofriends.online.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ludofriends.online.LudoApp
import com.ludofriends.online.audio.Sfx
import com.ludofriends.online.data.MatchHistoryEntity
import com.ludofriends.online.data.UserSettings
import com.ludofriends.online.model.ChatEntry
import com.ludofriends.online.model.ConnectionStatus
import com.ludofriends.online.model.DEFAULT_ALLOWED_EMOJIS
import com.ludofriends.online.model.DEFAULT_PRESET_MESSAGES
import com.ludofriends.online.model.EmojiReactionEvent
import com.ludofriends.online.model.GameFinishedPayload
import com.ludofriends.online.model.GameSnapshot
import com.ludofriends.online.model.RoomSnapshot
import com.ludofriends.online.network.LudoApiClient
import com.ludofriends.online.network.LudoWebSocketClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class LudoUiState(
    val settings: UserSettings = UserSettings(),
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val serverOnline: Boolean? = null,
    val isBusy: Boolean = false,
    val bannerMessage: String? = null,
    val errorMessage: String? = null,
    val roomState: RoomSnapshot? = null,
    val gameState: GameSnapshot? = null,
    val gameFinished: GameFinishedPayload? = null,
    val chatMessages: List<ChatEntry> = emptyList(),
    val activeReaction: EmojiReactionEvent? = null,
    val isDiceRolling: Boolean = false,
    val pendingJoinCode: String = "",
    val presetMessages: List<String> = DEFAULT_PRESET_MESSAGES,
    val allowedEmojis: List<String> = DEFAULT_ALLOWED_EMOJIS,
    val lastMoveSequenceHandled: Int = -1
)

class GameViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LudoApp
    private val api = LudoApiClient()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val _uiState = MutableStateFlow(LudoUiState())
    val uiState: StateFlow<LudoUiState> = _uiState.asStateFlow()

    val recentMatches: StateFlow<List<MatchHistoryEntity>> = app.statsDb.matchHistoryDao()
        .observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalMatches: StateFlow<Int> = app.statsDb.matchHistoryDao()
        .observeTotalMatches()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val totalWins: StateFlow<Int> = app.statsDb.matchHistoryDao()
        .observeTotalWins()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val totalCaptures: StateFlow<Int> = app.statsDb.matchHistoryDao()
        .observeTotalCaptures()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val wsClient = LudoWebSocketClient(
        api = api,
        scope = viewModelScope,
        onMessage = { type, payload -> handleWsMessage(type, payload) },
        onConnected = {
            _uiState.update { it.copy(connectionStatus = ConnectionStatus.CONNECTED, errorMessage = null) }
        },
        onReconnecting = {
            _uiState.update {
                it.copy(
                    connectionStatus = ConnectionStatus.RECONNECTING,
                    bannerMessage = "Reconnecting to game server..."
                )
            }
        },
        onDisconnected = { reason ->
            _uiState.update {
                it.copy(
                    connectionStatus = ConnectionStatus.DISCONNECTED,
                    errorMessage = reason
                )
            }
        }
    )

    init {
        viewModelScope.launch {
            app.prefs.settings.collect { s ->
                _uiState.update { it.copy(settings = s) }
                app.soundManager.applySettings(
                    sfxEnabled = s.sfxEnabled,
                    bgmEnabled = s.bgmEnabled,
                    sfxVolume = s.sfxVolume,
                    bgmVolume = s.bgmVolume,
                    vibrationEnabled = s.vibrationEnabled
                )
            }
        }
    }

    fun checkServerHealth() {
        viewModelScope.launch {
            val url = _uiState.value.settings.serverUrl
            val ok = api.checkHealth(url).isSuccess
            _uiState.update { it.copy(serverOnline = ok) }
        }
    }

    fun setPendingJoinCode(code: String) {
        _uiState.update { it.copy(pendingJoinCode = code.trim().uppercase().take(8)) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    fun clearReaction() {
        _uiState.update { it.copy(activeReaction = null) }
    }

    fun playClick() {
        app.soundManager.play(Sfx.CLICK)
    }

    fun onAppResumed() {
        app.soundManager.startBgm()
        wsClient.forceReconnectIfNeeded()
    }

    fun onAppPaused() {
        app.soundManager.pauseBgm()
    }

    fun saveProfile(nickname: String, avatarId: Int, preferredColor: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            app.prefs.saveProfile(nickname, avatarId, preferredColor)
            app.soundManager.play(Sfx.CLICK)
            onDone()
        }
    }

    fun saveServerUrl(url: String) {
        viewModelScope.launch {
            val clean = url.trim().trimEnd('/')
            _uiState.update {
                it.copy(
                    serverOnline = null,
                    bannerMessage = "Checking server connection..."
                )
            }
            app.prefs.saveServerUrl(clean)
            val result = api.checkHealth(clean)
            val ok = result.isSuccess
            app.soundManager.play(if (ok) Sfx.NOTIFY else Sfx.ERROR)
            _uiState.update {
                it.copy(
                    serverOnline = ok,
                    bannerMessage = if (ok) {
                        "Server URL applied — Server is Online!"
                    } else {
                        "URL saved, but server is Offline. Check the URL & ngrok."
                    }
                )
            }
        }
    }

    fun saveAudioSettings(
        sfxEnabled: Boolean,
        bgmEnabled: Boolean,
        sfxVolume: Float,
        bgmVolume: Float,
        vibrationEnabled: Boolean,
        chatMuted: Boolean
    ) {
        viewModelScope.launch {
            app.prefs.saveAudio(sfxEnabled, bgmEnabled, sfxVolume, bgmVolume, vibrationEnabled, chatMuted)
        }
    }

    private suspend fun ensureAuthenticated(): Result<Pair<String, String>> {
        val s = _uiState.value.settings
        val name = s.nickname.ifBlank { "Player" }
        val res = api.authenticateGuest(s.serverUrl, name, s.avatarId, s.sessionToken)
        return res.map { auth ->
            app.prefs.saveAuth(auth.playerId, auth.sessionToken)
            auth.playerId to auth.sessionToken
        }
    }

    fun createPrivateRoom(
        preferredColor: String,
        maxPlayers: Int,
        forfeitOnThreeSixes: Boolean,
        onSuccess: () -> Unit
    ) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val authRes = ensureAuthenticated()
            if (authRes.isFailure) {
                app.soundManager.play(Sfx.ERROR)
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = authRes.exceptionOrNull()?.message ?: "Could not connect to server")
                }
                return@launch
            }
            val (_, token) = authRes.getOrThrow()
            val url = _uiState.value.settings.serverUrl
            val roomRes = api.createRoom(url, token, preferredColor, maxPlayers, forfeitOnThreeSixes)
            if (roomRes.isFailure) {
                app.soundManager.play(Sfx.ERROR)
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = roomRes.exceptionOrNull()?.message ?: "Failed to create room")
                }
                return@launch
            }
            val room = roomRes.getOrThrow()
            app.prefs.saveLastRoomCode(room.roomCode)
            app.soundManager.play(Sfx.PLAYER_JOIN)
            _uiState.update {
                it.copy(
                    isBusy = false,
                    roomState = room,
                    gameState = null,
                    gameFinished = null,
                    chatMessages = room.chatHistory,
                    connectionStatus = ConnectionStatus.CONNECTING
                )
            }
            wsClient.connect(url, room.roomCode, token)
            onSuccess()
        }
    }

    fun joinPrivateRoom(roomCode: String, preferredColor: String?, onSuccess: () -> Unit) {
        val clean = roomCode.trim().uppercase()
        if (clean.length < 4) {
            _uiState.update { it.copy(errorMessage = "Please enter a valid room code.") }
            return
        }
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val authRes = ensureAuthenticated()
            if (authRes.isFailure) {
                app.soundManager.play(Sfx.ERROR)
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = authRes.exceptionOrNull()?.message ?: "Could not connect to server")
                }
                return@launch
            }
            val (_, token) = authRes.getOrThrow()
            val url = _uiState.value.settings.serverUrl
            val roomRes = api.joinRoom(url, token, clean, preferredColor)
            if (roomRes.isFailure) {
                app.soundManager.play(Sfx.ERROR)
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = roomRes.exceptionOrNull()?.message ?: "Failed to join room")
                }
                return@launch
            }
            val room = roomRes.getOrThrow()
            app.prefs.saveLastRoomCode(room.roomCode)
            app.soundManager.play(Sfx.PLAYER_JOIN)
            _uiState.update {
                it.copy(
                    isBusy = false,
                    roomState = room,
                    gameState = null,
                    gameFinished = null,
                    pendingJoinCode = "",
                    chatMessages = room.chatHistory,
                    connectionStatus = ConnectionStatus.CONNECTING
                )
            }
            wsClient.connect(url, room.roomCode, token)
            onSuccess()
        }
    }

    fun selectColor(color: String) {
        app.soundManager.play(Sfx.CLICK)
        wsClient.send("SELECT_COLOR", buildJsonObject { put("color", color) })
    }

    fun toggleReady(ready: Boolean) {
        app.soundManager.play(Sfx.CLICK)
        wsClient.send("PLAYER_READY", buildJsonObject { put("is_ready", ready) })
    }

    fun startGame() {
        app.soundManager.play(Sfx.CLICK)
        wsClient.send("START_GAME", includeRequestId = true)
    }

    fun rollDice() {
        val gs = _uiState.value.gameState ?: return
        if (gs.phase != "WAITING_FOR_ROLL" || gs.currentTurnPlayerId != _uiState.value.settings.playerId) return
        _uiState.update { it.copy(isDiceRolling = true) }
        app.soundManager.play(Sfx.DICE_ROLL)
        app.soundManager.vibrate(30)
        wsClient.send("ROLL_DICE", includeRequestId = true)
        viewModelScope.launch {
            delay(220)
            _uiState.update { it.copy(isDiceRolling = false) }
        }
    }

    fun moveToken(tokenId: Int) {
        val gs = _uiState.value.gameState ?: return
        if (gs.phase != "WAITING_FOR_MOVE" || gs.currentTurnPlayerId != _uiState.value.settings.playerId) return
        if (!gs.legalTokenIds.contains(tokenId)) return
        wsClient.send("MOVE_TOKEN", buildJsonObject { put("token_id", tokenId) }, includeRequestId = true)
    }

    fun sendChat(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        app.soundManager.play(Sfx.CLICK)
        wsClient.send("CHAT_MESSAGE", buildJsonObject { put("text", clean) })
    }

    fun sendEmoji(emoji: String) {
        app.soundManager.play(Sfx.NOTIFY)
        wsClient.send("EMOJI_REACTION", buildJsonObject { put("emoji", emoji) })
    }

    fun requestRematch() {
        app.soundManager.play(Sfx.CLICK)
        wsClient.send("REMATCH_REQUEST", includeRequestId = true)
    }

    fun restartMatch() {
        app.soundManager.play(Sfx.CLICK)
        wsClient.send("RESTART_GAME", includeRequestId = true)
    }

    fun leaveRoom() {
        wsClient.send("LEAVE_ROOM")
        wsClient.disconnect()
        _uiState.update {
            it.copy(
                roomState = null,
                gameState = null,
                gameFinished = null,
                chatMessages = emptyList(),
                connectionStatus = ConnectionStatus.DISCONNECTED,
                lastMoveSequenceHandled = -1
            )
        }
    }

    private fun handleWsMessage(type: String, payload: JsonObject) {
        viewModelScope.launch {
            runCatching {
                when (type) {
                    "WELCOME" -> {
                        val reconnected = payload["reconnected"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() == true
                        _uiState.update {
                            it.copy(
                                connectionStatus = ConnectionStatus.CONNECTED,
                                bannerMessage = if (reconnected) "Reconnected to match!" else null
                            )
                        }
                    }

                    "ROOM_STATE" -> {
                        val room = json.decodeFromJsonElement<RoomSnapshot>(payload)
                        val prevCount = _uiState.value.roomState?.players?.size ?: room.players.size
                        if (room.players.size > prevCount) {
                            app.soundManager.play(Sfx.PLAYER_JOIN)
                        }
                        _uiState.update {
                            it.copy(
                                roomState = room,
                                chatMessages = room.chatHistory.ifEmpty { it.chatMessages }
                            )
                        }
                    }

                    "GAME_STATE" -> {
                        val gs = json.decodeFromJsonElement<GameSnapshot>(payload)
                        val prevSeq = _uiState.value.lastMoveSequenceHandled
                        if (gs.moveSequence != prevSeq) {
                            playSoundsForEvents(gs)
                        }
                        _uiState.update {
                            it.copy(
                                gameState = gs,
                                isDiceRolling = false,
                                gameFinished = if (gs.phase == "WAITING_FOR_ROLL" && gs.winnerId == null) null else it.gameFinished,
                                lastMoveSequenceHandled = gs.moveSequence
                            )
                        }
                    }

                    "PLAYER_DISCONNECTED" -> {
                        val name = payload["nickname"]?.jsonPrimitive?.content ?: "A player"
                        app.soundManager.play(Sfx.PLAYER_LEAVE)
                        _uiState.update { it.copy(bannerMessage = "$name disconnected (waiting to reconnect)") }
                    }

                    "PLAYER_RECONNECTED" -> {
                        val name = payload["nickname"]?.jsonPrimitive?.content ?: "A player"
                        app.soundManager.play(Sfx.PLAYER_JOIN)
                        _uiState.update { it.copy(bannerMessage = "$name reconnected!") }
                    }

                    "CHAT_MESSAGE" -> {
                        val entry = json.decodeFromJsonElement<ChatEntry>(payload)
                        if (!_uiState.value.settings.chatMuted) {
                            if (entry.playerId != _uiState.value.settings.playerId) {
                                app.soundManager.play(Sfx.NOTIFY)
                            }
                            _uiState.update { it.copy(chatMessages = (it.chatMessages + entry).takeLast(50)) }
                        }
                    }

                    "EMOJI_REACTION" -> {
                        val reaction = json.decodeFromJsonElement<EmojiReactionEvent>(payload)
                        if (!_uiState.value.settings.chatMuted) {
                            _uiState.update { it.copy(activeReaction = reaction) }
                        }
                    }

                    "GAME_FINISHED" -> {
                        val finished = json.decodeFromJsonElement<GameFinishedPayload>(payload)
                        val myId = _uiState.value.settings.playerId
                        val won = finished.winnerId == myId
                        app.soundManager.play(if (won) Sfx.VICTORY else Sfx.DEFEAT)
                        app.soundManager.vibrate(if (won) 180L else 60L)
                        persistLocalMatch(finished, myId)
                        _uiState.update { it.copy(gameFinished = finished) }
                    }

                    "ERROR" -> {
                        val msg = payload["message"]?.jsonPrimitive?.content ?: "Action rejected"
                        app.soundManager.play(Sfx.ERROR)
                        _uiState.update { it.copy(errorMessage = msg, isDiceRolling = false) }
                    }
                }
            }
        }
    }

    private fun playSoundsForEvents(gs: GameSnapshot) {
        val types = gs.lastEvents.map { it.eventType }.toSet()
        when {
            "TOKEN_CAPTURED" in types -> {
                app.soundManager.play(Sfx.CAPTURE)
                app.soundManager.vibrate(75)
            }
            "TOKEN_FINISHED" in types -> {
                app.soundManager.play(Sfx.TOKEN_FINISH)
                app.soundManager.vibrate(60)
            }
            "ENTERED_HOME_LANE" in types -> app.soundManager.play(Sfx.HOME_LANE)
            "LANDED_SAFE" in types -> app.soundManager.play(Sfx.SAFE)
            "TOKEN_LEFT_BASE" in types -> app.soundManager.play(Sfx.LEAVE_BASE)
            "TOKEN_MOVED" in types -> app.soundManager.play(Sfx.STEP)
            "THREE_SIXES_FORFEIT" in types -> app.soundManager.play(Sfx.ERROR)
            "DICE_ROLLED" in types -> app.soundManager.play(Sfx.DICE_LAND)
        }
    }

    private fun persistLocalMatch(finished: GameFinishedPayload, myId: String) {
        val mine = finished.results.firstOrNull { it.playerId == myId } ?: return
        viewModelScope.launch {
            app.statsDb.matchHistoryDao().insert(
                MatchHistoryEntity(
                    roomCode = finished.roomCode,
                    rank = mine.rank,
                    color = mine.color,
                    playerCount = finished.results.size,
                    capturesMade = mine.capturesMade,
                    sixesRolled = mine.sixesRolled,
                    finishedTokens = mine.finishedTokens,
                    won = mine.rank == 1,
                    timestampMs = finished.timestampMs.takeIf { it > 0 } ?: System.currentTimeMillis()
                )
            )
        }
    }

    override fun onCleared() {
        wsClient.disconnect()
        super.onCleared()
    }
}
