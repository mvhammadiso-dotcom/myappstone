package uz.mros.stone

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class LimitException : IOException("GitHub cheklovi")
class HttpException(val code: Int) : IOException("HTTP $code")

/** Foydalanuvchining o'z GitHub kaliti (ixtiyoriy). Faqat shu telefonda, Android Keystore bilan shifrlanib turadi. */
class TokenBox(context: Context) {
    private val sp = context.getSharedPreferences("kalit", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey("github", null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance("AES", "AndroidKeyStore")
        g.init(
            android.security.keystore.KeyGenParameterSpec.Builder("github", 3)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build(),
        )
        return g.generateKey()
    }

    @Volatile
    private var cached: String? = null

    fun get(): String {
        cached?.let { return it }
        val s = sp.getString("t", null) ?: return "".also { cached = it }
        val v = try {
            val b = Base64.decode(s, Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12))
            String(c.doFinal(b, 12, b.size - 12))
        } catch (e: Exception) {
            ""
        }
        cached = v
        return v
    }

    fun set(token: String) {
        if (token.isEmpty()) {
            sp.edit().remove("t").apply()
        } else {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key())
            sp.edit().putString("t", Base64.encodeToString(c.iv + c.doFinal(token.toByteArray()), Base64.NO_WRAP)).apply()
        }
        cached = token
    }
}

/** GitHub bilan ishlash. Tarmoq chaqiriqlari fon oqimida bajariladi. */
class Github(private val dir: File, private val token: () -> String) {

    class Repo(val name: String, val about: String, val branch: String)

