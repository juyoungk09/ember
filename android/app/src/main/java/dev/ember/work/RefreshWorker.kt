package dev.ember.work

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.ember.container
import dev.ember.data.RefreshResult
import dev.ember.widget.EmberWidget
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

/** 서버 하나([KEY_SERVER_ID]) 또는 모든 서버를 갱신하고 위젯을 다시 그린다. */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = applicationContext.container.repository
        val id = inputData.getString(KEY_SERVER_ID)
        val results = if (id != null) listOf(repo.refresh(id)) else repo.refreshAll()
        EmberWidget().updateAll(applicationContext)

        val unreachable = results.any { it == RefreshResult.Unreachable }
        return if (unreachable && runAttemptCount < MAX_RETRIES) Result.retry() else Result.success()
    }

    companion object {
        const val KEY_SERVER_ID = "server_id"
        private const val MAX_RETRIES = 3
    }
}

object RefreshScheduler {
    private const val PERIODIC = "ember-refresh-periodic"
    private const val NOW_PREFIX = "ember-refresh-now-"

    private fun nowName(serverId: String?) = NOW_PREFIX + (serverId ?: "all")

    private val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    /** 모든 서버 주기 갱신 (최소 15분). replace=true면 주기를 바꿀 때 기존 작업을 갱신한다. */
    fun schedulePeriodic(context: Context, minutes: Int, replace: Boolean) {
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(minutes.coerceAtLeast(15).toLong(), TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC,
            if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    /** 새로고침 버튼. serverId가 null이면 모든 서버. 같은 작업이 진행 중이면 무시한다 (KEEP). */
    fun refreshNow(context: Context, serverId: String? = null) {
        val builder = OneTimeWorkRequestBuilder<RefreshWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
        if (serverId != null) builder.setInputData(workDataOf(RefreshWorker.KEY_SERVER_ID to serverId))
        WorkManager.getInstance(context).enqueueUniqueWork(nowName(serverId), ExistingWorkPolicy.KEEP, builder.build())
    }

    /** 이 서버(또는 전체) 새로고침이 진행 중인지. */
    fun refreshingFlow(context: Context, serverId: String?): Flow<Boolean> {
        val names = listOfNotNull(serverId?.let(::nowName), nowName(null))
        return WorkManager.getInstance(context)
            .getWorkInfosFlow(WorkQuery.fromUniqueWorkNames(names))
            .map { infos -> infos.any { it.state == WorkInfo.State.RUNNING } }
    }
}
