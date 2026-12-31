package com.nlhaiuy.nilbooru

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * iOS 式触感：状态变化才给、跟画面对齐、不滥用（普通点按不震）。
 * 走 Compose 官方 LocalHapticFeedback + HapticFeedbackType
 * （第5批：不再直调 View.performHapticFeedback + 系统常量 +
 * 手写 API 级别降级；类型与 Android 14+ 触感常量一一对应，
 * 系统按设备能力与用户触感设置执行，旧设备自动降级）。
 * 语义映射与此前一致：刻度/开关/确认/失败/阈值，观感不变（声明）。
 */
class AppHaptics(private val haptic: HapticFeedback) {
    /** 选择刻度：tab/分段切换、拖动滑过每个选项 */
    fun tick() = haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)

    /** 开关拨动 */
    fun toggle(on: Boolean) = haptic.performHapticFeedback(
        if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff,
    )

    /** 成功确认：收藏成功 */
    fun confirm() = haptic.performHapticFeedback(HapticFeedbackType.Confirm)

    /** 失败：收藏操作失败 */
    fun reject() = haptic.performHapticFeedback(HapticFeedbackType.Reject)

    /** 手势越过阈值：下拉刷新拉到位 */
    fun threshold() =
        haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
}

@Composable
fun rememberHaptics(): AppHaptics {
    val haptic = LocalHapticFeedback.current
    return remember(haptic) { AppHaptics(haptic) }
}
