package com.binu.pilltracker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat

/** Fires when a dose is due, and for snoozes and follow-up reminders. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        Reminders.ensureChannels(context)
        val medId = intent.getIntExtra(EXTRA_MED, -1)
        val scheduled = intent.getLongExtra(EXTRA_TIME, 0L)
        val now = System.currentTimeMillis()
        val med = Store.med(medId)
        val prefs = Store.data.value.prefs
        val pending = med != null && med.active && Store.log(medId, scheduled) == null

        when (intent.action) {
            Reminders.ACTION_DUE -> {
                // Skip doses that are hours stale (e.g. the phone was off).
                if (pending && med != null && now - scheduled < 6 * 3_600_000L) {
                    Reminders.showDose(context, med, scheduled)
                    if (prefs.nagMin > 0 && prefs.nagMax > 0) {
                        Reminders.scheduleRemind(context, medId, scheduled, now + prefs.nagMin * 60_000L, 1)
                    }
                }
                Reminders.scheduleNext(context, medId, maxOf(scheduled, now))
            }
            Reminders.ACTION_REMIND -> {
                if (pending && med != null) {
                    Reminders.showDose(context, med, scheduled)
                    val nag = intent.getIntExtra(EXTRA_NAG, 0)
                    if (prefs.nagMin > 0 && nag < prefs.nagMax) {
                        Reminders.scheduleRemind(context, medId, scheduled, now + prefs.nagMin * 60_000L, nag + 1)
                    }
                }
            }
        }
    }
}

/** Taken / Snooze / Skip buttons on the notification. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        val medId = intent.getIntExtra(EXTRA_MED, -1)
        val scheduled = intent.getLongExtra(EXTRA_TIME, 0L)
        when (intent.action) {
            Reminders.ACTION_TAKE -> {
                confirmVibrate(context)
                Reminders.resolve(context, medId, scheduled, DoseStatus.TAKEN)
            }
            Reminders.ACTION_SKIP -> Reminders.resolve(context, medId, scheduled, DoseStatus.SKIPPED)
            Reminders.ACTION_SNOOZE -> {
                NotificationManagerCompat.from(context).cancel(Reminders.notifId(medId, scheduled))
                val mins = Store.data.value.prefs.snoozeMin
                Reminders.scheduleRemind(context, medId, scheduled, System.currentTimeMillis() + mins * 60_000L, 0)
            }
        }
    }
}

/** Alarms are wiped on reboot, update or clock change, so set them again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        Reminders.ensureChannels(context)
        Reminders.rescheduleAll(context)
    }
}
