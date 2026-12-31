package com.nlhaiuy.nilbooru

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.ActivityResultLauncher
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * 下载通知的构造（更新 APK 与原图下载共用）：进度条 + 已下载/总大小，
 * 完成/失败更新同一条。通知由 [DownloadWorker] 经 WorkManager
 * setForeground 持有/发出，进度通知带取消入口。
 * Android 13+ 无 POST_NOTIFICATIONS 权限时系统不显示通知，但前台服务照常运行，
 * 应用内横幅照常；权限在开始下载时请求，不在启动时打扰。
 */
object DownloadNotify {
    const val UPDATE_ID = 4101

    fun originalId(postId: Long): Int = 4200 + (postId % 10_000).toInt()

    /**
     * 通知权限走官方 ActivityResult API：MainActivity 在 onCreate
     * 注册 launcher 并交给这里，调用方只调 requestPermission(context)。
     * 未注册（异常路径）时静默跳过，下载照常、只是通知不显示。
     */
    var permissionLauncher: ActivityResultLauncher<String>? = null

    fun requestPermission(context: Context) {
        if (Build.VERSION.SDK_INT < 33) return
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        ) return
        permissionLauncher?.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "下载", NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    private fun builder(context: Context, title: String): NotificationCompat.Builder {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentIntent(pending)
            .setOnlyAlertOnce(true)
    }

    fun buildProgress(
        context: Context,
        title: String,
        done: Long,
        total: Long,
        cancelIntent: PendingIntent? = null,
    ): Notification {
        ensureChannel(context)
        val text = if (total > 0) {
            "${formatBytes(done)} / ${formatBytes(total)}"
        } else {
            formatBytes(done)
        }
        val builder = builder(context, title)
            .setContentText(text)
            .setOngoing(true)
            .setProgress(
                if (total > 0) 100 else 0,
                if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0,
                total <= 0,
            )
        if (cancelIntent != null) {
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "取消", cancelIntent)
        }
        return builder.build()
    }

    fun buildDone(context: Context, title: String, text: String): Notification =
        buildFinish(context, title, text, android.R.drawable.stat_sys_download_done)

    fun buildFailed(context: Context, title: String, text: String): Notification =
        buildFinish(context, title, text, android.R.drawable.stat_notify_error)

    private fun buildFinish(context: Context, title: String, text: String, icon: Int): Notification {
        ensureChannel(context)
        return builder(context, title)
            .setSmallIcon(icon)
            .setContentText(text)
            .setOngoing(false)
            .setAutoCancel(true)
            .setProgress(0, 0, false)
            .build()
    }

    private const val CHANNEL_ID = "downloads"
}
