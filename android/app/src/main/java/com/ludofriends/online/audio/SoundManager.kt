package com.ludofriends.online.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.ludofriends.online.R

enum class Sfx(val resId: Int) {
    CLICK(R.raw.sfx_click),
    DICE_ROLL(R.raw.sfx_dice_roll),
    DICE_LAND(R.raw.sfx_dice_land),
    LEAVE_BASE(R.raw.sfx_leave_base),
    STEP(R.raw.sfx_step),
    CAPTURE(R.raw.sfx_capture),
    SAFE(R.raw.sfx_safe),
    HOME_LANE(R.raw.sfx_home_lane),
    TOKEN_FINISH(R.raw.sfx_token_finish),
    VICTORY(R.raw.sfx_victory),
    DEFEAT(R.raw.sfx_defeat),
    PLAYER_JOIN(R.raw.sfx_player_join),
    PLAYER_LEAVE(R.raw.sfx_player_leave),
    NOTIFY(R.raw.sfx_notify),
    ERROR(R.raw.sfx_error)
}

class SoundManager(private val context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val soundPool: SoundPool
    private val soundIds = mutableMapOf<Sfx, Int>()
    private var bgmPlayer: MediaPlayer? = null
    private var focusRequest: AudioFocusRequest? = null

    var sfxEnabled: Boolean = true
    var bgmEnabled: Boolean = true
    var sfxVolume: Float = 0.85f
    var bgmVolume: Float = 0.35f
        set(value) {
            field = value.coerceIn(0f, 1f)
            bgmPlayer?.setVolume(field, field)
        }
    var vibrationEnabled: Boolean = true

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(8)
            .setAudioAttributes(attrs)
            .build()

        Sfx.entries.forEach { sfx ->
            soundIds[sfx] = soundPool.load(context, sfx.resId, 1)
        }
    }

    fun applySettings(
        sfxEnabled: Boolean,
        bgmEnabled: Boolean,
        sfxVolume: Float,
        bgmVolume: Float,
        vibrationEnabled: Boolean
    ) {
        this.sfxEnabled = sfxEnabled
        this.sfxVolume = sfxVolume.coerceIn(0f, 1f)
        this.bgmVolume = bgmVolume.coerceIn(0f, 1f)
        this.vibrationEnabled = vibrationEnabled
        if (this.bgmEnabled != bgmEnabled) {
            this.bgmEnabled = bgmEnabled
            if (bgmEnabled) startBgm() else pauseBgm()
        } else if (bgmEnabled && bgmPlayer?.isPlaying == false) {
            startBgm()
        }
    }

    fun play(sfx: Sfx) {
        if (!sfxEnabled) return
        val id = soundIds[sfx] ?: return
        soundPool.play(id, sfxVolume, sfxVolume, 1, 0, 1f)
    }

    fun vibrate(durationMs: Long = 28L) {
        if (!vibrationEnabled) return
        runCatching {
            val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs)
            }
        }
    }

    private fun requestFocus(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener { change ->
                    if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                        bgmPlayer?.pause()
                    } else if (change == AudioManager.AUDIOFOCUS_GAIN && bgmEnabled) {
                        bgmPlayer?.start()
                    }
                }
                .build().also { focusRequest = it }
            return audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
        return true
    }

    fun startBgm() {
        if (!bgmEnabled) return
        if (!requestFocus()) return
        runCatching {
            val player = bgmPlayer ?: MediaPlayer.create(context, R.raw.bgm_ludo_loop)?.apply {
                isLooping = true
                setVolume(bgmVolume, bgmVolume)
            }.also { bgmPlayer = it }
            if (player != null && !player.isPlaying) {
                player.setVolume(bgmVolume, bgmVolume)
                player.start()
            }
        }
    }

    fun pauseBgm() {
        runCatching {
            if (bgmPlayer?.isPlaying == true) bgmPlayer?.pause()
        }
    }

    fun release() {
        runCatching {
            bgmPlayer?.stop()
            bgmPlayer?.release()
            bgmPlayer = null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            }
            soundPool.release()
        }
    }
}
