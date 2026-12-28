package uz.mros.stone

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

open class InstallException(message: String) : Exception(message)

/** Foydalanuvchi Android oynasida "Bekor qilish"ni bosdi: fayl saqlanib turadi. */
class AbortedException : InstallException("O‘rnatish bekor qilindi")

class Installer(private val context: Context, private val github: Github, private val hasToken: () -> Boolean) {
    private val pm = context.packageManager

    private val dir = File(context.filesDir, "apk")

    private fun file(app: App) = File(dir, "${app.repo}-${app.release?.version}.apk")

    /** Oldin to'liq yuklangan fayl: qayta yuklash shart emas. */
    fun ready(app: App): File? = file(app).takeIf { app.release != null && it.exists() && (app.release.size <= 0 || it.length() == app.release.size) }

    /** Kerak bo'lmay qolgan (o'rnatilgan yoki eskirgan) fayllarni o'chiradi. */
    fun clean(keep: List<App>) {
        val names = keep.map { file(it).name }.toSet()
        dir.listFiles()?.forEach { if (it.name !in names) it.delete() }
    }

    /** Yuklab oladi; progress 0..1. To'xtatilsa yarim fayl o'chiriladi. */
    suspend fun download(app: App, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val r = app.release ?: throw InstallException("Yuklash uchun fayl topilmadi")
        dir.mkdirs()
        val done0 = file(app)
        val f = File(dir, done0.name + ".part")
        val c = if (hasToken() && r.apiUrl.isNotEmpty()) github.stream(r.apiUrl, "application/octet-stream", true) else github.stream(r.url)
        try {
            val total = if (r.size > 0) r.size else c.contentLengthLong
            if (total > 0 && dir.usableSpace < total * 2 + (20 shl 20)) throw InstallException("Telefonda joy yetarli emas")
            val sha = MessageDigest.getInstance("SHA-256")
            var done = 0L
            c.inputStream.use { i ->
                f.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val n = i.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n)
                        sha.update(buf, 0, n)
                        done += n
                        if (total > 0) progress((done.toFloat() / total).coerceAtMost(1f))
                    }
                }
            }
            if (total > 0 && done != total) throw InstallException("Fayl to‘liq yuklanmadi, qayta urining")
            if (r.sha256.isNotEmpty() && hex(sha.digest()) != r.sha256) throw InstallException("Yuklangan fayl buzilgan, qayta urining")
            if (!f.renameTo(done0)) throw InstallException("Faylni saqlab bo‘lmadi")
            done0
        } catch (e: Exception) {
            f.delete()
            throw e
        } finally {
            c.disconnect()
        }
    }

    /** Fayl shu ilovanikimi va o'sha kalit bilan imzolanganmi. Paket nomini qaytaradi. */
    suspend fun verify(app: App, f: File): String = withContext(Dispatchers.IO) {
        val p = pm.getPackageArchiveInfo(f.path, signFlags()) ?: throw InstallException("Fayl Android ilovasi emas")
        val k = app.known
        if (k != null && p.packageName != k.pkg) throw InstallException("Fayl boshqa ilovaga tegishli")
        if (k == null && app.repo != STORE_REPO && KNOWN.any { it.pkg == p.packageName }) throw InstallException("Fayl boshqa ilovaga tegishli")
        if (app.repo == STORE_REPO && p.packageName != context.packageName) throw InstallException("Fayl boshqa ilovaga tegishli")
        val certs = certs(p)
        if (k != null && k.cert !in certs) throw InstallException("Imzo mos kelmadi. Fayl o‘rnatilmadi")
        val old = try {
            pm.getPackageInfo(p.packageName, signFlags())
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
        if (old != null && certs(old).none { it in certs })
            throw InstallException("Telefondagi ilova boshqa kalit bilan imzolangan. Avval uni o‘chirib, keyin qayta o‘rnating")
        p.packageName
    }

    private fun signFlags() = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES

    private fun certs(p: PackageInfo): List<String> {
        val s = if (Build.VERSION.SDK_INT >= 28) {
            p.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory }
        } else {
            @Suppress("DEPRECATION") p.signatures
        }
        return s.orEmpty().map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }
    }

    /** Android o'rnatuvchisiga beradi va natijani kutadi. */
    suspend fun install(f: File, pkg: String) {
        val pi = pm.packageInstaller
        val wait = CompletableDeferred<Unit>()
        val id = withContext(Dispatchers.IO) {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(pkg)
            params.setSize(f.length())
            if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            val id = pi.createSession(params)
            waiting[id] = wait
            try {
                pi.openSession(id).use { s ->
                    s.openWrite("base.apk", 0, f.length()).use { o ->
                        f.inputStream().use { it.copyTo(o, 256 * 1024) }
                        s.fsync(o)
                    }
                    val back = Intent(context, InstallReceiver::class.java).setAction("uz.mros.stone.NATIJA").putExtra("sid", id)
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                    s.commit(PendingIntent.getBroadcast(context, id, back, flags).intentSender)
                }
            } catch (e: Exception) {
                waiting.remove(id)
                abandon(id)
                throw e
            }
            id
        }
        try {
            wait.await()
        } catch (e: CancellationException) {
            abandon(id)
            throw e
        } finally {
            waiting.remove(id)
        }
    }

    private fun abandon(id: Int) = try {
        pm.packageInstaller.abandonSession(id)
    } catch (e: Exception) {
        // sessiya allaqachon tugagan
    }

    companion object {
        internal val waiting = ConcurrentHashMap<Int, CompletableDeferred<Unit>>()
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    }
}

/** Android o'rnatuvchisidan keladigan javob. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val wait = Installer.waiting[intent.getIntExtra("sid", -1)]
        when (val st = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val ask = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                try {
                    context.startActivity(ask!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {
                    wait?.completeExceptionally(InstallException("O‘rnatish oynasi ochilmadi"))
                }
            }
            PackageInstaller.STATUS_SUCCESS -> wait?.complete(Unit)
            PackageInstaller.STATUS_FAILURE_ABORTED -> wait?.completeExceptionally(AbortedException())
            else -> wait?.completeExceptionally(
                InstallException(
                    when (st) {
                        PackageInstaller.STATUS_FAILURE_BLOCKED -> "Telefon o‘rnatishga ruxsat bermadi"
                        PackageInstaller.STATUS_FAILURE_CONFLICT -> "Telefondagi ilova bilan mos kelmadi. Avval uni o‘chirib ko‘ring"
                        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "Ilova bu telefonga mos emas"
                        PackageInstaller.STATUS_FAILURE_STORAGE -> "Telefonda joy yetarli emas"
                        else -> "O‘rnatib bo‘lmadi: " + (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "noma’lum sabab")
                    },
                ),
            )
        }
    }
}
