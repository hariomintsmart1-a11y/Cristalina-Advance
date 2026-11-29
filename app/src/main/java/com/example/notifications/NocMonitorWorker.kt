package com.example.notifications

import android.content.Context
import android.webkit.CookieManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.NocAlertItem
import com.example.data.NocPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.TimeUnit

class NocMonitorWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repo = NocPreferencesRepository(applicationContext)
        val prefs = repo.current()

        if (!prefs.nocScriptEnabled || !prefs.notifyOnOverdue) {
            return Result.success()
        }
        if (!NocNotificationManager.hasNotificationPermission(applicationContext)) {
            return Result.success()
        }

        // Verify portal reachability with active session cookies
        val reachable = withContext(Dispatchers.IO) {
            runCatching {
                val url = URL("https://cristalina.statiq.in/Complaints")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "HEAD"
                    connectTimeout = 8000
                    readTimeout = 8000
                    instanceFollowRedirects = true
                    val cookies = runCatching {
                        CookieManager.getInstance().getCookie("https://cristalina.statiq.in")
                    }.getOrNull()
                    if (!cookies.isNullOrBlank()) {
                        setRequestProperty("Cookie", cookies)
                    }
                }
                val code = conn.responseCode
                conn.disconnect()
                code in 200..399
            }.getOrDefault(false)
        }

        if (reachable && prefs.lastKnownOverdueCount > 0) {
            val posted = NocNotificationManager.showSyncReminder(
                context = applicationContext,
                totalOpen = prefs.lastKnownTotalOpen,
                overdueCount = prefs.lastKnownOverdueCount
            )
            if (posted) {
                repo.addAlert(
                    NocAlertItem(
                        id = UUID.randomUUID().toString(),
                        title = "SLA Check: ${prefs.lastKnownOverdueCount} Overdue",
                        body = "${prefs.lastKnownTotalOpen} open complaints in queue. Tap to inspect.",
                        category = "BG_SYNC",
                        timestamp = System.currentTimeMillis()
                    )
                )
            }
        }

        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "noc_bg_monitor"

        fun schedule(context: Context, intervalMinutes: Int) {
            val workManager = WorkManager.getInstance(context)
            if (intervalMinutes <= 0) {
                workManager.cancelUniqueWork(WORK_NAME)
                return
            }

            val safeMinutes = intervalMinutes.coerceAtLeast(15).toLong()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<NocMonitorWorker>(safeMinutes, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()

            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
