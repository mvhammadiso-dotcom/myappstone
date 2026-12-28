package uz.mros.stone

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.provider.Settings
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Ilova qotmasligi uchun nazoratchi. Kadrlar chizilish vaqtini telefonning o'zida o'lchaydi: chizish ulgurmayotgan
 * bo'lsa, shisha effekti bir pog'ona yengillashadi va shu holat keyingi safar uchun eslab qolinadi.
 * Yangi versiya o'rnatilganda qaytadan sinab ko'riladi.
 */
object Tezlik {
    /** 0 - to'liq shisha, 1 - linzasiz xira shisha, 2 - oddiy yarim shaffof fon. */
    var daraja by mutableIntStateOf(0)
        private set

    private const val OYNA = 90
    private const val SEKIN_NS = 20_000_000L
    private var tayyor = false
    private val fon by lazy { Handler(HandlerThread("tezlik").apply { start() }.looper) }

    fun start(context: Context) {
        if (tayyor) return
        tayyor = true
        val app = context.applicationContext
        // Emulator har doim sekin: u yerda faqat sinov so'raganda ishlaydi, aks holda rasmlar shishasiz chiqadi
        val emulator = Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish"
        if (emulator && runCatching { Settings.Global.getInt(app.contentResolver, "mros_tezlik", 0) }.getOrDefault(0) != 1) return
        val sp = app.getSharedPreferences("tezlik", Context.MODE_PRIVATE)
        @Suppress("DEPRECATION")
        val versiya = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionCode }.getOrDefault(0)
        daraja = if (sp.getInt("versiya", -1) == versiya) sp.getInt("daraja", 0) else boshlangich(app)
        sp.edit().putInt("versiya", versiya).putInt("daraja", daraja).apply()
        (app as? Application)?.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private val olchov = HashMap<Activity, Olchov>()
            override fun onActivityStarted(a: Activity) {
                val o = Olchov(app)
                olchov[a] = o
                runCatching { a.window.addOnFrameMetricsAvailableListener(o, fon) }
            }
            override fun onActivityStopped(a: Activity) {
                olchov.remove(a)?.let { runCatching { a.window.removeOnFrameMetricsAvailableListener(it) } }
            }
            override fun onActivityCreated(a: Activity, b: Bundle?) = Unit
            override fun onActivityResumed(a: Activity) = Unit
            override fun onActivityPaused(a: Activity) = Unit
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) = Unit
            override fun onActivityDestroyed(a: Activity) = Unit
        })
    }

    /** Xotirasi kam telefonlarda sinab o'tirmasdan yengil ko'rinishdan boshlanadi. */
    private fun boshlangich(c: Context): Int {
        val am = c.getSystemService(ActivityManager::class.java) ?: return 0
        val m = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        val gb = m.totalMem / 1e9
        return if (am.isLowRamDevice || gb < 3.2) 2 else if (gb < 6.2) 1 else 0
    }

    private class Olchov(private val app: Context) : Window.OnFrameMetricsAvailableListener {
        private val ochildi = SystemClock.uptimeMillis()
        private var jami = 0
        private var sekin = 0

        override fun onFrameMetricsAvailable(w: Window, f: FrameMetrics, tushgan: Int) {
            // Ochilishdagi birinchi kadrlar har qanday telefonda sekin, ular hisobga kirmaydi
            if (daraja >= 2 || SystemClock.uptimeMillis() - ochildi < 2500 || f.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return
            val chizish = f.getMetric(FrameMetrics.SYNC_DURATION) + f.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION) + f.getMetric(FrameMetrics.SWAP_BUFFERS_DURATION)
            val gpu = if (Build.VERSION.SDK_INT >= 31) f.getMetric(FrameMetrics.GPU_DURATION) else 0L
            jami++
            if (maxOf(chizish, gpu) > SEKIN_NS) sekin++
            if (jami < OYNA) return
            val yomon = sekin * 4 > jami
            jami = 0
            sekin = 0
            if (!yomon) return
            Handler(app.mainLooper).post {
                if (daraja < 2) {
                    daraja++
                    app.getSharedPreferences("tezlik", Context.MODE_PRIVATE).edit().putInt("daraja", daraja).apply()
                }
            }
        }
    }
}
