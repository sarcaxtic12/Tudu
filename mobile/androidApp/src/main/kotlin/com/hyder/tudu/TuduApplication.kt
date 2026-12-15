package com.hyder.tudu

import android.app.Application
import com.hyder.tudu.sync.TuduWorkScheduler

class TuduApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        TuduWorkScheduler.scheduleBackgroundWork(this)
    }
}
