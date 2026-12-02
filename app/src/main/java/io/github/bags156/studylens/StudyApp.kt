package io.github.bags156.studylens

import android.app.Application

class StudyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        History.load(this)
        ModelSetup.refresh(this)
    }
}
