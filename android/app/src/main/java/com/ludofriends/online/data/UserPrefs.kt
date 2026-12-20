package com.ludofriends.online.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ludofriends.online.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "ludo_friends_prefs")

data class UserSettings(
    val nickname: String = "",
    val avatarId: Int = 0,
    val preferredColor: String = "RED",
    val playerId: String = "",
    val sessionToken: String = "",
    val serverUrl: String = BuildConfig.DEFAULT_SERVER_URL,
    val sfxEnabled: Boolean = true,
    val bgmEnabled: Boolean = true,
    val sfxVolume: Float = 0.85f,
    val bgmVolume: Float = 0.35f,
    val vibrationEnabled: Boolean = true,
    val chatMuted: Boolean = false,
    val lastRoomCode: String = ""
)

class UserPrefs(private val context: Context) {
    private object Keys {
        val NICKNAME = stringPreferencesKey("nickname")
        val AVATAR_ID = intPreferencesKey("avatar_id")
        val PREFERRED_COLOR = stringPreferencesKey("preferred_color")
        val PLAYER_ID = stringPreferencesKey("player_id")
        val SESSION_TOKEN = stringPreferencesKey("session_token")
        val SERVER_URL = stringPreferencesKey("server_url")
        val SFX_ENABLED = booleanPreferencesKey("sfx_enabled")
        val BGM_ENABLED = booleanPreferencesKey("bgm_enabled")
        val SFX_VOLUME = floatPreferencesKey("sfx_volume")
        val BGM_VOLUME = floatPreferencesKey("bgm_volume")
        val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
        val CHAT_MUTED = booleanPreferencesKey("chat_muted")
        val LAST_ROOM_CODE = stringPreferencesKey("last_room_code")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { p ->
        UserSettings(
            nickname = p[Keys.NICKNAME] ?: "",
            avatarId = p[Keys.AVATAR_ID] ?: 0,
            preferredColor = p[Keys.PREFERRED_COLOR] ?: "RED",
            playerId = p[Keys.PLAYER_ID] ?: "",
            sessionToken = p[Keys.SESSION_TOKEN] ?: "",
            serverUrl = p[Keys.SERVER_URL]?.takeIf { it.isNotBlank() } ?: BuildConfig.DEFAULT_SERVER_URL,
            sfxEnabled = p[Keys.SFX_ENABLED] ?: true,
            bgmEnabled = p[Keys.BGM_ENABLED] ?: true,
            sfxVolume = p[Keys.SFX_VOLUME] ?: 0.85f,
            bgmVolume = p[Keys.BGM_VOLUME] ?: 0.35f,
            vibrationEnabled = p[Keys.VIBRATION_ENABLED] ?: true,
            chatMuted = p[Keys.CHAT_MUTED] ?: false,
            lastRoomCode = p[Keys.LAST_ROOM_CODE] ?: ""
        )
    }

    suspend fun saveProfile(nickname: String, avatarId: Int, preferredColor: String) {
        context.dataStore.edit {
            it[Keys.NICKNAME] = nickname.trim().take(20)
            it[Keys.AVATAR_ID] = avatarId
            it[Keys.PREFERRED_COLOR] = preferredColor
        }
    }

    suspend fun saveAuth(playerId: String, sessionToken: String) {
        context.dataStore.edit {
            it[Keys.PLAYER_ID] = playerId
            it[Keys.SESSION_TOKEN] = sessionToken
        }
    }

    suspend fun saveServerUrl(url: String) {
        val clean = url.trim().trimEnd('/')
        context.dataStore.edit {
            it[Keys.SERVER_URL] = clean.ifBlank { BuildConfig.DEFAULT_SERVER_URL }
            // Reset auth token if server changed so guest identity re-registers cleanly.
            it[Keys.SESSION_TOKEN] = ""
            it[Keys.PLAYER_ID] = ""
        }
    }

    suspend fun saveAudio(
        sfxEnabled: Boolean,
        bgmEnabled: Boolean,
        sfxVolume: Float,
        bgmVolume: Float,
        vibrationEnabled: Boolean,
        chatMuted: Boolean
    ) {
        context.dataStore.edit {
            it[Keys.SFX_ENABLED] = sfxEnabled
            it[Keys.BGM_ENABLED] = bgmEnabled
            it[Keys.SFX_VOLUME] = sfxVolume.coerceIn(0f, 1f)
            it[Keys.BGM_VOLUME] = bgmVolume.coerceIn(0f, 1f)
            it[Keys.VIBRATION_ENABLED] = vibrationEnabled
            it[Keys.CHAT_MUTED] = chatMuted
        }
    }

    suspend fun saveLastRoomCode(code: String) {
        context.dataStore.edit { it[Keys.LAST_ROOM_CODE] = code.uppercase() }
    }
}
