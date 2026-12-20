package com.ludofriends.online.network

import com.ludofriends.online.model.CreateRoomRequest
import com.ludofriends.online.model.GuestAuthRequest
import com.ludofriends.online.model.GuestAuthResponse
import com.ludofriends.online.model.JoinRoomRequest
import com.ludofriends.online.model.RoomSnapshot
import com.ludofriends.online.model.ServerHealthResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

class LudoApiClient(
    private val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun checkHealth(baseUrl: String): Result<ServerHealthResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${baseUrl.trimEnd('/')}/health").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Server returned HTTP ${resp.code}")
                json.decodeFromString<ServerHealthResponse>(resp.body?.string().orEmpty())
            }
        }
    }

    suspend fun authenticateGuest(
        baseUrl: String,
        nickname: String,
        avatarId: Int,
        existingToken: String?
    ): Result<GuestAuthResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(
                GuestAuthRequest(nickname, avatarId, existingToken?.takeIf { it.isNotBlank() })
            )
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/auth/guest")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(parseErrorDetail(body, resp.code))
                json.decodeFromString<GuestAuthResponse>(body)
            }
        }
    }

    suspend fun createRoom(
        baseUrl: String,
        token: String,
        preferredColor: String,
        maxPlayers: Int,
        forfeitOnThreeSixes: Boolean
    ): Result<RoomSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(
                CreateRoomRequest(preferredColor, maxPlayers, forfeitOnThreeSixes)
            )
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/rooms")
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(parseErrorDetail(body, resp.code))
                json.decodeFromString<RoomSnapshot>(body)
            }
        }
    }

    suspend fun joinRoom(
        baseUrl: String,
        token: String,
        roomCode: String,
        preferredColor: String?
    ): Result<RoomSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanCode = roomCode.trim().uppercase()
            val payload = json.encodeToString(JoinRoomRequest(preferredColor))
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/rooms/$cleanCode/join")
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(parseErrorDetail(body, resp.code))
                json.decodeFromString<RoomSnapshot>(body)
            }
        }
    }

    fun newWebSocket(
        baseUrl: String,
        roomCode: String,
        token: String,
        listener: WebSocketListener
    ): WebSocket {
        val clean = baseUrl.trimEnd('/')
        val wsBase = when {
            clean.startsWith("https://", ignoreCase = true) -> "wss://" + clean.substring(8)
            clean.startsWith("http://", ignoreCase = true) -> "ws://" + clean.substring(7)
            clean.startsWith("wss://", ignoreCase = true) || clean.startsWith("ws://", ignoreCase = true) -> clean
            else -> "wss://$clean"
        }
        val encodedToken = URLEncoder.encode(token, "UTF-8")
        val url = "$wsBase/ws/rooms/${roomCode.uppercase()}?token=$encodedToken"
        val req = Request.Builder().url(url).build()
        return client.newWebSocket(req, listener)
    }

    private fun parseErrorDetail(body: String, code: Int): String {
        return runCatching {
            val obj = json.parseToJsonElement(body).jsonObject
            obj["detail"]?.jsonPrimitive?.content ?: "Request failed (HTTP $code)"
        }.getOrDefault("Request failed (HTTP $code)")
    }
}

class LudoWebSocketClient(
    private val api: LudoApiClient,
    private val scope: CoroutineScope,
    private val onMessage: (type: String, payload: JsonObject) -> Unit,
    private val onConnected: () -> Unit,
    private val onReconnecting: () -> Unit,
    private val onDisconnected: (String?) -> Unit
) {
    private var webSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var intentionallyClosed = false
    private var reconnectAttempt = 0

    private var activeBaseUrl: String = ""
    private var activeRoomCode: String = ""
    private var activeToken: String = ""

    private val json = Json { ignoreUnknownKeys = true }

    fun connect(baseUrl: String, roomCode: String, token: String) {
        disconnect()
        intentionallyClosed = false
        reconnectAttempt = 0
        activeBaseUrl = baseUrl
        activeRoomCode = roomCode
        activeToken = token
        openSocket()
    }

    private fun openSocket() {
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                reconnectAttempt = 0
                startHeartbeat()
                onConnected()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    val root = json.parseToJsonElement(text).jsonObject
                    val type = root["type"]?.jsonPrimitive?.content ?: return
                    val payload = root["payload"]?.jsonObject ?: buildJsonObject {}
                    onMessage(type, payload)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                stopHeartbeat()
                if (intentionallyClosed || code == 4401 || code == 4403 || code == 4404 || code == 1000) {
                    onDisconnected(reason.takeIf { it.isNotBlank() })
                } else {
                    scheduleReconnect()
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                stopHeartbeat()
                if (intentionallyClosed) {
                    onDisconnected(null)
                } else {
                    scheduleReconnect()
                }
            }
        }
        webSocket = api.newWebSocket(activeBaseUrl, activeRoomCode, activeToken, listener)
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(18_000L)
                send("PING")
            }
        }
    }

    private fun stopHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = null
    }

    private fun scheduleReconnect() {
        if (intentionallyClosed || reconnectJob?.isActive == true) return
        if (reconnectAttempt >= 12) {
            onDisconnected("Unable to reach server after multiple attempts.")
            return
        }
        onReconnecting()
        val delayMs = (1000L * (1 shl reconnectAttempt.coerceAtMost(4))).coerceAtMost(15_000L)
        reconnectAttempt++
        reconnectJob = scope.launch(Dispatchers.IO) {
            delay(delayMs)
            if (!intentionallyClosed) {
                openSocket()
            }
        }
    }

    fun forceReconnectIfNeeded() {
        if (!intentionallyClosed && webSocket == null && activeRoomCode.isNotBlank()) {
            openSocket()
        }
    }

    fun send(type: String, payload: JsonObject = buildJsonObject {}, includeRequestId: Boolean = false): Boolean {
        val ws = webSocket ?: return false
        val envelope = buildJsonObject {
            put("type", type)
            if (includeRequestId) {
                put("request_id", UUID.randomUUID().toString().replace("-", "").take(16))
            }
            put("payload", payload)
        }
        return ws.send(envelope.toString())
    }

    fun disconnect() {
        intentionallyClosed = true
        stopHeartbeat()
        reconnectJob?.cancel()
        reconnectJob = null
        webSocket?.close(1000, "Client left")
        webSocket = null
    }
}
