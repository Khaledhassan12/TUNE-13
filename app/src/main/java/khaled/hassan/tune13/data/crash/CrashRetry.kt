package khaled.hassan.tune13.data.crash

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager

/**
 * One more try at the reports that are waiting, when there is a network.
 *
 * Without this the only moment a report is retried is the next time the app
 * starts, and a phone that stays up for a week carries a week of reports it
 * could have sent. The work is asked for by name and never duplicated: a second
 * request while one is already waiting or running is ignored, so a report that
 * keeps failing cannot queue a hundred attempts behind itself.
 */
internal object CrashRetry {

    private const val WORK = "crash-reports-retry"

    fun schedule(context: Context) {
        runCatching {
            val request = OneTimeWorkRequestBuilder<CrashRetryWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(WORK, ExistingWorkPolicy.KEEP, request)
        }
    }
}

/** The worker itself: it exists only to run [CrashReporter.sendPendingNow]. */
internal class CrashRetryWorker(
    appContext: Context,
    params: androidx.work.WorkerParameters,
) : androidx.work.Worker(appContext, params) {

    override fun doWork(): Result {
        CrashReporter.sendPendingNow(applicationContext)
        return Result.success()
    }
}
