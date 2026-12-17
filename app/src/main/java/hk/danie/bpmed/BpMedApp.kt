package hk.danie.bpmed

import android.app.Application
import hk.danie.bpmed.notify.Notifier

class BpMedApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.createChannel(this)
    }
}
