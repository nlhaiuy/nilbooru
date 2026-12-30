package com.nlhaiuy.nilbooru

import android.app.Application
import android.content.Context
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
        CrashLog.install(this)
        CrashLog.checkPreviousExit(this)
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
