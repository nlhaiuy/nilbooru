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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.TimeUnit

/**
 * 账号同步补推（官方 WorkManager 接法）：保存搜索/黑名单推失败留
 * pending/dirty 后排唯一后台任务，联网约束（CONNECTED）才跑，
 * 进程被杀/重启后任务仍在。结果分类（官方语义）：成功 success()；
 * 可重试失败（网络 IO、HTTP 429/408/5xx）retry() 指数退避（30 秒起）；
 * 不可重试失败（401 等其余 4xx、账号切换）failure() 直接结束，
 * 不无限重试——pending 留本地，界面横幅可见，重新登录/手动同步再推。
 * 未登录直接成功结束（pending 留本地，登录后同步再推）。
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
        // 不拿启动时快照把旧账号数据串写下去。Repository 的后台
        // scope 用本 worker 的结构化 coroutineScope（旧版裸
        // CoroutineScope(Dispatchers.IO) 无归属、worker 结束后
        // 子任务仍可能跑）；coroutineScope 等子任务收尾才返回，
        // 取消随 worker 一起传播。
        return coroutineScope {
            val repository = DataRepository(applicationContext, this) {
                val currentName = prefs.loginName
                val currentKey = prefs.apiKey
                if (currentName != null && currentKey != null) {
                    currentName to currentKey
                } else {
                    null
                }
            }
            try {
                repository.importLegacy(applicationContext)
                when (repository.syncAccount()) {
                    SyncOutcome.Success -> Result.success()
                    is SyncOutcome.Retryable -> Result.retry()
                    is SyncOutcome.Permanent -> Result.failure()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // importLegacy 等同步外异常同分类：可重试才 retry
                if (syncErrorIsRetryable(e)) Result.retry() else Result.failure()
            }
        }
    }
}

object SyncWork {
    private const val UNIQUE_NAME = "account-sync"

    /**
     * 排补推任务：唯一任务 APPEND_OR_REPLACE（官方语义）——已有任务
     * 在跑/待跑时新任务排在其后，不丢运行期间新增的 pending；
     * 已有任务失败/取消时新任务替换之。调用方只在新 pending 产生
     * 或同步可重试失败时排，不对每次 pending 数变化重复排。
     */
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
            .enqueueUniqueWork(
                UNIQUE_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request,
            )
    }
}
