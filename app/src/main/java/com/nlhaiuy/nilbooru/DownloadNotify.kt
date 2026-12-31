package com.nlhaiuy.nilbooru

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat

/**
 * 下载通知的构造（更新 APK 与原图下载共用）：进度条 + 已下载/总大小，
 * 完成/失败更新同一条。通知由 [DownloadWorker] 经 WorkManager
 * setForeground 持有/发出，进度通知带取消入口。
 * Android 13+ 无 POST_NOTIFICATIONS 权限时系统不显示通知，但前台服务照常运行，
 * 应用内横幅照常；权限在开始下载时请求，不在启动时打扰。
 */
object DownloadNotify {
    // 通知 ID 不在此定值：每条下载任务入队时由 DownloadWork 从
    // 持久化计数器分配唯一 ID（旧版 originalId=4200+postId%10000，
    // postId 差 10000 的两条并发下载会互相覆盖通知，已删）。
    // 通知权限 launcher 不在此静态持有（旧版静态 var 持 Activity
    // 的 launcher，Activity 重建后指向已销毁实例）；改由根组合
    // rememberLauncherForActivityResult 注册、经 AppViewModel
    // 生命周期绑定的回调请求，见 MainActivity/AppViewModel。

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
            "${formatBytes(context, done)} / ${formatBytes(context, total)}"
        } else {
            formatBytes(context, done)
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
