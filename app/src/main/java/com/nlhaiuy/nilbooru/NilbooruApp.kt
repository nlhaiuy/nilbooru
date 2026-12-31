package com.nlhaiuy.nilbooru

import android.app.Application
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade

/**
 * Coil 单例：网络抓取走全应用共享 OkHttpClient（[Http.client]，
 * 与 API/Media3/下载同一连接池）+ GIF 解码。Telephoto 的
 * ZoomableAsyncImage 与普通 AsyncImage 共用这一份，缩略图与
 * 查看器占位因此同缓存键。
 *
 * 列表图关 crossfade：瀑布流快速滚动时交叉淡化只会闪烁/拖影，
 * 且共享转场要求首帧即真图；全局默认关闭，需要淡化的地方
 * （视频海报退场）用 Compose 动画单独做。
 */
class NilbooruApp : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        // 只装崩溃 handler（预计算头部信息后同步最小写盘）；
        // ApplicationExitInfo 补写 + 下载目录同步是 IO 重活，
        // 不在冷启动主线程做，由 MainActivity 在 IO 线程跑完
        // 再决定是否弹崩溃提示（见 CrashLog.checkPreviousExit）。
        CrashLog.install(this)
    }

    companion object {
        /**
         * 全应用唯一进程级 scope（SupervisorJob 隔离单个子任务
         * 失败）：只给无界面归属、生命周期=进程的 fire-and-forget
         * 写盘用（Prefs 异步落盘、崩溃日志补写）。界面/业务协程
         * 一律走 viewModelScope / rememberCoroutineScope /
         * Worker 的结构化 scope，不往这里塞。
         */
        val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    override fun newImageLoader(context: Context): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { Http.client }))
                // minSdk 31，AnimatedImageDecoder（API 28+）恒可用
                add(AnimatedImageDecoder.Factory())
            }
            .crossfade(false)
            .build()
}
