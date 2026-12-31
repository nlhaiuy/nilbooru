package com.nlhaiuy.nilbooru

import android.app.Activity
import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.IBinder
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.File
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Headers
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import rikka.shizuku.Shizuku

/** Shizuku UserService 进程（shell/root 身份）里跑 pm install，APK 经 fd 流式传入。 */
class InstallUserService : IInstallService.Stub() {
    override fun install(fd: ParcelFileDescriptor, size: Long): String {
        val process = ProcessBuilder("pm", "install", "-r", "-S", size.toString())
            .redirectErrorStream(true)
            .start()
        val writer = Thread {
            runCatching {
                ParcelFileDescriptor.AutoCloseInputStream(fd).use { input ->
                    process.outputStream.use { output -> input.copyTo(output) }
                }
            }
        }
        writer.start()
        val out = process.inputStream.bufferedReader().readText()
        val code = process.waitFor()
        writer.join(5_000)
        return "exit=$code $out".trim()
    }

    override fun destroy() {
        System.exit(0)
    }
}

private data class ReleaseInfo(val tag: String, val number: Int, val apkUrl: String, val apkSize: Long)

/**
 * GitHub releases/latest 响应 DTO（字段按旧 org.json 解析对照：
 * tag_name + assets[].name/browser_download_url/size，size 恒发
 * 故必填，缺失显式失败不再 optLong 给 -1 冒充大小未知）。
 */
@Serializable
internal data class GithubReleaseDto(
    @SerialName("tag_name") val tagName: String,
    val assets: List<AssetDto>,
) {
    @Serializable
    data class AssetDto(
        val name: String,
        @SerialName("browser_download_url") val browserDownloadUrl: String,
        val size: Long,
    )
}

/** GitHub API 声明式接口（Retrofit，共享 Http.client）。 */
internal interface GithubService {
    @Headers(
        "Accept: application/vnd.github+json",
        "User-Agent: nilbooru-updater",
    )
    @GET("repos/nlhaiuy/nilbooru/releases/latest")
    suspend fun latestRelease(
        @Header("If-None-Match") etag: String?,
    ): Response<GithubReleaseDto>
}

/** github.com 重定向探活：派生关重定向 client，只读 Location。 */
internal interface GithubRedirectService {
    @Headers("User-Agent: nilbooru-updater")
    @GET("nlhaiuy/nilbooru/releases/latest")
    suspend fun latestReleaseRedirect(): Response<ResponseBody>
}

/**
 * 更新检查缓存（Preferences DataStore）：旧 SharedPreferences
 * 「updater_cache」同名同类型 key 由官方迁移搬入并删旧文件。
 * etag/tag/url/size 类型化 key，304 时读缓存不重复下载响应体。
 */
private val Context.updaterDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "updater_cache",
    produceMigrations = { context ->
        listOf(SharedPreferencesMigration(context, "updater_cache"))
    },
)

private val KEY_ETAG = stringPreferencesKey("etag")
private val KEY_TAG = stringPreferencesKey("tag")
private val KEY_URL = stringPreferencesKey("url")
private val KEY_SIZE = longPreferencesKey("size")

/**
 * 更新控制器由 ViewModel 持有（配置变更不重建、状态不丢）：
 * 只持 applicationContext，Activity 仅弱引用（通知权限请求用），
 * 界面每次组合 attach 当前 Activity，不泄漏已销毁的 Activity。
 */
