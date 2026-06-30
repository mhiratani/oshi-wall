package com.hilamalu.oshiwall.service

import com.hilamalu.oshiwall.data.model.Schedule
import com.hilamalu.oshiwall.data.model.TriggerType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenWallpaperServiceControllerTest {

    private fun schedule(
        id: Long,
        triggerType: TriggerType,
        isEnabled: Boolean
    ): Schedule = Schedule(
        id = id,
        hour = 0,
        minute = 0,
        daysOfWeek = 0,
        triggerType = triggerType.value,
        isEnabled = isEnabled
    )

    @Test
    fun shouldRun_falseWhenEmpty() {
        assertFalse(ScreenWallpaperServiceController.shouldRun(emptyList()))
    }

    @Test
    fun shouldRun_falseWhenOnlyTimeSchedules() {
        val schedules = listOf(
            schedule(1, TriggerType.TIME, isEnabled = true),
            schedule(2, TriggerType.TIME, isEnabled = true)
        )
        assertFalse(ScreenWallpaperServiceController.shouldRun(schedules))
    }

    @Test
    fun shouldRun_falseWhenScreenOffButDisabled() {
        val schedules = listOf(
            schedule(1, TriggerType.SCREEN_OFF, isEnabled = false)
        )
        assertFalse(ScreenWallpaperServiceController.shouldRun(schedules))
    }

    @Test
    fun shouldRun_trueWhenAnyEnabledScreenOff() {
        val schedules = listOf(
            schedule(1, TriggerType.TIME, isEnabled = true),
            schedule(2, TriggerType.SCREEN_OFF, isEnabled = false),
            schedule(3, TriggerType.SCREEN_OFF, isEnabled = true)
        )
        assertTrue(ScreenWallpaperServiceController.shouldRun(schedules))
    }
}
