package com.hilamalu.oshiwall.data.model

import androidx.annotation.StringRes
import com.hilamalu.oshiwall.R

/**
 * How a [Schedule] is triggered.
 *
 * - [TIME]: fired by [android.app.AlarmManager] at the schedule's hour/minute on
 *   the selected days of the week (the original behaviour).
 * - [SCREEN_OFF]: fired every time the screen turns off
 *   ([android.content.Intent.ACTION_SCREEN_OFF]), handled by the resident
 *   foreground service instead of an alarm. The schedule's hour/minute/daysOfWeek
 *   are unused for this type.
 */
enum class TriggerType(
    val value: Int,
    @StringRes val labelRes: Int
) {
    TIME(0, R.string.trigger_type_time),
    SCREEN_OFF(1, R.string.trigger_type_screen_off);

    companion object {
        /**
         * Convert a stored Int value back to a [TriggerType]. Falls back to
         * [TIME] for unknown/out-of-range values (legacy or corrupted DB rows)
         * instead of throwing, mirroring [WallpaperTarget.fromValue].
         */
        fun fromValue(value: Int): TriggerType =
            entries.firstOrNull { it.value == value } ?: TIME
    }
}
