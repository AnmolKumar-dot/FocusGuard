package com.focusguard.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Blocking only works while the Accessibility service is on. Android (and many phone makers) can
 * switch it off without warning after a reboot, an app update, a crash, or when the app is put to
 * sleep. An ordinary app cannot turn it back on by itself, so this keeps watching and shows a
 * one-tap warning that opens the right Settings screen. It also remembers whether the service was
 * ever on, so the warning survives restarts and app updates.
 */
object A11yWatch {
    private const val ID = 4203
    private const val CH = "a11y_alert"
    private const val EVERY_MS = 15 * 60_000L
    private const val QUICK_MS = 2_500L
    private const val SNOOZE_MS = 12 * 60 * 60_000L
    private const val SP = "a11y_watch"

    const val ACTION_SNOOZE = "com.focusguard.app.action.A11Y_SNOOZE"
    const val ACTION_QUICK = "com.focusguard.app.action.A11Y_QUICK"

    /** True when a session, a schedule, bedtime, a limit or a pause screen needs the service. */
    private fun needed(p: Prefs): Boolean =
        p.isBlockingNow() || p.allSchedules().any { it.enabled } ||
            (p.limitsEnabled && p.limits().isNotEmpty()) || p.pausePackages.isNotEmpty()

    /** Shows the warning when the service is off and needed; removes it otherwise. Never throws. */
    fun check(context: Context) {
        try {
            val ctx = context.applicationContext
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val sp = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)
            if (isAccessibilityServiceEnabled(ctx)) {
                val hadSnooze = sp.getLong("snooze", 0L) != 0L
                if (!sp.getBoolean("ever", false) || hadSnooze) {
                    sp.edit().putBoolean("ever", true).putLong("snooze", 0L).apply()
                }
                nm.cancel(ID)
                return
            }
            // Only warn people who actually turned the service on once and have rules that use it.
            if (!sp.getBoolean("ever", false) || !needed(Prefs(ctx))) {
                nm.cancel(ID)
                return
            }
            if (System.currentTimeMillis() < sp.getLong("snooze", 0L)) return
            if (Build.VERSION.SDK_INT >= 26) {
                val channel = NotificationChannel(
                    CH, ctx.getString(R.string.channel_alert), NotificationManager.IMPORTANCE_HIGH
                )
                nm.createNotificationChannel(channel)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val openA11y = PendingIntent.getActivity(
                ctx, 3,
                Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                flags
            )
            val openInfo = PendingIntent.getActivity(
                ctx, 5,
                Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(android.net.Uri.parse("package:" + ctx.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                flags
            )
            val snooze = PendingIntent.getBroadcast(
                ctx, 6, Intent(ctx, A11yReceiver::class.java).setAction(ACTION_SNOOZE), flags
            )
            val text = ctx.getString(R.string.a11y_off_text)
            val n = NotificationCompat.Builder(ctx, CH)
                .setSmallIcon(R.drawable.ic_block)
                .setContentTitle(ctx.getString(R.string.a11y_off_title))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ERROR)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setColor(ContextCompat.getColor(ctx, R.color.danger))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openA11y)
                .setDeleteIntent(snooze)
                .addAction(0, ctx.getString(R.string.a11y_action_turn_on), openA11y)
                .addAction(0, ctx.getString(R.string.a11y_action_app_info), openInfo)
                .build()
            nm.notify(ID, n)
        } catch (e: Throwable) {
            // notifications may be switched off; nothing else to do
        }
    }

    /** A swipe-away quiets the warning for 12 hours instead of losing it for good. */
    fun snooze(context: Context) {
        try {
            val ctx = context.applicationContext
            ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit()
                .putLong("snooze", System.currentTimeMillis() + SNOOZE_MS).apply()
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(ID)
        } catch (e: Throwable) {
            // ignore
        }
    }

    /** Checks every ~15 minutes, in Doze too, even when the permanent notification is off. */
    fun scheduleAlarm(context: Context) {
        try {
            val ctx = context.applicationContext
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = PendingIntent.getBroadcast(
                ctx, 4, Intent(ctx, A11yReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            // One-shot + rescheduled by the receiver so it keeps working in Doze (and can't be
            // cancelled by an inexact repeating alarm being rescheduled by the system).
            am.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + EVERY_MS, pi
            )
        } catch (e: Throwable) {
            // optional
        }
    }

    /**
     * A fast re-check, fired when the accessibility service unbinds or dies. The system can take a
     * moment to update its settings value, so waiting a couple of seconds avoids false alarms.
     */
    fun scheduleQuickCheck(context: Context) {
        try {
            val ctx = context.applicationContext
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = PendingIntent.getBroadcast(
                ctx, 5, Intent(ctx, A11yReceiver::class.java).setAction(ACTION_QUICK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + QUICK_MS, pi
            )
        } catch (e: Throwable) {
            // optional
        }
    }
}

class A11yReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == A11yWatch.ACTION_SNOOZE) {
            A11yWatch.snooze(context)
            return
        }
        A11yWatch.check(context)
        A11yWatch.scheduleAlarm(context)
    }
}
