package com.nlhaiuy.nilbooru

import android.content.Context
import android.icu.number.Notation
import android.icu.number.LocalizedNumberFormatter
import android.icu.number.NumberFormatter
import android.text.format.DateUtils
import android.text.format.Formatter
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * 用户可见格式化统一走官方实现，不再手写单位换算/补零/固定图案：
 * - 字节：[Formatter.formatFileSize]（系统设置同款， locale 与
 *   单位进位由系统决定；旧手写版是 1024 进位 + 固定英文单位，
 *   显示数值会略有不同，声明）；
 * - 时长：[DateUtils.formatElapsedTime]（mm:ss，满 1 小时自动
 *   h:mm:ss；旧手写版分钟可超过 59）；
 * - 计数：ICU 紧凑数字格式（中文 locale 显示「1.2万」，英文
 *   显示 12K；旧手写版恒为 k/M）；
 * - 日期时间：java.time 本地化格式（MEDIUM 日期 + SHORT 时间，
 *   随系统 locale；旧手写版固定 yyyy-MM-dd HH:mm）。
 * 文件名时间戳与日志内时间戳是机器可读标识，不本地化，仍用
 * 固定图案（CrashLog/FlickerProbe，声明）。
 */

/** 字节数显示；负数表示大小未知（服务端未给），不冒充 0。 */
fun formatBytes(context: Context, bytes: Long): String =
    if (bytes < 0) "未知" else Formatter.formatFileSize(context, bytes)

/** 播放时长 mm:ss / h:mm:ss（官方 DateUtils）。 */
fun formatElapsed(ms: Long): String =
    DateUtils.formatElapsedTime((ms / 1000).coerceAtLeast(0))

// 格式化器按 locale 缓存复用（ICU NumberFormatter/DateTimeFormatter
// 均不可变线程安全），不在每次重组/调用时新建
private val countFormatters = mutableMapOf<Locale, LocalizedNumberFormatter>()
private fun countFormatter(locale: Locale): LocalizedNumberFormatter =
    synchronized(countFormatters) {
        countFormatters.getOrPut(locale) {
            NumberFormatter.withLocale(locale).notation(Notation.compactShort())
        }
    }

private val dateTimeFormatters = mutableMapOf<Locale, DateTimeFormatter>()
private fun dateTimeFormatter(locale: Locale): DateTimeFormatter =
    synchronized(dateTimeFormatters) {
        dateTimeFormatters.getOrPut(locale) {
            DateTimeFormatter
                .ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .withLocale(locale)
        }
    }

/** 帖子数等计数紧凑显示（ICU 官方紧凑格式，随 locale）。 */
fun formatCount(count: Long): String =
    countFormatter(Locale.getDefault()).format(count).toString()

fun formatCount(count: Int): String = formatCount(count.toLong())

/** 本地时区本地化日期时间（标签数据更新时间等）。 */
fun formatDateTime(
    epochMillis: Long,
    locale: Locale = Locale.getDefault(),
): String = dateTimeFormatter(locale)
    .withZone(ZoneId.systemDefault())
    .format(Instant.ofEpochMilli(epochMillis))

/**
 * 服务端时间（带偏移，如 2026-12-29T01:23:45.678+09:00）转
 * 本地时区本地化显示。解析失败原样返回（显示兜底，不冒充已转换）。
 */
fun formatCreatedAt(
    raw: String,
    locale: Locale = Locale.getDefault(),
): String = runCatching {
    OffsetDateTime.parse(raw)
        .atZoneSameInstant(ZoneId.systemDefault())
        .format(dateTimeFormatter(locale))
}.getOrDefault(raw)
