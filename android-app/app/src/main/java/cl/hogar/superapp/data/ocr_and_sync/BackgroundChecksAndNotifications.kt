package cl.hogar.superapp.data.ocr_and_sync

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.pm.PackageInfoCompat
import cl.hogar.superapp.MainActivity
import cl.hogar.superapp.data.local.AppDatabase
import cl.hogar.superapp.data.local.PurchaseRequestEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

object HogarNotificationHelper {
    const val CHANNEL_UPDATES = "mihogar_updates"
    const val CHANNEL_REQUESTS = "mihogar_requests"
    private const val NOTIF_ID_UPDATE = 1001

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val updatesChannel = NotificationChannel(
            CHANNEL_UPDATES,
            "Actualizaciones de MiHogar",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Avisa cada hora si hay una nueva versión disponible en HogarCoreServer."
        }
        val requestsChannel = NotificationChannel(
            CHANNEL_REQUESTS,
            "Solicitudes de Compra",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Avisa cuando alguien solicita comprar productos o cuando compran tu solicitud."
        }
        manager.createNotificationChannel(updatesChannel)
        manager.createNotificationChannel(requestsChannel)
    }

    private fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun notifyUpdateAvailable(context: Context, info: AppVersionInfo) {
        ensureChannels(context)
        val prefs = AppSessionPrefs(context)
        if (prefs.getLastNotifiedUpdateVersionCode() >= info.versionCode) return
        if (!canPostNotifications(context)) return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("open_tab", 4)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            4001,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Nueva actualización MiHogar v${info.versionName}")
            .setContentText(info.changelog.ifBlank { "Toca aquí para descargar e instalar la nueva versión." })
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Versión ${info.versionName} (código ${info.versionCode}) disponible.\n${info.changelog}"
                )
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_UPDATE, notif)
            prefs.setLastNotifiedUpdateVersionCode(info.versionCode)
        }
    }

    @SuppressLint("MissingPermission")
    fun notifyRequestFulfilled(context: Context, req: PurchaseRequestEntity) {
        ensureChannels(context)
        if (!canPostNotifications(context)) return

        val summary = req.itemsSummaryText()
        val buyerText = req.boughtByName?.takeIf { it.isNotBlank() } ?: "Alguien del hogar"

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("open_tab", 3)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            (req.requestId and 0x7FFF).toInt() + 5000,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_REQUESTS)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("¡Solicitud comprada!")
            .setContentText("$buyerText compró: $summary")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$buyerText marcó como comprada tu solicitud:\n$summary"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(
                2000 + ((req.requestId % 10000L).toInt()),
                notif
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun notifyNewPurchaseRequest(
        context: Context,
        req: PurchaseRequestEntity,
        isUpdate: Boolean = false
    ) {
        ensureChannels(context)
        if (!canPostNotifications(context)) return

        val summary = req.itemsSummaryText()
        val requesterText = req.requesterName.ifBlank { "Alguien del hogar" }
        val title = if (isUpdate) "Solicitud de compra actualizada" else "Nueva solicitud de compra"
        val line = if (isUpdate) "$requesterText actualizó: $summary" else "$requesterText pidió: $summary"

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("open_tab", 3)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            (req.requestId and 0x7FFF).toInt() + 6000,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_REQUESTS)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(line)
            .setStyle(NotificationCompat.BigTextStyle().bigText(line))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(
                3000 + ((req.requestId % 10000L).toInt()),
                notif
            )
        }
    }
}

class HourlyUpdateAndSyncJobService : JobService() {
    private var serviceScope: CoroutineScope? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val scope = CoroutineScope(Dispatchers.IO + Job())
        serviceScope = scope
        scope.launch {
            try {
                val ctx = applicationContext
                val prefs = AppSessionPrefs(ctx)
                val session = prefs.load()
                val now = System.currentTimeMillis()
                val pInfo = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
                val installedCode = PackageInfoCompat.getLongVersionCode(pInfo).toInt()

                if (now - prefs.getLastOtaCheckMillis() >= TimeUnit.MINUTES.toMillis(55)) {
                    val updater = SelfHostedApkUpdater(ctx)
                    updater.checkForUpdate(session.serverBaseUrl, installedCode, session.apiToken)
                        .onSuccess { info ->
                            prefs.setLastOtaCheckMillis(now)
                            if (info != null) {
                                HogarNotificationHelper.notifyUpdateAvailable(ctx, info)
                            }
                        }
                }

                if (session.apiToken.isNotBlank()) {
                    val dao = AppDatabase.getInstance(ctx).hogarDao()
                    val syncManager = FullBiDirectionalSyncManager(dao, ctx)
                    syncManager.syncFullHome(
                        serverBaseUrl = session.serverBaseUrl,
                        homeId = session.selectedHomeId,
                        userId = session.userId,
                        apiToken = session.apiToken
                    )
                }
            } catch (e: Exception) {
                Log.w("HourlyUpdateJob", "Error en chequeo periódico: ${e.message}")
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        serviceScope?.cancel()
        serviceScope = null
        return true
    }

    companion object {
        private const val JOB_ID = 4201
        private val SYNC_INTERVAL_MILLIS = TimeUnit.MINUTES.toMillis(15)

        fun scheduleHourly(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            val existing = scheduler.getPendingJob(JOB_ID)
            if (existing != null && existing.intervalMillis == SYNC_INTERVAL_MILLIS) return
            val component = ComponentName(context, HourlyUpdateAndSyncJobService::class.java)
            val jobInfo = JobInfo.Builder(JOB_ID, component)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(SYNC_INTERVAL_MILLIS)
                .setPersisted(true)
                .build()
            scheduler.schedule(jobInfo)
        }
    }
}
