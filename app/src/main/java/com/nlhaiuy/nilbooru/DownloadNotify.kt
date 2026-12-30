package com.nlhaiuy.nilbooru

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * 下载系统通知（更新 APK 与原图下载共用）：进度条 + 已下载/总大小，
 * 完成/失败更新同一条。Android 13+ 无 POST_NOTIFICATIONS 权限时静默跳过，
 * 应用内横幅/提示照常；权限在开始下载时请求，不在启动时打扰。
 */
object DownloadNotify {
    const val UPDATE_ID = 4101

    fun originalId(postId: Long): Int = 4200 + (postId % 10_000).toInt()

    fun requestPermission(activity: Activity) {
        if (Build.VERSION.SDK_INT < 33) return
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) return
        ActivityCompat.requestPermissions(
            activity,
            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
            4100,
        )
    }

    private fun manager(context: Context): NotificationManagerCompat? {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return null
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "下载", NotificationManager.IMPORTANCE_LOW),
            )
        }
        return NotificationManagerCompat.from(context)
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

    fun progress(context: Context, id: Int, title: String, done: Long, total: Long) {
        val nm = manager(context) ?: return
        val text = if (total > 0) {
            "${formatBytes(done)} / ${formatBytes(total)}"
        } else {
            formatBytes(done)
        }
        val notification = builder(context, title)
            .setContentText(text)
            .setOngoing(true)
            .setProgress(
                if (total > 0) 100 else 0,
                if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0,
                total <= 0,
            )
            .build()
        runCatching { nm.notify(id, notification) }
    }

    fun done(context: Context, id: Int, title: String, text: String) {
        finish(context, id, title, text, android.R.drawable.stat_sys_download_done)
    }

    fun failed(context: Context, id: Int, title: String, text: String) {
        finish(context, id, title, text, android.R.drawable.stat_notify_error)
    }

    private fun finish(context: Context, id: Int, title: String, text: String, icon: Int) {
        val nm = manager(context) ?: return
        val notification = builder(context, title)
            .setSmallIcon(icon)
            .setContentText(text)
            .setOngoing(false)
            .setAutoCancel(true)
            .setProgress(0, 0, false)
            .build()
        runCatching { nm.notify(id, notification) }
    }

    private const val CHANNEL_ID = "downloads"
}
