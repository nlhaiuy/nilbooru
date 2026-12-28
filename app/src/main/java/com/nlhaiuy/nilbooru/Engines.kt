package com.nlhaiuy.nilbooru

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import com.github.panpf.zoomimage.CoilZoomAsyncImage
import java.io.File
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage

enum class Engine(val label: String, val version: String) {
    TELEPHOTO("Telephoto", "0.19.0"),
    ZOOMIMAGE("ZoomImage", "1.7.0"),
}

data class TestImage(val asset: String, val label: String, val width: Int, val height: Int)

val TEST_IMAGES = listOf(
    TestImage("huge.jpg", "超大图 8000x12000", 8000, 12000),
    TestImage("long.jpg", "长图 3000x12000", 3000, 12000),
    TestImage("normal.jpg", "普通图 2400x3200", 2400, 3200),
)

/**
 * 两家都用各自官方的 Coil3 接法、默认缩放参数，ContentScale.Fit、本地 File 模型。
 * modifier 由调用方传入：共享转场版把 sharedBounds 挂在这里（引擎外层），
 * 引擎内部不做任何特殊接法——这正是本轮要测的裸套官方修饰符形态。
 */
@Composable
fun EngineImage(
    engine: Engine,
    file: File,
    pageKey: Any,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    key(engine, pageKey, file.absolutePath) {
        when (engine) {
            Engine.TELEPHOTO -> ZoomableAsyncImage(
                model = file,
                contentDescription = null,
                modifier = modifier,
                contentScale = ContentScale.Fit,
            )
            Engine.ZOOMIMAGE -> CoilZoomAsyncImage(
                model = file,
                contentDescription = null,
                modifier = modifier,
                contentScale = ContentScale.Fit,
            )
        }
    }
}
