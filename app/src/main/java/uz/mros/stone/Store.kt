package uz.mros.stone

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

enum class Step { WAIT, DOWNLOAD, INSTALL, DONE, FAILED }

data class Work(val step: Step, val progress: Float = 0f, val error: String = "", val from: String? = null, val to: String = "")

/** Do'kon holati: butun ilova uchun bitta. Holat faqat asosiy oqimda o'zgaradi. */
class Store private constructor(private val context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("dokon", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val tokens = TokenBox(context)
    val github = Github(File(context.filesDir, "gh").apply { mkdirs() }) { tokens.get() }
    private val installer = Installer(context, github) { tokens.get().isNotEmpty() }

    val apps = mutableStateListOf<App>()
    /** Do'konning o'zi (yangilanishi chiqqanda). */
    var self by mutableStateOf(App(STORE_REPO, null, "Mr App Stone", "Shu do‘konning o‘zi", null, context.packageName, null))
        private set
    val works = mutableStateMapOf<String, Work>()
    var loading by mutableStateOf(false)
        private set
    /** Oxirgi tekshirishdagi muammo; bo'sh bo'lsa hammasi joyida. */
    var trouble by mutableStateOf("")
        private set

    var theme by mutableStateOf(sp.getString("theme", "auto") ?: "auto")
        private set
    var autoCheck by mutableStateOf(sp.getBoolean("auto", true))
        private set
    var hasToken by mutableStateOf(tokens.get().isNotEmpty())
        private set

    /** Pastdan chiqib turgan o'rnatish oynasi: qaysi ilova uchun. */
    var sheet by mutableStateOf<String?>(null)
    /** Fayli yuklab bo'lingan, faqat o'rnatish qolgan ilovalar. */
    private val loaded = mutableStateMapOf<String, Boolean>()
    /** Do'kon ekranda turibdimi: orqa fonda Android o'rnatish oynasini ochishga ruxsat bermaydi. */
    var visible = false

    var profile by mutableStateOf(Profile.load(sp))
        private set
    /** Birinchi kirishdagi savollar ko'rsatilsinmi. */
    var greet by mutableStateOf(profile == null && !sp.getBoolean("greeted", false))
        private set

    fun saveProfile(p: Profile?) {
        if (p != null) {
            profile = p
            p.save(sp)
        }
        greet = false
        sp.edit().putBoolean("greeted", true).apply()
    }

    private val jobs = HashMap<String, Job>()
    private var queue: Job? = null
    private var releases: Map<String, Release> = emptyMap()
    private var extra: List<Github.Repo> = emptyList()

    init {
        load()
        rebuild()
    }

    val updates: List<App> get() = (apps + self).filter { it.status == Status.UPDATE }

    fun app(repo: String): App? = if (repo == STORE_REPO) self else apps.firstOrNull { it.repo == repo }

    fun changeTheme(v: String) {
        theme = v
        sp.edit().putString("theme", v).apply()
    }

    fun changeAuto(v: Boolean) {
        autoCheck = v
        sp.edit().putBoolean("auto", v).apply()
        CheckJob.plan(context, v)
    }

    fun changeToken(v: String) {
        tokens.set(v)
        hasToken = v.isNotEmpty()
        refresh(true)
    }

    private fun installedVersion(pkg: String?): String? = try {
        pkg?.let { context.packageManager.getPackageInfo(it, 0).versionName ?: "0" }
    } catch (e: Exception) {
        null
    }

    /** O'rnatilgan versiyalarni qayta o'qiydi (ilovaga qaytilganda ham). */
    fun rebuild() {
        val list = KNOWN.map { k ->
            App(k.repo, k, k.title, k.about, releases[k.repo.lowercase()], k.pkg, installedVersion(k.pkg))
        } + extra.mapNotNull { r ->
            val rel = releases[r.name.lowercase()] ?: return@mapNotNull null
            val pkg = sp.getString("pkg:" + r.name, null)
            App(r.name, null, r.name, r.about.ifEmpty { "Yangi ilova" }, rel, pkg, installedVersion(pkg))
        }
        // Yuklab bo'lmaydiganlar oxirida
        val sorted = list.sortedBy { if (it.status == Status.LOCKED) 1 else 0 }
        if (sorted != apps.toList()) {
            apps.clear()
            apps.addAll(sorted)
        }
        self = self.copy(release = releases[STORE_REPO], installed = installedVersion(context.packageName))
        val wanted = (apps + self).filter { it.status == Status.UPDATE || it.status == Status.INSTALL }
        for (a in apps + self) if (a in wanted && installer.ready(a) != null) loaded[a.repo] = true else loaded.remove(a.repo)
        if (works.keys.none(::busy) && releases.isNotEmpty()) installer.clean(wanted)
    }

    /** GitHub'ni tekshiradi. force bo'lmasa 10 daqiqada bir martadan ko'p emas. */
    fun refresh(force: Boolean) {
        rebuild()
        if (loading) return
        val age = System.currentTimeMillis() - sp.getLong("checked", 0)
        if (!force && age in 0..600_000L) return
        scope.launch { check() }
    }

    /** Internet qaytdi: oxirgi tekshirish shu sabab yiqilgan bo'lsa, o'zi qayta tekshiradi. */
    fun online() {
        scope.launch {
            kotlinx.coroutines.delay(1_000)
            while (loading) kotlinx.coroutines.delay(300)
            if (trouble == NO_NET) check()
        }
    }

    val offline: Boolean get() = trouble == NO_NET

    /** Tarmoq "ulandi" desa ham internet bir oz kechikishi mumkin: ochiq turganda oralab qayta urinadi. */
    private var retry: kotlinx.coroutines.Job? = null
    private fun retryLater(step: Int = 0) {
        retry?.cancel()
        retry = scope.launch {
            kotlinx.coroutines.delay(RETRY.getOrElse(step) { RETRY.last() })
            if (!offline || !visible) return@launch
            tries = step + 1
            scope.launch { check() }
        }
    }
    private var tries = 0

    suspend fun check() {
        if (loading) return
        loading = true
        try {
            val (repos, rels, problem) = withContext(Dispatchers.IO) { fetch() }
            if (repos != null) extra = repos.filter { r -> KNOWN.none { it.repo.equals(r.name, true) } && r.name != STORE_REPO }
            releases = rels
            trouble = problem
            if (problem.isEmpty()) sp.edit().putLong("checked", System.currentTimeMillis()).apply()
            save()
            rebuild()
        } finally {
            loading = false
            if (!offline) tries = 0 else if (visible) retryLater(tries)
        }
    }

    private suspend fun fetch(): Triple<List<Github.Repo>?, Map<String, Release>, String> = coroutineScope {
        val out = HashMap(releases)
        var problem = ""
        var repos: List<Github.Repo>? = null
        try {
            repos = github.repos()
        } catch (e: LimitException) {
            problem = "limit"
        } catch (e: HttpException) {
            problem = if (e.code == 401) "GitHub kaliti eskirgan yoki noto‘g‘ri. Sozlamalarda yangilang" else "GitHub javob bermadi (${e.code})"
        } catch (e: IOException) {
            return@coroutineScope Triple(null, out, NO_NET)
        } catch (e: org.json.JSONException) {
            problem = "GitHub javobi tushunarsiz"
        }
        // Repo yopilgan bo'lsa uning eski relizi ham ko'rsatilmaydi
        val names = repos?.map { it.name } ?: (KNOWN.map { it.repo } + extra.map { it.name } + STORE_REPO)
        if (repos != null) out.keys.retainAll(names.map { it.lowercase() }.toSet())
        val gate = Semaphore(4)
        val results = names.map { n ->
            async(Dispatchers.IO) {
                gate.withPermit {
                    try {
                        Triple(n, github.release(n), true)
                    } catch (e: LimitException) {
                        val r = try { github.releaseFromPage(n) } catch (x: IOException) { null }
                        Triple(n, r, r != null)
                    } catch (e: Exception) {
                        Triple(n, null, false)
                    }
                }
            }
        }.awaitAll()
        for ((n, r, ok) in results) if (ok) { if (r != null) out[n.lowercase()] = r else out.remove(n.lowercase()) }
        if (problem == "limit") problem = if (results.any { it.third }) "" else "GitHub vaqtincha chekladi. Bir soatdan keyin qayta tekshiring"
        Triple(repos, out, problem)
    }

    private fun save() {
        val r = JSONObject()
        releases.forEach { (k, v) ->
            r.put(k, JSONObject().put("v", v.version).put("n", v.notes.take(6000)).put("d", v.date).put("u", v.url).put("a", v.apiUrl).put("s", v.size).put("h", v.sha256))
        }
        val e = JSONArray()
        extra.forEach { e.put(JSONObject().put("n", it.name).put("a", it.about).put("b", it.branch)) }
        sp.edit().putString("releases", r.toString()).putString("extra", e.toString()).apply()
    }

    private fun load() = try {
        val r = JSONObject(sp.getString("releases", "{}")!!)
        releases = r.keys().asSequence().associateWith { k ->
            r.getJSONObject(k).let { Release(it.getString("v"), it.getString("n"), it.getString("d"), it.getString("u"), it.getString("a"), it.getLong("s"), it.getString("h")) }
        }
        val e = JSONArray(sp.getString("extra", "[]"))
        extra = (0 until e.length()).map { e.getJSONObject(it) }.map { Github.Repo(it.getString("n"), it.getString("a"), it.getString("b")) }
    } catch (e: org.json.JSONException) {
        // birinchi ishga tushish yoki eski format
    }

    // ---- o'rnatish ----

    fun canInstall() = context.packageManager.canRequestPackageInstalls()

    fun installPermission() = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Ruxsat berilgach o'rnatiladiganlar. */
    var asked: List<App> = emptyList()

    /** Yuklangan, faqat o'rnatish qolgan. */
    fun ready(repo: String) = loaded[repo] == true

    fun busy(repo: String) = works[repo]?.step.let { it != null && it != Step.DONE && it != Step.FAILED }

    /** Ilovalarni navbat bilan o'rnatadi. */
    fun install(list: List<App>) {
        // Do'konning o'zi oxirida: yangilanganda ilova qayta ishga tushadi
        val fresh = list.filter { it.release != null && !busy(it.repo) }.sortedBy { it.repo == STORE_REPO }
        fresh.forEach { a -> works[a.repo] = Work(Step.WAIT, from = a.installed, to = a.release!!.version) }
        val before = queue
        queue = scope.launch {
            before?.join()
            for (a in fresh) {
                if (works[a.repo]?.step != Step.WAIT) continue
                val j = scope.launch { one(a) }
                jobs[a.repo] = j
                j.join()
                jobs.remove(a.repo)
            }
        }
    }

    private suspend fun one(a: App) {
        fun set(step: Step, p: Float = 0f, err: String = "") {
            works[a.repo] = Work(step, p, err, a.installed, a.release?.version ?: "")
        }
        try {
            val f = installer.ready(a) ?: run {
                set(Step.DOWNLOAD)
                var last = 0f
                installer.download(a) { p ->
                    if (p - last >= 0.01f || p == 1f) {
                        last = p
                        scope.launch(Dispatchers.Main) { if (works[a.repo]?.step == Step.DOWNLOAD) set(Step.DOWNLOAD, p) }
                    }
                }
            }
            if (!visible) { // orqa fonda yuklandi: qaytilganda "O'rnatish" tugmasi turadi
                works.remove(a.repo)
                CheckJob.ready(context, a)
                return
            }
            set(Step.INSTALL, 1f)
            val pkg = try {
                installer.verify(a, f)
            } catch (e: InstallException) {
                f.delete()
                throw e
            }
            if (a.known == null && a.repo != STORE_REPO) sp.edit().putString("pkg:" + a.repo, pkg).apply()
            installer.install(f, pkg)
            f.delete()
            set(Step.DONE, 1f)
        } catch (e: CancellationException) {
            works.remove(a.repo)
            throw e
        } catch (e: AbortedException) {
            works.remove(a.repo)
        } catch (e: InstallException) {
            set(Step.FAILED, err = e.message!!)
        } catch (e: HttpException) {
            set(Step.FAILED, err = if (e.code == 404) "Fayl topilmadi. Ro‘yxatni yangilab ko‘ring" else "Yuklab bo‘lmadi (${e.code})")
        } catch (e: IOException) {
            set(Step.FAILED, err = "Internet uzildi, qayta urining")
        } catch (e: Exception) {
            set(Step.FAILED, err = "O‘rnatib bo‘lmadi: ${e.message}")
        } finally {
            rebuild()
        }
    }

    fun stop(repo: String) {
        val j = jobs[repo]
        if (j != null) j.cancel() else works.remove(repo)
    }

    fun clear(repo: String) {
        if (!busy(repo)) works.remove(repo)
    }

    fun open(app: App): Boolean {
        val i = app.pkg?.let { context.packageManager.getLaunchIntentForPackage(it) } ?: return false
        return try {
            context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: Exception) {
            false
        }
    }

    companion object {
        private val RETRY = longArrayOf(5_000, 10_000, 20_000, 40_000, 60_000).toList()
        private const val NO_NET = "Internet yo‘q. Oxirgi ma’lumot ko‘rsatilyapti"
        @Volatile
        private var one: Store? = null

        /** Asosiy oqimdan chaqiriladi. */
        fun get(context: Context): Store = one ?: Store(context.applicationContext).also { one = it }

        val on17 get() = Build.VERSION.SDK_INT >= 37
    }
}
