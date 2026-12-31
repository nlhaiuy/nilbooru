package com.nlhaiuy.nilbooru

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.OutputStream

/**
 * MediaStore 写入唯一入口（崩溃日志 / 闪烁探针报告 / 原图下载
 * 共用一份样板）：分区存储 IS_PENDING 两段式——先以 pending
 * 插入、写完清 pending 发布，失败删半成品行，不留 0 字节残留
 * 给相册/文件管理器。minSdk 31，RELATIVE_PATH/IS_PENDING 恒可用。
 *
 * MIME 一律查官方 [MimeTypeMap]，不再手写扩展名对照表；查不到
 * 用 application/octet-stream（不猜类型）。集合（图片/视频/
 * 下载）按 MIME 大类选，不按扩展名名单选。
 */

/** 扩展名查 MIME（官方 MimeTypeMap）；查不到返回 octet-stream。 */
fun mimeTypeForExtension(ext: String): String =
    MimeTypeMap.getSingleton()
        .getMimeTypeFromExtension(ext.lowercase().trimStart('.'))
        ?: "application/octet-stream"

/**
 * 以 pending 方式在 [collection] 建文件并打开输出流，[write]
 * 写完后发布（IS_PENDING=0）；[write] 抛异常或流打开失败时
 * 删除半成品行并把异常原样抛出。返回已发布文件的 Uri。
 */
suspend fun writePendingMediaFile(
    context: Context,
    collection: Uri,
    relativePath: String,
    displayName: String,
    mimeType: String,
    write: suspend (OutputStream) -> Unit,
): Uri {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
        put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = resolver.insert(collection, values)
        ?: throw IllegalStateException("无法在 MediaStore 创建文件 $displayName")
    try {
        val out = resolver.openOutputStream(uri)
            ?: throw IllegalStateException("无法打开 MediaStore 文件写入 $displayName")
        out.use { write(it) }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
    } catch (e: Exception) {
        runCatching { resolver.delete(uri, null, null) }
        throw e
    }
    return uri
}

/** 文本写到系统下载目录（Download/<name>）；失败抛异常由调用方决定文案。 */
suspend fun writeTextToDownloads(context: Context, name: String, text: String) {
    writePendingMediaFile(
        context = context,
        collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI,
        relativePath = "Download",
        displayName = name,
        // .log 扩展名 MimeTypeMap 查不到，按文本声明（内容确为纯文本）
        mimeType = "text/plain",
    ) { out -> out.write(text.toByteArray()) }
}

/** 原图落点：图片 Pictures/nilbooru、视频 Movies/nilbooru、其余 Download/nilbooru。 */
fun mediaCollectionFor(mimeType: String): Pair<Uri, String> = when {
    mimeType.startsWith("video/") ->
        MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
            "Movies/nilbooru"
    mimeType.startsWith("image/") ->
        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
            "Pictures/nilbooru"
    else ->
        MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
            "Download/nilbooru"
}
