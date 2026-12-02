package com.neitl.clock.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.neitl.clock.data.Prefs

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appCtx = context.applicationContext

        when (action) {
            AlarmScheduler.ACTION_ALARM_FIRED -> {
                val alarmId = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_ID, -1)
                val hour = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_HOUR, 0).coerceIn(0, 23)
                val minute = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_MINUTE, 0).coerceIn(0, 59)
                val label = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_LABEL).orEmpty().take(64)
                val isSnooze = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_SNOOZE, false)

                if (!isSnooze && alarmId > 0) {
                    val prefs = Prefs(appCtx)
                    val alarms = prefs.loadAlarms().toMutableList()
                    val idx = alarms.indexOfFirst { it.id == alarmId }
                    if (idx >= 0) {
                        val item = alarms[idx]
                        if (item.repeatDays.isEmpty()) {
                            alarms[idx] = item.copy(enabled = false)
                            prefs.saveAlarms(alarms)
                        } else if (item.enabled) {
                            AlarmScheduler.scheduleAlarm(appCtx, item, System.currentTimeMillis() + 1000L)
                        }
                    }
                }

                val svcIntent = Intent(appCtx, AlarmRingingService::class.java).apply {
                    putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                    putExtra(AlarmScheduler.EXTRA_ALARM_HOUR, hour)
                    putExtra(AlarmScheduler.EXTRA_ALARM_MINUTE, minute)
                    putExtra(AlarmScheduler.EXTRA_ALARM_LABEL, label)
                    putExtra(AlarmScheduler.EXTRA_IS_TIMER, false)
                }
                ContextCompat.startForegroundService(appCtx, svcIntent)
            }

            AlarmScheduler.ACTION_TIMER_FIRED -> {
                val prefs = Prefs(appCtx)
                prefs.saveTimerState(prefs.getTimerTotalMillis(), 0L, 0L, false)

                val svcIntent = Intent(appCtx, AlarmRingingService::class.java).apply {
                    putExtra(AlarmScheduler.EXTRA_ALARM_ID, -1)
                    putExtra(AlarmScheduler.EXTRA_ALARM_LABEL, "ТАЙМЕР ЗАВЕРШЁН")
                    putExtra(AlarmScheduler.EXTRA_IS_TIMER, true)
                }
                ContextCompat.startForegroundService(appCtx, svcIntent)
            }

            AlarmScheduler.ACTION_DISMISS -> {
                appCtx.stopService(Intent(appCtx, AlarmRingingService::class.java))
            }

            AlarmScheduler.ACTION_SNOOZE -> {
                val alarmId = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_ID, -1)
                val hour = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_HOUR, 0).coerceIn(0, 23)
                val minute = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_MINUTE, 0).coerceIn(0, 59)
                val label = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_LABEL).orEmpty().take(64)
                if (alarmId > 0) {
                    AlarmScheduler.scheduleSnooze(appCtx, alarmId, hour, minute, label, snoozeMinutes = 5)
                }
                appCtx.stopService(Intent(appCtx, AlarmRingingService::class.java))
            }
        }
    }
}
