package com.nlhaiuy.nilbooru

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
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

class UpdateController(
    private val activity: Activity,
    private val scope: CoroutineScope,
    private val canInstallNow: () -> Boolean,
) {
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
        val info = activity.packageManager.getPackageInfo(activity.packageName, 0)
        versionName = info.versionName ?: "?"
        versionCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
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
            val release = withContext(Dispatchers.IO) { fetchLatest() }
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
            DownloadNotify.requestPermission(activity)
            val apk = try {
                withContext(Dispatchers.IO) { download(release, showProgress = !manual) }
            } catch (e: Exception) {
                DownloadNotify.failed(
                    activity, DownloadNotify.UPDATE_ID,
                    "下载更新 ${release.tag}", "下载失败：${e.message ?: e.javaClass.simpleName}",
                )
                throw e
            }
            DownloadNotify.done(
                activity, DownloadNotify.UPDATE_ID,
                "下载更新 ${release.tag}", "已下载 ${formatBytes(apk.length())}，即将安装",
            )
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
    private fun fetchLatest(): ReleaseInfo {
        val apiError = try {
            return fetchLatestViaApi()
        } catch (e: Exception) {
            e
        }
        return try {
            fetchLatestViaRedirect()
        } catch (e: Exception) {
            throw IllegalStateException(
                "API: ${apiError.javaClass.simpleName} ${apiError.message}; " +
                    "重定向: ${e.javaClass.simpleName} ${e.message}",
            )
        }
    }

    private fun fetchLatestViaApi(): ReleaseInfo {
        val conn = URL("https://api.github.com/repos/nlhaiuy/nilbooru/releases/latest")
            .openConnection() as HttpURLConnection
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "nilbooru-updater")
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        if (conn.responseCode != 200) throw IllegalStateException("API HTTP ${conn.responseCode}")
        val body = conn.inputStream.bufferedReader().readText()
        val json = JSONObject(body)
        val tag = json.getString("tag_name")
        val number = parseReleaseNumber(tag)
            ?: throw IllegalStateException("无法解析版本标签 $tag")
        val assets = json.getJSONArray("assets")
        var fallback: ReleaseInfo? = null
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            val name = asset.getString("name")
            if (!name.endsWith(".apk")) continue
            val info = ReleaseInfo(
                tag = tag,
                number = number,
                apkUrl = asset.getString("browser_download_url"),
                apkSize = asset.optLong("size", -1),
            )
            if (name == "nilbooru.apk") return info
            if (fallback == null) fallback = info
        }
        return fallback ?: throw IllegalStateException("最新 Release 没有 APK")
    }

    private fun fetchLatestViaRedirect(): ReleaseInfo {
        val conn = URL("https://github.com/nlhaiuy/nilbooru/releases/latest")
            .openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = false
        conn.setRequestProperty("User-Agent", "nilbooru-updater")
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        val code = conn.responseCode
        val location = conn.getHeaderField("Location")
            ?: throw IllegalStateException("重定向 HTTP $code 无 Location")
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

    private suspend fun download(release: ReleaseInfo, showProgress: Boolean): File {
        val dir = File(activity.cacheDir, "updates").apply { mkdirs() }
        val out = File(dir, "nilbooru-${release.tag}.apk")
        if (out.exists() && release.apkSize > 0 && out.length() == release.apkSize) return out
        val tmp = File(dir, "download.tmp")
        val conn = URL(release.apkUrl).openConnection() as HttpURLConnection
        conn.setRequestProperty("User-Agent", "nilbooru-updater")
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.inputStream.use { input ->
            tmp.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var done = 0L
                var lastPct = -1
                var lastNotify = 0L
                DownloadNotify.progress(
                    activity, DownloadNotify.UPDATE_ID,
                    "下载更新 ${release.tag}", 0, release.apkSize,
                )
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    done += read
                    if (done - lastNotify >= 512 * 1024) {
                        lastNotify = done
                        DownloadNotify.progress(
                            activity, DownloadNotify.UPDATE_ID,
                            "下载更新 ${release.tag}", done, release.apkSize,
                        )
                    }
                    if (release.apkSize > 0) {
                        val pct = (done * 100 / release.apkSize).toInt()
                        if (pct != lastPct) {
                            lastPct = pct
                            withContext(Dispatchers.Main) {
                                status = "正在下载 ${release.tag}… $pct%" +
                                    "（${formatBytes(done)} / ${formatBytes(release.apkSize)}）"
                                if (showProgress) downloadProgress = pct / 100f
                            }
                        }
                    } else if (showProgress) {
                        val tenthMb = done / (1024 * 1024 / 10)
                        if (tenthMb != lastPct.toLong()) {
                            lastPct = tenthMb.toInt()
                            withContext(Dispatchers.Main) {
                                status = "正在下载 ${release.tag}… ${formatBytes(done)}"
                            }
                        }
                    }
                }
            }
        }
        if (release.apkSize > 0 && tmp.length() != release.apkSize) {
            throw IllegalStateException("下载不完整 ${tmp.length()}/${release.apkSize}")
        }
        out.delete()
        if (!tmp.renameTo(out)) throw IllegalStateException("下载文件落盘失败")
        return out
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
            ComponentName(activity.packageName, InstallUserService::class.java.name),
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
            ComponentName(activity.packageName, InstallUserService::class.java.name),
        )
            .daemon(false)
            .processNameSuffix("installer")
            .debuggable(false)
            .version(versionCode.toInt())
        runCatching { Shizuku.unbindUserService(args, connection, true) }
    }

    private fun installViaSystem(apk: File) {
        val uri: Uri = FileProvider.getUriForFile(
            activity,
            "${activity.packageName}.fileprovider",
            apk,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { activity.startActivity(intent) }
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
