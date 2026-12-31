package com.nlhaiuy.nilbooru

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 崩溃日志：未捕获异常同步落盘到应用私有目录 + 系统下载目录
 * （Download/nilbooru-crash-<时间>.log，文件管理器可直接取，不依赖应用界面）。
 * 原生崩溃 Java handler 抓不到，启动时用 ApplicationExitInfo 兜底补写。
 * handler 在 Application.onCreate 最早安装；写盘失败不掩盖原崩溃。
 */
object CrashLog {
    private const val MAX_FILES = 10
    private const val SEEN_FILE = "seen.txt"
    private const val LAST_EXIT_FILE = "last-exit.txt"

    /** 一条崩溃：文件名（已查看标记用）、弹窗摘要、全文。 */
    data class Report(val fileName: String, val summary: String, val fullText: String)

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(appContext, thread, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun dir(context: Context): File =
        File(context.filesDir, "crash").apply { mkdirs() }

    private fun header(context: Context, date: Instant): String {
        val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US)
            .withZone(ZoneId.systemDefault()).format(date)
        val version = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "${info.versionName} (${info.longVersionCode})"
        }.getOrDefault("unknown")
        return buildString {
            appendLine("time: $stamp")
            appendLine("version: $version")
            appendLine("device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        }
    }

    /** 私有目录 + 下载目录双写；任一失败不影响另一份。 */
    private fun save(context: Context, date: Instant, text: String) {
        val fileStamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS", Locale.US)
            .withZone(ZoneId.systemDefault()).format(date)
        runCatching { File(dir(context), "crash-$fileStamp.txt").writeText(text) }
        runCatching { writeToDownloads(context, "nilbooru-crash-$fileStamp.log", text) }
        prune(context)
    }

    private fun writeToDownloads(context: Context, name: String, text: String) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, "Download")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
        resolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
    }

    private fun write(context: Context, thread: Thread, error: Throwable) {
        val now = Instant.now()
        val stack = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val text = header(context, now) + "thread: ${thread.name}\n\n" + stack
        save(context, now, text)
    }

    /**
     * 异常退出兜底补写：启动时查 ApplicationExitInfo 里上次处理
     * 之后全部的崩溃/原生崩溃/ANR 退出（多条逐条补，不只第一条），
     * Java handler 已覆盖的（同时间窗有日志）跳过。首次启用以
     * 安装时间为基线，不把安装前的历史退出算进来。
     */
    fun checkPreviousExit(context: Context) {
        runCatching {
            val manager = context.getSystemService(ActivityManager::class.java) ?: return
            val exits = manager.getHistoricalProcessExitReasons(context.packageName, 0, 20)
            val lastFile = File(dir(context), LAST_EXIT_FILE)
            val lastHandled = runCatching {
                lastFile.readText().trim().toLong()
            }.getOrNull() ?: run {
                val installedAt = runCatching {
                    context.packageManager
                        .getPackageInfo(context.packageName, 0).firstInstallTime
                }.getOrDefault(System.currentTimeMillis())
                lastFile.writeText(installedAt.toString())
                installedAt
            }
            val pending = exits.filter {
                (it.reason == ApplicationExitInfo.REASON_CRASH ||
                    it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                    it.reason == ApplicationExitInfo.REASON_ANR) &&
                    it.timestamp > lastHandled
            }.sortedBy { it.timestamp }
            if (pending.isEmpty()) return
            // 先推进水位再写：写盘失败也不在每次启动重复补同一批
            lastFile.writeText(pending.maxOf { it.timestamp }.toString())
            val javaLogTimes = dir(context).listFiles()
                ?.filter { it.name.startsWith("crash-") }
                ?.map { it.lastModified() } ?: emptyList()
            for (exit in pending) {
                val covered = javaLogTimes.any {
                    kotlin.math.abs(it - exit.timestamp) < 120_000
                }
                if (covered) continue
                val date = Instant.ofEpochMilli(exit.timestamp)
                val trace = runCatching {
                    exit.traceInputStream?.bufferedReader()?.readText()
                }.getOrNull()
                val reasonName = when (exit.reason) {
                    ApplicationExitInfo.REASON_ANR -> "ANR"
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
                    else -> "CRASH"
                }
                val text = header(context, date) + buildString {
                    appendLine("exit-reason: $reasonName (${exit.reason})")
                    appendLine("description: ${exit.description ?: ""}")
                    appendLine()
                    append(trace ?: "(no trace)")
                }
                save(context, date, text)
            }
        }
    }

    /** 私有目录与下载目录都只留最近 MAX_FILES 份。 */
    private fun prune(context: Context) {
        val files = dir(context).listFiles()
            ?.filter { it.name.startsWith("crash-") }
            ?.sortedByDescending { it.name } ?: return
        files.drop(MAX_FILES).forEach { it.delete() }
        pruneDownloads(context)
    }

    private fun downloadsEntries(context: Context): List<Pair<android.net.Uri, String>> {
        val resolver = context.contentResolver
        val entries = mutableListOf<Pair<android.net.Uri, String>>()
        resolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME),
            "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?",
            arrayOf("nilbooru-crash-%"),
            "${MediaStore.Downloads.DISPLAY_NAME} DESC",
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
            val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
            while (cursor.moveToNext()) {
                val uri = android.content.ContentUris.withAppendedId(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    cursor.getLong(idIndex),
                )
                entries += uri to cursor.getString(nameIndex)
            }
        }
        return entries
    }

    private fun pruneDownloads(context: Context) {
        runCatching {
            downloadsEntries(context)
                .sortedByDescending { it.second }
                .drop(MAX_FILES)
                .forEach { (uri, _) ->
                    runCatching { context.contentResolver.delete(uri, null, null) }
                }
        }
    }

    /** 最近崩溃全文（新到旧拼接），无则 null。 */
    fun latestText(context: Context): String? {
        val files = dir(context).listFiles()
            ?.filter { it.name.startsWith("crash-") }
            ?.sortedByDescending { it.name }
            ?: return null
        if (files.isEmpty()) return null
        return files.joinToString("\n\n===== =====\n\n") { it.readText() }
    }

    fun count(context: Context): Int =
        dir(context).listFiles()?.count { it.name.startsWith("crash-") } ?: 0

    /** 清空：私有目录与下载目录两份都删，不留下载目录残份。 */
    fun clear(context: Context) {
        dir(context).listFiles()
            ?.filter { it.name.startsWith("crash-") }
            ?.forEach { it.delete() }
        runCatching {
            downloadsEntries(context).forEach { (uri, _) ->
                runCatching { context.contentResolver.delete(uri, null, null) }
            }
        }
    }

    /**
     * 最新一条未查看的崩溃，无则 null。
     * 已查看标记存最新已查看文件名；比它新的崩溃才弹窗。
     */
    fun latestUnseen(context: Context): Report? {
        val latest = dir(context).listFiles()
            ?.filter { it.name.startsWith("crash-") }
            ?.maxByOrNull { it.name }
            ?: return null
        val seen = runCatching {
            File(dir(context), SEEN_FILE).readText().trim()
        }.getOrDefault("")
        if (latest.name <= seen) return null
        val text = runCatching { latest.readText() }.getOrDefault("")
        val lines = text.lineSequence().toList()
        val time = lines.firstOrNull { it.startsWith("time: ") }?.removePrefix("time: ")
        val version = lines.firstOrNull { it.startsWith("version: ") }?.removePrefix("version: ")
        // 堆栈首行即异常类型与消息（头部之后第一个非空行）
        val exception = lines.dropWhile { it.isNotBlank() }
            .firstOrNull { it.isNotBlank() }
        val summary = listOfNotNull(
            time?.let { "时间：$it" },
            version?.let { "版本：$it" },
            exception,
            "日志已存到下载目录（Download/nilbooru-crash-*.log）",
        ).joinToString("\n")
        return Report(latest.name, summary, text)
    }

    /** 标记已查看到该条为止，之后启动不再弹（更新的崩溃仍会弹）。 */
    fun markSeen(context: Context, fileName: String) {
        runCatching { File(dir(context), SEEN_FILE).writeText(fileName) }
    }
}
