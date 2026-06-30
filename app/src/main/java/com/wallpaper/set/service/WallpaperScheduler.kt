package com.hilamalu.oshiwall.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.hilamalu.oshiwall.data.model.DayOfWeek
import com.hilamalu.oshiwall.data.model.Schedule
import com.hilamalu.oshiwall.data.model.TriggerType
import com.hilamalu.oshiwall.receiver.AlarmReceiver
import java.util.Calendar

object WallpaperScheduler {

    private const val REQUEST_CODE_BASE = 10000

    private const val TAG = "WallpaperScheduler"

    fun scheduleAlarm(context: Context, schedule: Schedule) {
        if (!schedule.isEnabled) return
        // Screen-off schedules are driven by ScreenWallpaperService, not alarms.
        if (schedule.triggerType != TriggerType.TIME.value) return

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        // Check exact alarm permission on Android 12+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            Log.w(TAG, "Cannot schedule exact alarms: permission not granted")
            return
        }

        val days = DayOfWeek.fromBitmask(schedule.daysOfWeek)

        if (days.isEmpty()) {
            // No specific days = schedule for next occurrence
            val nextTime = getNextAlarmTime(schedule.hour, schedule.minute, null)
            val pendingIntent = createPendingIntent(context, schedule.id, 0)
            setExactAlarm(alarmManager, nextTime, pendingIntent)
        } else {
            // Schedule for each selected day
            for (day in days) {
                val nextTime = getNextAlarmTime(schedule.hour, schedule.minute, day)
                val pendingIntent = createPendingIntent(context, schedule.id, day.bit)
                setExactAlarm(alarmManager, nextTime, pendingIntent)
            }
        }
    }

    /**
     * Set an exact alarm, swallowing [SecurityException]. The exact-alarm
     * permission may be revoked between [AlarmManager.canScheduleExactAlarms]
     * and this call (TOCTOU). When that happens we skip this alarm instead of
     * propagating the exception, which would otherwise crash the calling
     * BroadcastReceiver or ViewModel coroutine.
     */
    private fun setExactAlarm(
        alarmManager: AlarmManager,
        triggerAtMillis: Long,
        pendingIntent: PendingIntent
    ) {
        try {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm permission revoked while scheduling", e)
        }
    }

    fun cancelAlarm(context: Context, schedule: Schedule) {
        // Screen-off schedules never registered an alarm; nothing to cancel.
        if (schedule.triggerType != TriggerType.TIME.value) return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val days = DayOfWeek.fromBitmask(schedule.daysOfWeek)

        if (days.isEmpty()) {
            val pendingIntent = createPendingIntent(context, schedule.id, 0)
            alarmManager.cancel(pendingIntent)
        } else {
            for (day in days) {
                val pendingIntent = createPendingIntent(context, schedule.id, day.bit)
                alarmManager.cancel(pendingIntent)
            }
        }
    }

    fun rescheduleAll(context: Context, schedules: List<Schedule>) {
        for (schedule in schedules) {
            if (schedule.isEnabled) {
                scheduleAlarm(context, schedule)
            }
        }
    }

    /**
     * Cancel every alarm registered for the supplied [schedules]. Used by the
     * restore-from-backup flow before the database is replaced — without this
     * the AlarmManager keeps PendingIntents pointing at stale schedule ids.
     */
    fun cancelAll(context: Context, schedules: List<Schedule>) {
        for (schedule in schedules) {
            cancelAlarm(context, schedule)
        }
    }

    private fun createPendingIntent(context: Context, scheduleId: Long, dayBit: Int): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(AlarmReceiver.EXTRA_SCHEDULE_ID, scheduleId)
            putExtra(AlarmReceiver.EXTRA_DAY_BIT, dayBit)
        }
        // Use hashCode-based approach to avoid Int overflow for large scheduleId values
        val requestCode = REQUEST_CODE_BASE + ((scheduleId * 100 + dayBit) % Int.MAX_VALUE).toInt()
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun getNextAlarmTime(hour: Int, minute: Int, day: DayOfWeek?): Long {
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        if (day != null) {
            val targetDay = DayOfWeek.toCalendarDay(day)
            val currentDay = calendar.get(Calendar.DAY_OF_WEEK)
            var daysUntil = targetDay - currentDay
            if (daysUntil < 0) daysUntil += 7
            if (daysUntil == 0 && calendar.timeInMillis <= System.currentTimeMillis()) {
                daysUntil = 7
            }
            calendar.add(Calendar.DAY_OF_YEAR, daysUntil)
        } else {
            // No specific day, schedule for next occurrence
            if (calendar.timeInMillis <= System.currentTimeMillis()) {
                calendar.add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        return calendar.timeInMillis
    }
}
