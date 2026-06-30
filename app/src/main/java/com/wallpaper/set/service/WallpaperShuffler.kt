package com.hilamalu.oshiwall.service

import com.hilamalu.oshiwall.data.model.ScheduleWallpaper

/**
 * The result of picking the next wallpaper for a schedule.
 *
 * @property wallpaperId the wallpaper to apply next.
 * @property cycleReset true when the previous shuffle cycle was exhausted and a
 *   new one started with this pick — the caller should reset the `shownInCycle`
 *   flags for the schedule before marking [wallpaperId] as shown.
 */
data class ShufflePick(
    val wallpaperId: Long,
    val cycleReset: Boolean
)

/**
 * Pure selection logic for shuffling a schedule's wallpaper pool.
 *
 * Wallpapers are shown once per cycle (`shownInCycle == false` means "not yet
 * shown this cycle"). When every wallpaper has been shown, the cycle resets and
 * all of them become candidates again. At a cycle boundary we avoid repeating
 * the wallpaper that was just shown ([lastWallpaperId]) when there is an
 * alternative, so the user never sees the same image twice in a row.
 */
object WallpaperShuffler {

    fun pickNext(
        refs: List<ScheduleWallpaper>,
        lastWallpaperId: Long?,
        random: () -> Double = Math::random
    ): ShufflePick? {
        if (refs.isEmpty()) return null

        val unshown = refs.filter { !it.shownInCycle }
        val cycleReset = unshown.isEmpty()
        val pool = if (cycleReset) refs else unshown

        // At a cycle boundary, avoid immediately repeating the last wallpaper
        // when another option exists.
        val candidates = if (cycleReset && pool.size > 1 && lastWallpaperId != null) {
            pool.filter { it.wallpaperId != lastWallpaperId }.ifEmpty { pool }
        } else {
            pool
        }

        val index = (random() * candidates.size).toInt().coerceIn(0, candidates.size - 1)
        return ShufflePick(
            wallpaperId = candidates[index].wallpaperId,
            cycleReset = cycleReset
        )
    }
}