class UpdateController(
    context: Context,
    private val scope: CoroutineScope,
    private val canInstallNow: () -> Boolean,
) {
    private val appContext = context.applicationContext
    private var activityRef = java.lang.ref.WeakReference<Activity>(null)

    fun attachActivity(activity: Activity) {
        activityRef = java.lang.ref.WeakReference(activity)
    }
    val versionName: String
    val versionCode: Long

    var status by mutableStateOf("尚未检查更新")
        private set
    var busy by mutableStateOf(false)
        private set
    var updateAvailable by mutableStateOf(false)
        private set
    /** 自动更新局内通知的下载进度 0..1；null 不显示，-1 为大小未知。 */
    var downloadProgress by mutableStateOf<Float?>(null)
        private set

    private var latest: ReleaseInfo? = null
    private var downloaded: File? = null
    private var listenerAdded = false
    private var autoPending = false
    private var autoInstallAttemptedVersion = -1

    init {
        val info = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
        versionName = info.versionName ?: "?"
        versionCode = info.longVersionCode
    }

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
        val apk = downloaded
        if (apk == null) return@OnRequestPermissionResultListener
        scope.launch {
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                installViaShizuku(apk)
            } else {
                status = "Shizuku 未授权，改用系统安装器"
                installViaSystem(apk)
            }
        }
    }

    /** 冷启动与每次回到前台都调用，不节流；busy/autoPending 只防并发重复。 */
    fun autoCheck() {
        if (busy || autoPending) return
        autoPending = true
        if (!listenerAdded) {
            listenerAdded = true
            Shizuku.addRequestPermissionResultListener(permissionListener)
        }
        scope.launch {
            delay(800)
            autoPending = false
            check(manual = false)
        }
    }

    fun checkNow() {
        if (busy) return
        scope.launch { check(manual = true) }
    }

    /** 设置页按钮：有新版则下载并安装；已下载则直接安装。 */
    fun updateNow() {
        if (busy) return
        val apk = downloaded
        if (apk != null && apk.exists()) {
            scope.launch { install(apk) }
        } else {
            scope.launch { check(manual = true, forceInstall = true) }
        }
    }

    private suspend fun check(manual: Boolean, forceInstall: Boolean = false) {
        if (busy) return
        busy = true
        try {
            status = "正在检查更新…"
            val release = fetchLatest()
            latest = release
            if (release.number <= versionCode) {
                updateAvailable = false
                status = "已是最新版（${release.tag}）"
                return
            }
            updateAvailable = true
            // 同一版本自动安装只尝试一次：用户取消系统安装器后回前台不再反复弹
            if (!manual && release.number == autoInstallAttemptedVersion) {
                status = "发现新版 ${release.tag}，可在设置页手动更新"
                return
            }
            status = "发现新版 ${release.tag}，正在下载…"
            if (!manual) downloadProgress = if (release.apkSize > 0) 0f else -1f
            DownloadNotify.requestPermission(appContext)
            val apk = downloadViaService(release, showProgress = !manual)
            downloaded = apk
            if (!manual) downloadProgress = 1f
            // 自动更新只在不在查看器时执行，避免打断看图；在查看器就等退出查看器
            while (!canInstallNow()) {
                status = "新版 ${release.tag} 已下载，退出查看器后自动安装"
                delay(1_000)
            }
            if (!manual) autoInstallAttemptedVersion = release.number
            install(apk)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            status = "${if (manual || forceInstall) "检查" else "自动检查"}更新失败：${e.javaClass.simpleName} ${e.message}"
        } finally {
            busy = false
            if (downloadProgress != null) {
                scope.launch {
                    delay(3_000)
                    downloadProgress = null
                }
            }
        }
    }

    /**
     * 首选 api.github.com（有 asset 大小可做完整性校验）；失败回退 github.com
     * releases/latest 重定向解析 tag（api 域名国内常被墙/限流，github.com 相对可达），
     * asset 直链按固定命名构造，大小未知（-1）时下载跳过大小校验、保留 tmp+rename。
     * 两条都失败时把两个原因都带出来，不吞异常。
     */
    private suspend fun fetchLatest(): ReleaseInfo {
        val apiError = try {
            return fetchLatestViaApi()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e
        }
        return try {
            fetchLatestViaRedirect()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException(
                "API: ${apiError.javaClass.simpleName} ${apiError.message}; " +
                    "重定向: ${e.javaClass.simpleName} ${e.message}",
            )
        }
    }

    /**
     * GitHub API 条件请求：带上次 ETag，304 直接用缓存的 Release 信息，
     * 不重复下载响应体。检查频率规格不变（冷启动/回前台每次都查、
     * 不节流），只是每次多为一次 304 空响应。
     */
    private suspend fun fetchLatestViaApi(): ReleaseInfo {
        val cache = appContext.updaterDataStore.data.first()
        val service = retrofit("https://api.github.com/")
            .create(GithubService::class.java)
        val response = service.latestRelease(cache[KEY_ETAG])
        if (response.code() == 304) {
            val tag = cache[KEY_TAG]
            val url = cache[KEY_URL]
            val number = tag?.let { parseReleaseNumber(it) }
            if (tag != null && url != null && number != null) {
                return ReleaseInfo(tag, number, url, cache[KEY_SIZE] ?: -1)
            }
            throw IllegalStateException("API 304 但本地无缓存")
        }
        if (response.code() != 200) {
            response.errorBody()?.close()
            throw IllegalStateException("API HTTP ${response.code()}")
        }
        // converter 反序列化在 OkHttp 分发器线程，main-safe；
        // DTO 缺字段显式抛 SerializationException，由 fetchLatest
        // 捕获后回退重定向路径，两条原因都带出不吞
        val dto = response.body()
            ?: throw IllegalStateException("API 响应为空")
        val tag = dto.tagName
        val number = parseReleaseNumber(tag)
            ?: throw IllegalStateException("无法解析版本标签 $tag")
        var fallback: ReleaseInfo? = null
        for (asset in dto.assets) {
            if (!asset.name.endsWith(".apk")) continue
            val candidate = ReleaseInfo(
                tag = tag,
                number = number,
                apkUrl = asset.browserDownloadUrl,
                apkSize = asset.size,
            )
            if (asset.name == "nilbooru.apk") {
                cacheRelease(response.headers()["ETag"], candidate)
                return candidate
            }
            if (fallback == null) fallback = candidate
        }
        val info = fallback ?: throw IllegalStateException("最新 Release 没有 APK")
        cacheRelease(response.headers()["ETag"], info)
        return info
    }

    private suspend fun cacheRelease(etag: String?, info: ReleaseInfo) {
        appContext.updaterDataStore.edit { prefs ->
            if (etag == null) prefs.remove(KEY_ETAG) else prefs[KEY_ETAG] = etag
            prefs[KEY_TAG] = info.tag
            prefs[KEY_URL] = info.apkUrl
            prefs[KEY_SIZE] = info.apkSize
        }
    }

    private suspend fun fetchLatestViaRedirect(): ReleaseInfo {
        // 派生客户端只关重定向跟随，连接池/分发器与共享客户端同一份
        val noRedirect = Http.client.newBuilder().followRedirects(false).build()
        val service = retrofit("https://github.com/", noRedirect)
            .create(GithubRedirectService::class.java)
        val response = service.latestReleaseRedirect()
        response.body()?.close()
        response.errorBody()?.close()
        val location = response.headers()["Location"]
            ?: throw IllegalStateException("重定向 HTTP ${response.code()} 无 Location")
        val tag = location.substringAfter("/releases/tag/", "")
            .substringBefore('/').substringBefore('?')
        val number = parseReleaseNumber(tag)
            ?: throw IllegalStateException("无法解析版本标签 $tag（$location）")
        return ReleaseInfo(
            tag = tag,
            number = number,
            apkUrl = "https://github.com/nlhaiuy/nilbooru/releases/download/$tag/nilbooru.apk",
            apkSize = -1,
        )
    }

    /**
     * 下载交给前台服务（离开应用/划掉任务不中断），这里只观察状态更新横幅，
     * 等完成拿文件。同一版本重复触发由服务去重；已下载完整则服务直接返回。
     */
    private suspend fun downloadViaService(release: ReleaseInfo, showProgress: Boolean): File {
        val key = DownloadService.updateKey(release.tag)
        // 按本次 runId 等结果：旧完成态不冒充本次，进行中任务复用同一 runId
        val runId = DownloadService.startUpdate(appContext, release.tag, release.apkUrl, release.apkSize)
        val progressJob = scope.launch {
            DownloadTasks.states.collect { states ->
                val state = states[key] ?: return@collect
                if (state.runId != runId || state.finished) return@collect
                if (release.apkSize > 0) {
                    val pct = (state.doneBytes * 100 / release.apkSize).toInt().coerceIn(0, 100)
                    status = "正在下载 ${release.tag}… $pct%" +
                        "（${formatBytes(state.doneBytes)} / ${formatBytes(release.apkSize)}）"
                    if (showProgress) downloadProgress = pct / 100f
                } else if (showProgress) {
                    status = "正在下载 ${release.tag}… ${formatBytes(state.doneBytes)}"
                }
            }
        }
        try {
            val finished = DownloadTasks.awaitFinished(key, runId)
            if (!finished.success) {
                throw IllegalStateException(finished.message ?: "下载失败")
            }
            val path = finished.filePath ?: throw IllegalStateException("下载完成但文件路径缺失")
            return File(path)
        } finally {
            progressJob.cancel()
        }
    }

    private suspend fun install(apk: File) {
        val shizukuAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!shizukuAlive) {
            status = "Shizuku 未运行，改用系统安装器"
            installViaSystem(apk)
            return
        }
        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (granted) {
            installViaShizuku(apk)
        } else {
            status = "请在弹窗中授权 Shizuku（只需一次）"
            runCatching { Shizuku.requestPermission(REQUEST_CODE) }
                .onFailure {
                    status = "Shizuku 授权请求失败，改用系统安装器"
                    installViaSystem(apk)
                }
        }
    }

    private suspend fun installViaShizuku(apk: File) {
        status = "正在通过 Shizuku 静默安装…"
        try {
            val result = withContext(Dispatchers.IO) {
                val service = bindInstallService()
                val fd = ParcelFileDescriptor.open(apk, ParcelFileDescriptor.MODE_READ_ONLY)
                try {
                    service.install(fd, apk.length())
                } finally {
                    runCatching { fd.close() }
                    unbindInstallService()
                }
            }
            status = if (result.contains("Success")) {
                "安装成功，应用即将重启为新版"
            } else {
                "Shizuku 安装失败：$result，改用系统安装器"
            }
            if (!result.contains("Success")) installViaSystem(apk)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            status = "Shizuku 安装失败：${e.message}，改用系统安装器"
            installViaSystem(apk)
        }
    }

    private var serviceConnection: ServiceConnection? = null

    private suspend fun bindInstallService(): IInstallService {
        val args = Shizuku.UserServiceArgs(
            ComponentName(appContext.packageName, InstallUserService::class.java.name),
        )
            .daemon(false)
            .processNameSuffix("installer")
            .debuggable(false)
            .version(versionCode.toInt())
        return withTimeout(20_000) {
            suspendCancellableCoroutine { cont ->
                val connection = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                        if (binder != null && binder.pingBinder()) {
                            cont.resume(IInstallService.Stub.asInterface(binder))
                        } else if (!cont.isCompleted) {
                            cont.resumeWithException(IllegalStateException("UserService binder 无效"))
                        }
                    }

                    override fun onServiceDisconnected(name: ComponentName?) = Unit
                }
                serviceConnection = connection
                runCatching { Shizuku.bindUserService(args, connection) }
                    .onFailure { if (!cont.isCompleted) cont.resumeWithException(it) }
            }
        }
    }

    private fun unbindInstallService() {
        val connection = serviceConnection ?: return
        serviceConnection = null
        val args = Shizuku.UserServiceArgs(
            ComponentName(appContext.packageName, InstallUserService::class.java.name),
        )
            .daemon(false)
            .processNameSuffix("installer")
            .debuggable(false)
            .version(versionCode.toInt())
        runCatching { Shizuku.unbindUserService(args, connection, true) }
    }

    private fun installViaSystem(apk: File) {
        val uri: Uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            apk,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
            .onFailure { status = "无法打开系统安装器：${it.message}" }
    }

    private companion object {
        const val REQUEST_CODE = 1001
    }
}

/**
 * 解析 Release 标签编号：compare-N（对比原型期，compare-8 已装版只认这种，
 * 故 Danbooru 客户端继续用 compare-<N> 发版）与未来 vX.Y.N 都认，
 * 编号与 versionCode 同一序列比较。
 */
internal fun parseReleaseNumber(tag: String): Int? {
    if (tag.startsWith("compare-")) {
        return tag.removePrefix("compare-").toIntOrNull()
    }
    val match = Regex("""^v\d+\.\d+\.(\d+)$""").matchEntire(tag) ?: return null
    return match.groupValues[1].toIntOrNull()
}
