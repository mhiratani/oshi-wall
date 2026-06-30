package com.hilamalu.oshiwall.data.model

import androidx.annotation.StringRes
import com.hilamalu.oshiwall.R
import java.util.Calendar

enum class DayOfWeek(
    val bit: Int,
    @StringRes val labelRes: Int,
    @StringRes val shortLabelRes: Int
) {
    MONDAY(1, R.string.day_monday, R.string.day_short_monday),
    TUESDAY(2, R.string.day_tuesday, R.string.day_short_tuesday),
    WEDNESDAY(4, R.string.day_wednesday, R.string.day_short_wednesday),
    THURSDAY(8, R.string.day_thursday, R.string.day_short_thursday),
    FRIDAY(16, R.string.day_friday, R.string.day_short_friday),
    SATURDAY(32, R.string.day_saturday, R.string.day_short_saturday),
    SUNDAY(64, R.string.day_sunday, R.string.day_short_sunday);

    companion object {
        fun fromBitmask(bitmask: Int): Set<DayOfWeek> =
            entries.filter { bitmask and it.bit != 0 }.toSet()

        fun toBitmask(days: Set<DayOfWeek>): Int =
            days.fold(0) { acc, day -> acc or day.bit }

        fun toCalendarDay(day: DayOfWeek): Int = when (day) {
            MONDAY -> Calendar.MONDAY
            TUESDAY -> Calendar.TUESDAY
            WEDNESDAY -> Calendar.WEDNESDAY
            THURSDAY -> Calendar.THURSDAY
            FRIDAY -> Calendar.FRIDAY
            SATURDAY -> Calendar.SATURDAY
            SUNDAY -> Calendar.SUNDAY
        }
    }
}
