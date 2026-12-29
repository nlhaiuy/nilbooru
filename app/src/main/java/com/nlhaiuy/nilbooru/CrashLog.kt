package com.nlhaiuy.nilbooru

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 崩溃日志：全局未捕获异常落盘到私有目录，保留最近 10 条。
 * 启动时若有未查看的崩溃，首屏弹窗（闪退时进不了设置页）；
 * 设置页入口保留。写盘失败不掩盖原崩溃（链回默认 handler）。
 */
object CrashLog {
    private const val MAX_FILES = 10
    private const val SEEN_FILE = "seen.txt"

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

    private fun write(context: Context, thread: Thread, error: Throwable) {
        val now = Date()
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(now)
        val fileStamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(now)
        val version = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "${info.versionName} (${info.longVersionCode})"
        }.getOrDefault("unknown")
        val stack = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val text = buildString {
            appendLine("time: $stamp")
            appendLine("version: $version")
            appendLine("device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("thread: ${thread.name}")
            appendLine()
            append(stack)
        }
        File(dir(context), "crash-$fileStamp.txt").writeText(text)
        prune(context)
    }

    private fun prune(context: Context) {
        val files = dir(context).listFiles()
            ?.filter { it.name.startsWith("crash-") }
            ?.sortedByDescending { it.name } ?: return
        files.drop(MAX_FILES).forEach { it.delete() }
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

    fun clear(context: Context) {
        dir(context).listFiles()?.forEach { it.delete() }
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
        ).joinToString("\n")
        return Report(latest.name, summary, text)
    }

    /** 标记已查看到该条为止，之后启动不再弹（更新的崩溃仍会弹）。 */
    fun markSeen(context: Context, fileName: String) {
        runCatching { File(dir(context), SEEN_FILE).writeText(fileName) }
    }
}
