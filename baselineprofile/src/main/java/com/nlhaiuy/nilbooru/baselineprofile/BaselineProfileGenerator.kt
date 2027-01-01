package com.nlhaiuy.nilbooru.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import org.junit.Rule
import org.junit.Test

/**
 * 关键用户旅程（CUJ）：冷启动（Startup Profile）+ 瀑布流滚动。
 * 只做不依赖登录态/具体内容的通用手势：启动等首帧、上下滑动
 * 网格数次、切到收藏/设置再回图库（底栏坐标按屏幕比例点按，
 * 不绑死文案/无障碍树，界面改版时仍可生成；点不中只会少覆盖
 * 该页代码，不会生成错误 profile）。
 */
class BaselineProfileGenerator {

    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun startup() = baselineProfileRule.collect(
        packageName = PACKAGE_NAME,
        includeInStartupProfile = true,
    ) {
        startActivityAndWait()
        device.waitForIdle()
    }

    @Test
    fun feedScrollAndTabs() = baselineProfileRule.collect(
        packageName = PACKAGE_NAME,
    ) {
        startActivityAndWait()
        device.waitForIdle()
        val width = device.displayWidth
        val height = device.displayHeight
        // 瀑布流上下滑：覆盖网格组合/图片解码/滚动路径
        repeat(4) {
            device.swipe(width / 2, height * 3 / 4, width / 2, height / 4, 12)
            device.waitForIdle()
        }
        repeat(2) {
            device.swipe(width / 2, height / 4, width / 2, height * 3 / 4, 12)
            device.waitForIdle()
        }
        // 底栏三 tab 依次点按（图库/收藏/设置大致横向位置），再回图库
        val barY = height - height / 16
        device.click(width / 4, barY)
        device.waitForIdle()
        device.click(width / 2, barY)
        device.waitForIdle()
        device.click(width / 4, barY)
        device.waitForIdle()
    }

    private companion object {
        const val PACKAGE_NAME = "com.nlhaiuy.nilbooru"
    }
}
