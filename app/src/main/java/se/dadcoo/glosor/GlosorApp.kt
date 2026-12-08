package se.dadcoo.glosor

import android.app.Application
import se.dadcoo.glosor.reminders.Reminders

class GlosorApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Reminders.createChannel(this)
        Reminders.scheduleDaily(this)
    }
}
