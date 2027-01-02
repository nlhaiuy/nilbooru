package com.nlhaiuy.nilbooru

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 第9批小项清理：通知 ID 分配计数器 + Shizuku 安装结果判断。 */
class SmallItemsTest {

    @Test
    fun nextNotifyIdStartsAt10000AndIncrements() {
        assertEquals(10_000, nextNotifyId(0))
        assertEquals(10_000, nextNotifyId(9_999))
        assertEquals(10_001, nextNotifyId(10_000))
        assertEquals(20_000, nextNotifyId(19_999))
    }

    @Test
    fun nextNotifyIdWrapsAtIntMax() {
        assertEquals(10_000, nextNotifyId(Int.MAX_VALUE))
        assertEquals(Int.MAX_VALUE, nextNotifyId(Int.MAX_VALUE - 1))
    }

    @Test
    fun feedScrollKeySeparatesRootAndSearchSameQuery() {
        val root = feedScrollKey(HomeTab.GALLERY, FeedQuery("rating:g", "", isSearch = false))
        val search = feedScrollKey(HomeTab.GALLERY, FeedQuery("rating:g", "rating:g", isSearch = true))
        assertNotEquals(root, search)
    }

    @Test
    fun shizukuInstallSucceededRequiresExitZeroAndSuccessLine() {
        assertTrue(shizukuInstallSucceeded("exit=0 Success"))
        assertTrue(shizukuInstallSucceeded("exit=0 Success\n"))
        assertFalse(shizukuInstallSucceeded("exit=1 Failure [INSTALL_FAILED_ABORTED]"))
        // 失败文本里带 Success 字样不能误判（旧 contains 判断的坑）
        assertFalse(shizukuInstallSucceeded("exit=1 Failure: Success check failed"))
        assertFalse(shizukuInstallSucceeded("exit=0 Failure [INSTALL_FAILED_VERSION_DOWNGRADE]"))
        assertFalse(shizukuInstallSucceeded("Success"))
        assertFalse(shizukuInstallSucceeded(""))
    }
}
