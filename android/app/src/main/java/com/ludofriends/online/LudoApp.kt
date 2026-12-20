package com.ludofriends.online

import android.app.Application
import com.ludofriends.online.audio.SoundManager
import com.ludofriends.online.data.StatsDatabase
import com.ludofriends.online.data.UserPrefs

class LudoApp : Application() {
    lateinit var prefs: UserPrefs
        private set
    lateinit var statsDb: StatsDatabase
        private set
    lateinit var soundManager: SoundManager
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = UserPrefs(this)
        statsDb = StatsDatabase.getInstance(this)
        soundManager = SoundManager(this)
    }

    override fun onTerminate() {
        soundManager.release()
        super.onTerminate()
    }
}
