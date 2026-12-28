package com.nlhaiuy.nilbooru

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { App(this) }
    }
}

private sealed interface Screen {
    data object Home : Screen
    data class Manual(val engine: Engine) : Screen
    data class ManualShared(val engine: Engine) : Screen
    data object Bench : Screen
    data object SharedBench : Screen
    data object Results : Screen
    data object SharedResults : Screen
}

@Composable
private fun App(activity: Activity) {
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var files by remember { mutableStateOf<List<File>?>(null) }
    var results by remember { mutableStateOf<List<BenchResult>>(emptyList()) }
    var sharedResults by remember { mutableStateOf<List<SharedResult>>(emptyList()) }
    var sharedSelfCheck by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val updater = remember { UpdateController(activity, scope) { screen == Screen.Home } }

    LaunchedEffect(Unit) { updater.autoCheck() }

    LaunchedEffect(Unit) {
        files = withContext(Dispatchers.IO) {
            TEST_IMAGES.map { image ->
                val out = File(activity.filesDir, image.asset)
                if (!out.exists() || out.length() == 0L) {
                    activity.assets.open(image.asset).use { input ->
                        out.outputStream().use { input.copyTo(it) }
                    }
                }
                out
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val readyFiles = files
        if (readyFiles == null) {
            BasicText(
                "准备测试图…",
                style = TextStyle(color = Color.White, fontSize = 18.sp),
                modifier = Modifier.align(Alignment.Center),
            )
            return@Box
        }
        when (val s = screen) {
            Screen.Home -> HomeScreen(
                updater = updater,
                hasResults = results.isNotEmpty() || sharedResults.isNotEmpty(),
                onBench = { screen = Screen.Bench },
                onSharedBench = { screen = Screen.SharedBench },
                onManual = { screen = Screen.Manual(it) },
                onManualShared = { screen = Screen.ManualShared(it) },
                onResults = {
                    screen = if (sharedResults.isNotEmpty()) Screen.SharedResults else Screen.Results
                },
            )
            is Screen.Manual -> ManualScreen(
                engine = s.engine,
                files = readyFiles,
                onBack = { screen = Screen.Home },
            )
            Screen.Bench -> BenchScreen(
                activity = activity,
                files = readyFiles,
                onDone = {
                    results = it
                    screen = Screen.Results
                },
                onCancel = { screen = Screen.Home },
            )
            is Screen.ManualShared -> ManualSharedScreen(
                engine = s.engine,
                files = readyFiles,
                onBack = { screen = Screen.Home },
            )
            Screen.SharedBench -> SharedBenchScreen(
                activity = activity,
                files = readyFiles,
                onDone = { list, check ->
                    sharedResults = list
                    sharedSelfCheck = check
                    screen = Screen.SharedResults
                },
                onCancel = { screen = Screen.Home },
            )
            Screen.SharedResults -> SharedResultsScreen(
                activity = activity,
                results = sharedResults,
                selfCheck = sharedSelfCheck,
                onBack = { screen = Screen.Home },
            )
            Screen.Results -> ResultsScreen(
                activity = activity,
                results = results,
                onBack = { screen = Screen.Home },
            )
        }
    }
}

@Composable
private fun HomeScreen(
    updater: UpdateController,
    hasResults: Boolean,
    onBench: () -> Unit,
    onSharedBench: () -> Unit,
    onManual: (Engine) -> Unit,
    onManualShared: (Engine) -> Unit,
    onResults: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
    ) {
        Spacer(Modifier.height(32.dp))
        BasicText(
            "图片查看器对比原型",
            style = TextStyle(color = Color.White, fontSize = 26.sp),
        )
        Spacer(Modifier.height(8.dp))
        BasicText(
            "Telephoto 0.19.0 / ZoomImage 1.7.0（Landscapist 已淘汰）\n" +
                "本轮：网格缩略图→全屏共享元素转场自动对比（打开/放大关闭/翻页关闭/快速重开）。\n" +
                "自动对比约 3 分钟，期间请保持应用在前台、不要碰屏幕。",
            style = TextStyle(color = Color(0xFFBBBBBB), fontSize = 15.sp, lineHeight = 22.sp),
        )
        Spacer(Modifier.height(20.dp))
        BasicText(
            "当前版本 ${updater.versionName}（compare-${updater.versionCode}）\n${updater.status}",
            style = TextStyle(color = Color(0xFFBBBBBB), fontSize = 14.sp, lineHeight = 20.sp),
        )
        Spacer(Modifier.height(10.dp))
        BigButton(
            if (updater.updateAvailable) "下载并安装新版（Shizuku 静默）" else "检查更新",
            Color(0xFF2A2A2A),
        ) { if (updater.updateAvailable) updater.updateNow() else updater.checkNow() }
        Spacer(Modifier.height(28.dp))
        BigButton("开始共享转场自动对比", Color(0xFF1565D8)) { onSharedBench() }
        Spacer(Modifier.height(10.dp))
        BigButton("开始上一轮引擎自动对比", Color(0xFF2A2A2A)) { onBench() }
        Spacer(Modifier.height(28.dp))
        BasicText(
            "手动模式·共享转场（点缩略图打开，判转场手感）",
            style = TextStyle(color = Color.White, fontSize = 16.sp),
        )
        Spacer(Modifier.height(12.dp))
        for (engine in Engine.entries) {
            BigButton("${engine.label} ${engine.version} 共享转场", Color(0xFF2A2A2A)) { onManualShared(engine) }
            Spacer(Modifier.height(10.dp))
        }
        Spacer(Modifier.height(18.dp))
        BasicText(
            "手动模式·纯查看器（判手感：捏合、平移、双击、翻页）",
            style = TextStyle(color = Color.White, fontSize = 16.sp),
        )
        Spacer(Modifier.height(12.dp))
        for (engine in Engine.entries) {
            BigButton("${engine.label} ${engine.version}", Color(0xFF2A2A2A)) { onManual(engine) }
            Spacer(Modifier.height(10.dp))
        }
        if (hasResults) {
            Spacer(Modifier.height(18.dp))
            BigButton("查看上次结果", Color(0xFF2A2A2A)) { onResults() }
        }
    }
}

@Composable
private fun BigButton(text: String, bg: Color, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(bg)
            .clickable { onClick() }.padding(vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text, style = TextStyle(color = Color.White, fontSize = 17.sp))
    }
}

