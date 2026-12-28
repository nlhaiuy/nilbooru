package app.nilbooru.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import app.nilbooru.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val versionName: String,
    val runNumber: Int,
    val apkUrl: String,
    val apkSize: Long?,
)

object Updater {
    private const val LATEST_RELEASE =
        "https://api.github.com/repos/nlhaiuy/nilbooru/releases/latest"

    /** Tag scheme is v1.0.<run_number>; versionCode equals the run number. */
    fun parseRunNumber(tag: String): Int? {
        val match = Regex("""^v?1\.0\.(\d+)$""").matchEntire(tag.trim()) ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    fun parseLatestRelease(body: String): UpdateInfo? {
        val json = JSONObject(body)
        val tag = json.optString("tag_name")
        val run = parseRunNumber(tag) ?: return null
        val assets = json.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            if (asset.optString("name") == "nilbooru.apk") {
                val url = asset.optString("browser_download_url")
                if (url.isBlank()) return null
                return UpdateInfo(
                    versionName = "1.0.$run",
                    runNumber = run,
                    apkUrl = url,
                    apkSize = asset.optLong("size", -1L).takeIf { it > 0 },
                )
            }
        }
        return null
    }

    suspend fun check(): UpdateInfo? = withContext(Dispatchers.IO) {
        val connection = (URL(LATEST_RELEASE).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "nilbooru/${BuildConfig.VERSION_NAME} (Android)")
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        try {
            if (connection.responseCode !in 200..299) {
                throw IOException("检查更新失败（HTTP ${connection.responseCode}）")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val info = parseLatestRelease(body)
            if (info != null && info.runNumber > BuildConfig.VERSION_CODE) info else null
        } finally {
            connection.disconnect()
        }
    }

    suspend fun downloadAndInstall(context: Context, info: UpdateInfo) {
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val target = File(dir, "nilbooru-${info.versionName}.apk")
            val connection = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "nilbooru/${BuildConfig.VERSION_NAME} (Android)")
            }
            try {
                if (connection.responseCode !in 200..299) {
                    throw IOException("下载失败（HTTP ${connection.responseCode}）")
                }
                connection.inputStream.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            } finally {
                connection.disconnect()
            }
            if (info.apkSize != null && target.length() != info.apkSize) {
                target.delete()
                throw IOException("下载不完整，请重试")
            }
            target
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
