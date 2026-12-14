package com.binu.pilltracker

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

const val EXTRA_MED = "med"
const val EXTRA_TIME = "scheduled"
const val EXTRA_NAG = "nag"

object Reminders {
    private const val CHANNEL = "doses"
    private const val CHANNEL_HIDDEN = "doses_hidden"
    private const val CHANNEL_REFILL = "refills"
    private const val CHANNEL_REFILL_HIDDEN = "refills_hidden"

    // A channel set to private makes Android hide details on the lock screen whatever the phone-wide setting is.
    private fun doseChannel() = if (Store.data.value.prefs.hideOnLock) CHANNEL_HIDDEN else CHANNEL
    private fun refillChannel() = if (Store.data.value.prefs.hideOnLock) CHANNEL_REFILL_HIDDEN else CHANNEL_REFILL
    const val ACTION_DUE = "com.binu.pilltracker.DUE"
    const val ACTION_REMIND = "com.binu.pilltracker.REMIND"
    const val ACTION_TAKE = "com.binu.pilltracker.TAKE"
    const val ACTION_SKIP = "com.binu.pilltracker.SKIP"
    const val ACTION_SNOOZE = "com.binu.pilltracker.SNOOZE"

    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        // Old channels forced details onto the lock screen; channels can't be changed, so replace them.
        nm.deleteNotificationChannel("dose_reminders")
        nm.deleteNotificationChannel("refill")
        fun dose(id: String, name: String, hidden: Boolean) =
            NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Reminders to take your medication"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 400, 250, 400)
                if (hidden) lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
            }
        fun refill(id: String, name: String, hidden: Boolean) =
            NotificationChannel(id, name, NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "When a medication is running low"
                if (hidden) lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
            }
        nm.createNotificationChannels(
            listOf(
                dose(CHANNEL_HIDDEN, "Dose reminders (details hidden on lock screen)", true),
                dose(CHANNEL, "Dose reminders (details shown on lock screen)", false),
                refill(CHANNEL_REFILL_HIDDEN, "Refill warnings (details hidden on lock screen)", true),
                refill(CHANNEL_REFILL, "Refill warnings (details shown on lock screen)", false),
            )
        )
    }

    private fun alarms(ctx: Context): AlarmManager = ctx.getSystemService(AlarmManager::class.java)

    private fun dueIntent(ctx: Context, medId: Int, scheduled: Long = 0L): PendingIntent {
        val i = Intent(ctx, AlarmReceiver::class.java)
            .setAction(ACTION_DUE)
            .setData(Uri.parse("pilltracker://due/$medId"))
            .putExtra(EXTRA_MED, medId)
            .putExtra(EXTRA_TIME, scheduled)
        return PendingIntent.getBroadcast(ctx, 0, i, FLAGS)
    }

    private fun remindIntent(ctx: Context, medId: Int, scheduled: Long, nag: Int): PendingIntent {
        val i = Intent(ctx, AlarmReceiver::class.java)
            .setAction(ACTION_REMIND)
            .setData(Uri.parse("pilltracker://remind/$medId/$scheduled"))
            .putExtra(EXTRA_MED, medId)
            .putExtra(EXTRA_TIME, scheduled)
            .putExtra(EXTRA_NAG, nag)
        return PendingIntent.getBroadcast(ctx, 0, i, FLAGS)
    }

    fun rescheduleAll(ctx: Context) {
        Store.init(ctx)
        val now = System.currentTimeMillis()
        Store.data.value.meds.forEach { scheduleNext(ctx, it.id, now) }
    }

    /** Sets the alarm for this med's next dose after [after], or cancels it if there is none. */
    fun scheduleNext(ctx: Context, medId: Int, after: Long) {
        val next = Store.med(medId)?.let { Schedules.nextAfter(it, after) }
        if (next == null) {
            alarms(ctx).cancel(dueIntent(ctx, medId))
            return
        }
        setExact(ctx, next, dueIntent(ctx, medId, next))
    }

    fun scheduleRemind(ctx: Context, medId: Int, scheduled: Long, at: Long, nag: Int) =
        setExact(ctx, at, remindIntent(ctx, medId, scheduled, nag))

    fun cancelRemind(ctx: Context, medId: Int, scheduled: Long) =
        alarms(ctx).cancel(remindIntent(ctx, medId, scheduled, 0))

    private fun setExact(ctx: Context, at: Long, pi: PendingIntent) {
        val am = alarms(ctx)
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun notifId(medId: Int, scheduled: Long): Int = "$medId@$scheduled".hashCode()

    fun canNotify(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun showDose(ctx: Context, med: Med, scheduled: Long) {
        if (!canNotify(ctx)) return
        fun act(action: String): PendingIntent = PendingIntent.getBroadcast(
            ctx, 0,
            Intent(ctx, ActionReceiver::class.java)
                .setAction(action)
                .setData(Uri.parse("pilltracker://act/$action/${med.id}/$scheduled"))
                .putExtra(EXTRA_MED, med.id)
                .putExtra(EXTRA_TIME, scheduled),
            FLAGS,
        )
        val prefs = Store.data.value.prefs
        val snooze = prefs.snoozeMin
        val text = "${doseText(med)} · due ${fmtTime(scheduled)}"
        val big = if (med.notes.isBlank()) text else "$text\n${med.notes}"
        val take = act(ACTION_TAKE)
        val snoozeAct = act(ACTION_SNOOZE)
        val skip = act(ACTION_SKIP)
        // What the lock screen shows when details are hidden.
        val public = NotificationCompat.Builder(ctx, doseChannel())
            .setSmallIcon(R.drawable.ic_stat_pill)
            .setColor(MedColors[0].toArgb())
            .setContentTitle("Medication reminder")
            .setContentText("A dose is due at ${fmtTime(scheduled)}. Unlock to see details.")
            .setWhen(scheduled)
            .setShowWhen(true)
            .setContentIntent(openApp(ctx))
            .addAction(0, "Taken", take)
            .addAction(0, "Snooze $snooze min", snoozeAct)
            .addAction(0, "Skip", skip)
            .build()
        val n = NotificationCompat.Builder(ctx, doseChannel())
            .setSmallIcon(R.drawable.ic_stat_pill)
            .setColor(MedColors[med.color.mod(MedColors.size)].toArgb())
            .setContentTitle("Time to take ${med.name}")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(big))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(if (prefs.hideOnLock) NotificationCompat.VISIBILITY_PRIVATE else NotificationCompat.VISIBILITY_PUBLIC)
            .setPublicVersion(public)
            .setWhen(scheduled)
            .setShowWhen(true)
            .setContentIntent(openApp(ctx))
            .setAutoCancel(false)
            .addAction(0, "Taken", take)
            .addAction(0, "Snooze $snooze min", snoozeAct)
            .addAction(0, "Skip", skip)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(notifId(med.id, scheduled), n)
        } catch (_: SecurityException) {
        }
    }

    fun showLow(ctx: Context, med: Med) {
        if (!canNotify(ctx)) return
        val left = med.stock ?: return
        val n = NotificationCompat.Builder(ctx, refillChannel())
            .setSmallIcon(R.drawable.ic_stat_pill)
            .setContentTitle("Running low on ${med.name}")
            .setContentText("Only ${fmtNum(left)} ${formLabel(med.form, left)} left. Time to refill.")
            .setVisibility(
                if (Store.data.value.prefs.hideOnLock) NotificationCompat.VISIBILITY_PRIVATE
                else NotificationCompat.VISIBILITY_PUBLIC
            )
            .setPublicVersion(
                NotificationCompat.Builder(ctx, refillChannel())
                    .setSmallIcon(R.drawable.ic_stat_pill)
                    .setContentTitle("Refill reminder")
                    .setContentText("A medication is running low. Unlock to see details.")
                    .build()
            )
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(900_000 + med.id, n)
        } catch (_: SecurityException) {
        }
    }

    fun showTest(ctx: Context) {
        showDose(ctx, Med(id = -1, name = "Test medication", strength = "Reminders are working"), System.currentTimeMillis())
    }

    /** Marks a scheduled dose and tidies up its notification and follow-up reminders. */
    fun resolve(ctx: Context, medId: Int, scheduled: Long, status: DoseStatus?) {
        val low = Store.setDose(medId, scheduled, status)
        NotificationManagerCompat.from(ctx).cancel(notifId(medId, scheduled))
        cancelRemind(ctx, medId, scheduled)
        if (low) Store.med(medId)?.let { showLow(ctx, it) }
    }

    fun takeAsNeeded(ctx: Context, medId: Int) {
        if (Store.logAsNeeded(medId)) Store.med(medId)?.let { showLow(ctx, it) }
    }
}