    private fun open(url: String, accept: String, auth: Boolean, etag: String? = null): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.instanceFollowRedirects = false
        c.setRequestProperty("User-Agent", "MrAppStone")
        c.setRequestProperty("Accept", accept)
        // Kalit faqat GitHub API'ga yuboriladi, yo'naltirilgan boshqa manzillarga emas
        if (auth && c.url.host == "api.github.com" && token().isNotEmpty()) c.setRequestProperty("Authorization", "Bearer ${token()}")
        if (etag != null) c.setRequestProperty("If-None-Match", etag)
        return c
    }

    /** Yo'naltirishlarni o'zi kuzatadi; faqat https. */
    fun stream(url: String, accept: String = "*/*", auth: Boolean = false, etag: String? = null): HttpURLConnection {
        var u = url
        repeat(6) {
            if (!u.startsWith("https://")) throw IOException("Xavfsiz bo'lmagan manzil")
            val c = open(u, accept, auth, etag)
            when (val code = c.responseCode) {
                301, 302, 303, 307, 308 -> {
                    u = URL(URL(u), c.getHeaderField("Location") ?: throw HttpException(code)).toString()
                    c.disconnect()
                }
                200, 304 -> return c
                403, 429 -> {
                    val limited = code == 429 || c.getHeaderField("x-ratelimit-remaining") == "0"
                    c.disconnect()
                    throw if (limited) LimitException() else HttpException(code)
                }
                else -> {
                    c.disconnect()
                    throw HttpException(code)
                }
            }
        }
        throw IOException("Yo'naltirish ko'p")
    }

    private fun cacheFile(key: String) = File(dir, "gh-" + Integer.toHexString(key.hashCode()) + "-" + key.length)

    /** Matnni ETag bilan oladi: o'zgarmagan bo'lsa keshdagi. */
    private fun text(url: String): String {
        val f = cacheFile(url + token().isNotEmpty())
        val tag = File(f.path + ".tag")
        val c = stream(url, "application/vnd.github+json", true, if (f.exists() && tag.exists()) tag.readText() else null)
        try {
            if (c.responseCode == 304) return f.readText()
            val s = c.inputStream.bufferedReader().readText()
            f.writeText(s)
            c.getHeaderField("ETag")?.let { tag.writeText(it) } ?: tag.delete()
            return s
        } finally {
            c.disconnect()
        }
    }

    fun repos(): List<Repo> {
        val out = ArrayList<Repo>()
        for (page in 1..5) {
            val a = JSONArray(
                text(
                    if (token().isEmpty()) "https://api.github.com/users/$OWNER/repos?per_page=100&page=$page"
                    else "https://api.github.com/user/repos?affiliation=owner,collaborator&per_page=100&page=$page",
                ),
            )
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val owner = o.getJSONObject("owner").getString("login")
                if (!owner.equals(OWNER, true) || o.optBoolean("fork") || o.optBoolean("archived") || o.optBoolean("disabled")) continue
                out += Repo(o.getString("name"), o.str("description"), o.str("default_branch").ifEmpty { "main" })
            }
            if (a.length() < 100) break
        }
        return out
    }

    /** Oxirgi reliz; APK bo'lmasa yoki reliz yo'q bo'lsa null. */
    fun release(repo: String): Release? = try {
        parseRelease(JSONObject(text("https://api.github.com/repos/$OWNER/$repo/releases/latest")))
    } catch (e: HttpException) {
        if (e.code == 404) null else throw e
    }

    /** API cheklanganda (bitta operator foydalanuvchilari soatiga 60 ta so'rovni bo'lishadi) oddiy sahifadan. */
    fun releaseFromPage(repo: String): Release? {
        val c = open("https://github.com/$OWNER/$repo/releases/latest", "text/html", false)
        val loc = try {
            if (c.responseCode in 300..399) c.getHeaderField("Location") else null
        } finally {
            c.disconnect()
        } ?: return null
        val tag = loc.substringAfter("/releases/tag/", "").ifEmpty { return null }
        val p = stream("https://github.com/$OWNER/$repo/releases/expanded_assets/$tag", "text/html")
        val html = try {
            p.inputStream.bufferedReader().readText()
        } finally {
            p.disconnect()
        }
        return parseAssets(repo, tag, html)
    }

    /** Repodagi screenshots/ fayllari (ma'lum bo'lmagan ilovalar uchun). */
    fun shots(repo: String): List<String> = try {
        val a = JSONArray(text("https://api.github.com/repos/$OWNER/$repo/contents/screenshots"))
        (0 until a.length()).map { a.getJSONObject(it) }
            .filter { it.str("type") == "file" && it.str("name").lowercase().let { n -> n.endsWith(".png") || n.endsWith(".webp") || n.endsWith(".jpg") } }
            .map { it.getString("name") }.sorted().take(8)
    } catch (e: HttpException) {
        emptyList()
    }

    /** Repodagi rasm fayli (keshda; o'zgargan bo'lsa yangilanadi). Topilmasa null. */
    fun shotFile(repo: String, name: String): File? {
        val path = "https://api.github.com/repos/$OWNER/$repo/contents/screenshots/$name"
        val f = File(dir, "shot-$repo-$name")
        val tag = File(f.path + ".tag")
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < 6 * 3600_000L) return f
        return try {
            val etag = if (f.exists() && tag.exists()) tag.readText() else null
            val c = if (token().isEmpty()) stream("https://raw.githubusercontent.com/$OWNER/$repo/HEAD/screenshots/$name", etag = etag)
            else stream(path, "application/vnd.github.raw+json", true, etag)
            try {
                if (c.responseCode == 304) {
                    f.setLastModified(System.currentTimeMillis())
                } else {
                    val tmp = File(f.path + ".tmp")
                    c.inputStream.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                    tmp.renameTo(f)
                    c.getHeaderField("ETag")?.let { tag.writeText(it) }
                }
            } finally {
                c.disconnect()
            }
            f
        } catch (e: IOException) {
            f.takeIf { it.exists() }
        }
    }

    companion object {
        private fun JSONObject.str(k: String) = if (isNull(k)) "" else optString(k)

        fun parseRelease(o: JSONObject): Release? {
            if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
            val assets = o.optJSONArray("assets") ?: return null
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                .filter { it.str("name").endsWith(".apk", true) && it.optString("state", "uploaded") == "uploaded" }
                .minByOrNull { if (it.str("name").contains("debug", true)) 1 else 0 } ?: return null
            return Release(
                version = Ver.parse(o.str("name"), o.str("tag_name")) ?: o.str("tag_name"),
                notes = cleanNotes(o.str("body")),
                date = o.str("published_at").take(10),
                url = apk.str("browser_download_url"),
                apiUrl = apk.str("url"),
                size = apk.optLong("size"),
                sha256 = apk.str("digest").removePrefix("sha256:").takeIf { it.length == 64 } ?: "",
            )
        }

        fun parseAssets(repo: String, tag: String, html: String): Release? {
            val prefix = "/$OWNER/$repo/releases/download/"
            val path = Regex("""href="(${Regex.escape(prefix)}[^"]+\.apk)"""").find(html)?.groupValues?.get(1) ?: return null
            val v = Ver.parse(tag, path.substringAfterLast('/')) ?: return null
            return Release(v, "", "", "https://github.com$path", "", 0, "")
        }

        /** Markdown belgilarisiz, texnik qatorlarsiz. */
        fun cleanNotes(s: String): String = s.replace("\r", "").lines()
            .filterNot { it.startsWith("Co-Authored-By:") || it.startsWith("Claude-Session:") || it.startsWith("```") }
            .joinToString("\n") {
                it.replace(Regex("^#+\\s*"), "").replace("**", "").replace("`", "")
                    .replace(Regex("^\\s*[-*]\\s+"), "• ").replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
            }
            .replace(Regex("\n{3,}"), "\n\n").trim()
    }
}
