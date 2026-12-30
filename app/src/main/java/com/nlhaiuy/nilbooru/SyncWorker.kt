package com.nlhaiuy.nilbooru

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.util.concurrent.TimeUnit

/**
 * 账号同步补推（官方 WorkManager 接法）：保存搜索/黑名单推失败留
 * pending/dirty 后排唯一后台任务，联网约束（CONNECTED）才跑，
 * 失败指数退避重试（30 秒起，WorkManager 官方 backoff），进程被杀/
 * 重启后任务仍在。成功且无待补推才算完成；未登录直接成功结束
 * （pending 留本地，登录后同步再推）。
 */
class SyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        val name = prefs.loginName
        val key = prefs.apiKey
        if (name == null || key == null) return Result.success()
        // 凭据每次现读 Prefs：worker 跑动中换账号时同步守卫能发现，
        // 不拿启动时快照把旧账号数据串写下去
        val repository = DataRepository(
            applicationContext,
            CoroutineScope(Dispatchers.IO),
        ) {
            val currentName = prefs.loginName
            val currentKey = prefs.apiKey
            if (currentName != null && currentKey != null) {
                currentName to currentKey
            } else {
                null
            }
        }
        repository.importLegacy(prefs.blacklistTags, prefs.savedSearches, prefs.savedSearchSeen)
        val ok = repository.syncAccount()
        return if (ok) Result.success() else Result.retry()
    }
}

object SyncWork {
    private const val UNIQUE_NAME = "account-sync"

    /** 排补推任务：唯一任务 KEEP，已有待跑/在跑的不重复排。 */
    fun enqueue(context: Context) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.KEEP, request)
    }
}
