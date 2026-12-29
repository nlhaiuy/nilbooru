package com.nlhaiuy.nilbooru

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * iOS 式触感：状态变化才给、跟画面对齐、不滥用（普通点按不震）。
 * 用系统触感常量模拟 Taptic Engine 的刻度/开关/确认感，
 * 新常量按 API 级别降级到 CLOCK_TICK / VIRTUAL_KEY。
 */
class IosHaptics(private val view: View) {
    /** 选择刻度：tab/分段切换、拖动滑过每个选项 */
    fun tick() = perform(
        if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK
        else HapticFeedbackConstants.CLOCK_TICK,
    )

    /** 开关拨动 */
    fun toggle(on: Boolean) = perform(
        when {
            Build.VERSION.SDK_INT >= 34 && on -> HapticFeedbackConstants.TOGGLE_ON
            Build.VERSION.SDK_INT >= 34 -> HapticFeedbackConstants.TOGGLE_OFF
            else -> HapticFeedbackConstants.CLOCK_TICK
        },
    )

    /** 成功确认：收藏成功 */
    fun confirm() = perform(
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM
        else HapticFeedbackConstants.VIRTUAL_KEY,
    )

    /** 失败：收藏操作失败 */
    fun reject() = perform(
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT
        else HapticFeedbackConstants.VIRTUAL_KEY,
    )

    /** 手势越过阈值：下拉刷新拉到位 */
    fun threshold() = perform(
        if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
        else HapticFeedbackConstants.CLOCK_TICK,
    )

    private fun perform(constant: Int) {
        view.performHapticFeedback(constant)
    }
}

@Composable
fun rememberIosHaptics(): IosHaptics {
    val view = LocalView.current
    return remember(view) { IosHaptics(view) }
}
