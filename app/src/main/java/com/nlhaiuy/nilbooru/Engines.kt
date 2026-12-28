package com.nlhaiuy.nilbooru

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import com.github.panpf.zoomimage.CoilZoomAsyncImage
import com.skydoves.landscapist.ImageOptions
import com.skydoves.landscapist.coil3.CoilImage
import com.skydoves.landscapist.components.rememberImageComponent
import com.skydoves.landscapist.zoomable.ZoomableConfig
import com.skydoves.landscapist.zoomable.ZoomablePlugin
import com.skydoves.landscapist.zoomable.rememberZoomableState
import java.io.File
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage

enum class Engine(val label: String, val version: String) {
    TELEPHOTO("Telephoto", "0.19.0"),
    ZOOMIMAGE("ZoomImage", "1.7.0"),
    LANDSCAPIST("Landscapist", "2.13.2"),
}

data class TestImage(val asset: String, val label: String, val width: Int, val height: Int)

val TEST_IMAGES = listOf(
    TestImage("huge.jpg", "超大图 8000x12000", 8000, 12000),
    TestImage("long.jpg", "长图 3000x12000", 3000, 12000),
    TestImage("normal.jpg", "普通图 2400x3200", 2400, 3200),
)

/**
 * 三家都用各自官方的 Coil3 接法、默认缩放参数（Landscapist 子采样默认关，
 * 按官方文档显式打开并把 maxZoom 提到 8 以便测到 4 倍，其余默认）。
 * 全部 ContentScale.Fit、本地 File 模型。
 */
@Composable
fun EngineImage(engine: Engine, file: File, pageKey: Any) {
    key(engine, pageKey, file.absolutePath) {
        when (engine) {
            Engine.TELEPHOTO -> ZoomableAsyncImage(
                model = file,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
            Engine.ZOOMIMAGE -> CoilZoomAsyncImage(
                model = file,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
            Engine.LANDSCAPIST -> {
                val state = rememberZoomableState(
                    config = ZoomableConfig(
                        maxZoom = 8f,
                        enableSubSampling = true,
                    ),
                )
                CoilImage(
                    imageModel = { file },
                    modifier = Modifier.fillMaxSize(),
                    imageOptions = ImageOptions(contentScale = ContentScale.Fit),
                    component = rememberImageComponent {
                        +ZoomablePlugin(state = state)
                    },
                )
            }
        }
    }
}