@Composable
private fun ManualScreen(engine: Engine, files: List<File>, onBack: () -> Unit) {
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { files.size })
    Box(Modifier.fillMaxSize().background(VIEWER_BACKGROUND)) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            EngineImage(engine, files[page], page)
        }
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .background(Color(0x99000000)).padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            BasicText(
                "‹ 返回   ${engine.label} ${engine.version}   ${pagerState.currentPage + 1}/${files.size} ${TEST_IMAGES[pagerState.currentPage].label}",
                style = TextStyle(color = Color.White, fontSize = 15.sp),
                modifier = Modifier.clickable { onBack() }.padding(6.dp),
            )
        }
    }
}

private data class BenchTask(val engine: Engine, val imageIndex: Int, val round: Int)

@Composable
private fun BenchScreen(
    activity: Activity,
    files: List<File>,
    onDone: (List<BenchResult>) -> Unit,
    onCancel: () -> Unit,
) {
    val tasks = remember {
        buildList {
            for (round in 1..3) {
                // 每轮轮换引擎顺序，摊薄发热/顺序偏差
                val engines = Engine.entries.drop(round - 1) + Engine.entries.take(round - 1)
                for (imageIndex in TEST_IMAGES.indices) {
                    for (engine in engines) {
                        add(BenchTask(engine, imageIndex, round))
                    }
                }
            }
        }
    }
    var taskIndex by remember { mutableStateOf(0) }
    var phase by remember { mutableStateOf("准备") }
    val results = remember { mutableListOf<BenchResult>() }
    val task = tasks.getOrNull(taskIndex)

    LaunchedEffect(Unit) {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    if (task == null) {
        LaunchedEffect(Unit) {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDone(results.toList())
        }
        return
    }

    Box(Modifier.fillMaxSize().background(VIEWER_BACKGROUND)) {
        key(task.engine, task.imageIndex, task.round) {
            BenchViewer(
                activity = activity,
                task = task,
                files = files,
                onPhase = { phase = it },
                onResult = { result ->
                    results.add(result)
                    taskIndex++
                },
            )
        }
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .background(Color(0xCC000000)).padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Column {
                BasicText(
                    "自动对比 ${taskIndex + 1}/${tasks.size} · 第${task.round}轮 · " +
                        "${task.engine.label} · ${TEST_IMAGES[task.imageIndex].label} · $phase",
                    style = TextStyle(color = Color.White, fontSize = 14.sp),
                )
                BasicText(
                    "请勿触摸屏幕（点此取消）",
                    style = TextStyle(color = Color(0xFFAAAAAA), fontSize = 13.sp),
                    modifier = Modifier.clickable {
                        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        onCancel()
                    }.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun BenchViewer(
    activity: Activity,
    task: BenchTask,
    files: List<File>,
    onPhase: (String) -> Unit,
    onResult: (BenchResult) -> Unit,
) {
    val pagerState = rememberPagerState(
        initialPage = task.imageIndex,
        pageCount = { files.size },
    )
    HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
        EngineImage(task.engine, files[page], "${task.round}-$page")
    }

    LaunchedEffect(task) {
        val image = TEST_IMAGES[task.imageIndex]
        val cold = task.round == 1
        if (cold) {
            // 冷轮：清 Coil 内存缓存（本地文件不走磁盘缓存；Landscapist 自有缓存清不到，见结果说明）
            runCatching { SingletonImageLoader.get(activity).memoryCache?.clear() }
        }
        val decor = activity.window.decorView
        val cx = decor.width / 2f
        val cy = decor.height / 2f
        val baseline = pssMb()
        var peak = baseline
        val sampler = FrameSampler()
        sampler.start()
        val memJob = async(Dispatchers.Default) {
            while (true) {
                val v = pssMb()
                if (v > peak) peak = v
                delay(100)
            }
        }
        try {
            onPhase("等首帧")
            val t0 = nowMs()
            var firstFrameMs = -1L
            val deadline = t0 + 20_000
            while (nowMs() < deadline) {
                val s = captureSharpness(activity)
                if (s.sharpness > 5.0) { // 白底下亮度不判空，均匀空白锐度≈0，只看锐度
                    firstFrameMs = s.atMs - t0
                    break
                }
                delay(80)
            }
            delay(400)
            val fitSharp = captureSharpness(activity).sharpness

            onPhase("捏合到2倍")
            val pinchStart = nowMs()
            injectPinch(activity, cx, cy, fromSep = 220f, toSep = 440f)
            val pinchEnd = nowMs()
            onPhase("等2倍变清晰")
            val (sharp2Ms, sharpness2) = waitSharpPlateau(activity, pinchEnd)

            onPhase("捏合到4倍")
            val pinch2Start = nowMs()
            injectPinch(activity, cx, cy, fromSep = 220f, toSep = 440f)
            val pinch2End = nowMs()
            onPhase("等4倍变清晰")
            val (sharp4Ms, sharpness4) = waitSharpPlateau(activity, pinch2End)

            onPhase("平移")
            val panStart = nowMs()
            injectDrag(activity, cx, cy, cx - 380f, cy - 280f, durationMs = 800)
            val panEnd = nowMs()
            delay(300)

            onPhase("双击还原")
            injectDoubleTap(activity, cx, cy)
            delay(700)

            onPhase("翻页")
            val pageBefore = pagerState.currentPage
            val pagerStart = nowMs()
            if (pageBefore < files.size - 1) {
                injectDrag(activity, decor.width * 0.85f, cy, decor.width * 0.15f, cy, durationMs = 500)
            } else {
                injectDrag(activity, decor.width * 0.15f, cy, decor.width * 0.85f, cy, durationMs = 500)
            }
            val pagerEnd = nowMs()
            delay(800)
            val pagerMoved = pagerState.currentPage != pageBefore

            onResult(
                BenchResult(
                    engine = task.engine,
                    image = image,
                    round = task.round,
                    cold = cold,
                    firstFrameMs = firstFrameMs,
                    fitSharpness = fitSharp,
                    sharp2Ms = sharp2Ms,
                    sharpness2 = sharpness2,
                    sharp4Ms = sharp4Ms,
                    sharpness4 = sharpness4,
                    pinchFrames = sampler.stats(pinchStart, pinch2End),
                    panFrames = sampler.stats(panStart, panEnd),
                    pagerFrames = sampler.stats(pagerStart, pagerEnd),
                    pagerMoved = pagerMoved,
                    peakPssMb = peak,
                    baselinePssMb = baseline,
                ),
            )
        } finally {
            sampler.stop()
            memJob.cancel()
        }
    }
}

@Composable
private fun ResultsScreen(activity: Activity, results: List<BenchResult>, onBack: () -> Unit) {
    val context = LocalContext.current
    val decor = activity.window.decorView
    val header = remember {
        "nilbooru 查看器对比结果\n" +
            "设备: ${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "屏幕: ${decor.width}x${decor.height}px\n" +
            "说明: 本地合成图; 第1轮清Coil内存缓存记为冷; " +
            "捏合为程序注入同一序列(220->440px两次); 各引擎默认参数; 查看器背景白色."
    }
    val text = remember(results) { formatResults(results, header) }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Spacer(Modifier.height(16.dp))
        BigButton("复制全部结果（发回给 Muse）", Color(0xFF1565D8)) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("nilbooru-compare", text))
            Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
        }
        Spacer(Modifier.height(10.dp))
        BigButton("返回首页", Color(0xFF2A2A2A)) { onBack() }
        Spacer(Modifier.height(16.dp))
        Box(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            BasicText(
                text,
                style = TextStyle(
                    color = Color(0xFFDDDDDD),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    fontFamily = FontFamily.Monospace,
                ),
            )
        }
    }
}

@Composable
private fun SharedResultsScreen(
    activity: Activity,
    results: List<SharedResult>,
    selfCheck: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val decor = activity.window.decorView
    val header = remember {
        "nilbooru 共享元素转场对比结果\n" +
            "设备: ${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "屏幕: ${decor.width}x${decor.height}px\n" +
            "说明: compare-4 官方hero接法: sharedElement(只渲染目标一份)+两端Crop+非共享内容淡化, 查看器节点=fitted矩形, 时长分层: 主轴打开320/关闭260ms, 容器淡化打开300/关闭220ms, 次要控件进200延迟60/退140ms, 两引擎同结构; " +
            "路径=打开/放大2倍关闭/翻页后关闭/快速开-关-开, 程序注入, 每格3轮; 查看器背景白色.\n" +
            selfCheck
    }
    val text = remember(results) { formatSharedResults(results, header) }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Spacer(Modifier.height(16.dp))
        BigButton("复制全部结果（发回给 Muse）", Color(0xFF1565D8)) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("nilbooru-shared-compare", text))
            Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
        }
        Spacer(Modifier.height(10.dp))
        BigButton("返回首页", Color(0xFF2A2A2A)) { onBack() }
        Spacer(Modifier.height(16.dp))
        Box(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            BasicText(
                text,
                style = TextStyle(
                    color = Color(0xFFDDDDDD),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    fontFamily = FontFamily.Monospace,
                ),
            )
        }
    }
}
