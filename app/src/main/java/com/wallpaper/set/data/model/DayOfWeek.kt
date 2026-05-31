package com.wallpaper.set.data.model

import java.util.Calendar

enum class DayOfWeek(val bit: Int, val label: String, val shortLabel: String) {
    MONDAY(1, "月曜日", "月"),
    TUESDAY(2, "火曜日", "火"),
    WEDNESDAY(4, "水曜日", "水"),
    THURSDAY(8, "木曜日", "木"),
    FRIDAY(16, "金曜日", "金"),
    SATURDAY(32, "土曜日", "土"),
    SUNDAY(64, "日曜日", "日");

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
