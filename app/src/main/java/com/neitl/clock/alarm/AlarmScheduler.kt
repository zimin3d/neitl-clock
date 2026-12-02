package com.neitl.clock.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.neitl.clock.data.AlarmItem
import com.neitl.clock.data.Prefs
import com.neitl.clock.ui.MainActivity
import com.neitl.clock.util.ClockUtils

object AlarmScheduler {

    const val ACTION_ALARM_FIRED = "com.neitl.clock.action.ALARM_FIRED"
    const val ACTION_TIMER_FIRED = "com.neitl.clock.action.TIMER_FIRED"
    const val ACTION_DISMISS = "com.neitl.clock.action.DISMISS"
    const val ACTION_SNOOZE = "com.neitl.clock.action.SNOOZE"
    const val ACTION_RING_STOPPED = "com.neitl.clock.action.RING_STOPPED"

    const val EXTRA_ALARM_ID = "alarm_id"
    const val EXTRA_ALARM_HOUR = "alarm_hour"
    const val EXTRA_ALARM_MINUTE = "alarm_minute"
    const val EXTRA_ALARM_LABEL = "alarm_label"
    const val EXTRA_IS_SNOOZE = "is_snooze"
    const val EXTRA_IS_TIMER = "is_timer"

    private const val SNOOZE_REQ_OFFSET = 100_000
    private const val REQ_TIMER = 200_001
    private const val REQ_SHOW_APP = 200_002

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.applicationContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return false
        return am.canScheduleExactAlarms()
    }

    fun scheduleAlarm(
        context: Context,
        alarm: AlarmItem,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        val appCtx = context.applicationContext
        val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return 0L
        val triggerAt = ClockUtils.computeNextTriggerMillis(
            hour = alarm.hour,
            minute = alarm.minute,
            repeatDays = alarm.repeatDays,
            nowMillis = nowMillis
        )
        val firePi = buildAlarmPendingIntent(
            context = appCtx,
            requestCode = alarm.id,
            alarmId = alarm.id,
            hour = alarm.hour,
            minute = alarm.minute,
            label = alarm.label,
            isSnooze = false
        )
        scheduleExactClock(appCtx, am, triggerAt, firePi)
        return triggerAt
    }

    fun scheduleSnooze(
        context: Context,
        alarmId: Int,
        hour: Int,
        minute: Int,
        label: String,
        snoozeMinutes: Int = 5
    ): Long {
        val appCtx = context.applicationContext
        val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return 0L
        val triggerAt = ClockUtils.computeSnoozeTriggerMillis(System.currentTimeMillis(), snoozeMinutes)
        val reqCode = SNOOZE_REQ_OFFSET + (alarmId and 0x7FFF)
        val firePi = buildAlarmPendingIntent(
            context = appCtx,
            requestCode = reqCode,
            alarmId = alarmId,
            hour = hour,
            minute = minute,
            label = label,
            isSnooze = true
        )
        scheduleExactClock(appCtx, am, triggerAt, firePi)
        return triggerAt
    }

    fun cancelAlarm(context: Context, alarmId: Int) {
        val appCtx = context.applicationContext
        val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

        val mainIntent = Intent(appCtx, AlarmReceiver::class.java).setAction(ACTION_ALARM_FIRED)
        PendingIntent.getBroadcast(
            appCtx,
            alarmId,
            mainIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )?.let {
            am.cancel(it)
            it.cancel()
        }

        val snoozeReq = SNOOZE_REQ_OFFSET + (alarmId and 0x7FFF)
        PendingIntent.getBroadcast(
            appCtx,
            snoozeReq,
            mainIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )?.let {
            am.cancel(it)
            it.cancel()
        }
    }

    fun scheduleTimer(context: Context, endAtMillis: Long) {
        val appCtx = context.applicationContext
        val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(appCtx, AlarmReceiver::class.java).apply {
            action = ACTION_TIMER_FIRED
        }
        val pi = PendingIntent.getBroadcast(
            appCtx,
            REQ_TIMER,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (canScheduleExactAlarms(appCtx)) {
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAtMillis, pi)
                return
            } catch (_: SecurityException) {
            }
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAtMillis, pi)
    }

    fun cancelTimer(context: Context) {
        val appCtx = context.applicationContext
        val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(appCtx, AlarmReceiver::class.java).apply {
            action = ACTION_TIMER_FIRED
        }
        PendingIntent.getBroadcast(
            appCtx,
            REQ_TIMER,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )?.let {
            am.cancel(it)
            it.cancel()
        }
    }

    fun rescheduleAllEnabled(context: Context) {
        val appCtx = context.applicationContext
        val prefs = Prefs(appCtx)
        val now = System.currentTimeMillis()
        for (alarm in prefs.loadAlarms()) {
            if (alarm.enabled) {
                scheduleAlarm(appCtx, alarm, now)
            } else {
                cancelAlarm(appCtx, alarm.id)
            }
        }
        if (prefs.isTimerRunning()) {
            val endAt = prefs.getTimerEndAtMillis()
            if (endAt > now) {
                scheduleTimer(appCtx, endAt)
            } else {
                prefs.saveTimerState(prefs.getTimerTotalMillis(), 0L, 0L, false)
            }
        }
    }

    private fun scheduleExactClock(
        appCtx: Context,
        am: AlarmManager,
        triggerAt: Long,
        firePi: PendingIntent
    ) {
        if (canScheduleExactAlarms(appCtx)) {
            try {
                val showIntent = Intent(appCtx, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                val showPi = PendingIntent.getActivity(
                    appCtx,
                    REQ_SHOW_APP,
                    showIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                am.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, showPi), firePi)
                return
            } catch (_: SecurityException) {
            }
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, firePi)
    }

    private fun buildAlarmPendingIntent(
        context: Context,
        requestCode: Int,
        alarmId: Int,
        hour: Int,
        minute: Int,
        label: String,
        isSnooze: Boolean
    ): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = ACTION_ALARM_FIRED
            putExtra(EXTRA_ALARM_ID, alarmId)
            putExtra(EXTRA_ALARM_HOUR, hour)
            putExtra(EXTRA_ALARM_MINUTE, minute)
            putExtra(EXTRA_ALARM_LABEL, label)
            putExtra(EXTRA_IS_SNOOZE, isSnooze)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
