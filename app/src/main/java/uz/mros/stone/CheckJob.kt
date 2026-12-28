package uz.mros.stone

import android.app.Notification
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Kuniga ikki marta yangi versiyalarni tekshirib, chiqqan bo'lsa bir marta xabar beradi. */
class CheckJob : JobService() {
    private var scope: CoroutineScope? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { scope = it }
        s.launch {
            val store = Store.get(this@CheckJob)
            try {
                store.check()
                tell(store)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        scope?.cancel()
        return true
    }

    private fun tell(store: Store) {
        val up = store.updates
        if (up.isEmpty()) return
        val sp = getSharedPreferences("dokon", MODE_PRIVATE)
        val key = up.joinToString { it.repo + it.release!!.version }
        if (sp.getString("told", "") == key) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("yangi", "Yangilanishlar", NotificationManager.IMPORTANCE_DEFAULT))
        if (!nm.areNotificationsEnabled()) return
        val open = Intent(this, MainActivity::class.java).putExtra("tab", 2).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        nm.notify(
            1,
            Notification.Builder(this, "yangi").setSmallIcon(R.drawable.ic_note).setAutoCancel(true)
                .setContentTitle(if (up.size == 1) "${up[0].title} yangilandi" else "${up.size} ta ilova yangilandi")
                .setContentText(up.joinToString { it.title + " " + it.show(it.release!!.version) })
                .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build(),
        )
        sp.edit().putString("told", key).apply()
    }

    companion object {
        /** Orqa fonda yuklab bo'lindi: bosilsa o'rnatish oynasi ochiladi. */
        fun ready(context: Context, a: App) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("yangi", "Yangilanishlar", NotificationManager.IMPORTANCE_DEFAULT))
            if (!nm.areNotificationsEnabled()) return
            val open = Intent(context, MainActivity::class.java).putExtra("sheet", a.repo).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            nm.notify(
                a.repo, 2,
                Notification.Builder(context, "yangi").setSmallIcon(R.drawable.ic_note).setAutoCancel(true)
                    .setContentTitle("${a.title} yuklandi").setContentText("O‘rnatish uchun bosing")
                    .setContentIntent(PendingIntent.getActivity(context, a.repo.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build(),
            )
        }

        fun plan(context: Context, on: Boolean) {
            val js = context.getSystemService(JobScheduler::class.java)
            if (!on) return js.cancel(7)
            if (js.getPendingJob(7) != null) return
            js.schedule(
                JobInfo.Builder(7, ComponentName(context, CheckJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(12 * 3600_000L).setPersisted(true).build(),
            )
        }
    }
}
