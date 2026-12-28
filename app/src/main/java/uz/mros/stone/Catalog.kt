package uz.mros.stone

import android.os.Build

const val OWNER = "mvhammadiso-dotcom"
const val STORE_REPO = "myappstone"

/** Ma'lum ilova: nomi, rangi va rasmlari do'kon ichida, versiyasi GitHub'dan. */
class Known(
    val id: String,
    val repo: String,
    val pkg: String,
    /** Imzo kaliti (SHA-256): boshqa kalit bilan imzolangan fayl o'rnatilmaydi. */
    val cert: String,
    val title: String,
    val about: String,
    val from: Long,
    val to: Long,
    val card: Long,
    /** Repodagi screenshots/ papkasi fayllari: ilovadagi 1..4 rasmlar bilan bir tartibda. */
    val shots: List<String>,
    /** Qora mavzuda almashtiriladigan rasmlar: tartib raqami va fayli. */
    val darkShots: Map<Int, String> = emptyMap(),
    /** Android 17 dan past telefonda versiya 16.9.9 bo'lib ko'rinadimi. */
    val split: Boolean = true,
)

val KNOWN = listOf(
    Known("mros", "MROS", "uz.mros.launcher", "01ba956cabb15cd8f37cb7882b30d6400b9923f60b11119ee8ed39cd0857698f",
        "MROS", "Telefon bosh ekrani", 0xFF0B46C4, 0xFF2F86FF, 0xFF1547C9,
        listOf("01-bosh-ekran", "05-fonlar", "06-ikonkalar", "04-sozlamalar"), split = false),
    Known("kb", "keyboard", "uz.mros.keyboard", "104114284bd460370142f0d18d06a08d3ac7ac36db9453fbf2e4fe9219ea8778",
        "MROS Klaviatura", "Shisha tugmalar, 14 til", 0xFF5A2FC9, 0xFF9A6BFF, 0xFF6A3BD1,
        listOf("01-klaviatura", "02-sozlamalar", "03-qora-klaviatura", "04-qora-sozlamalar"), mapOf(1 to "03-qora-klaviatura", 2 to "04-qora-sozlamalar")),
    Known("sms", "sms", "uz.mros.messages", "851534f37acf8eca18da7f3424203ec9db61dae6b4500ea1fb7ae197c12369a8",
        "Xabarlar", "iOS uslubidagi SMS", 0xFF077A30, 0xFF1FAE50, 0xFF0B7C36,
        listOf("02-suhbat", "01-suhbatlar", "03-sozlamalar", "06-qora-rejim"), mapOf(1 to "06-qora-rejim", 2 to "02-suhbat", 4 to "01-suhbatlar")),
    Known("cal", "klandar", "uz.mros.calendar", "c8b3632a7ff6208ab16f2695e9442c3113bebdf5279c4cd9c9049339e824de8f",
        "MROS Kalendar", "Oy, kun va yil ko‘rinishi", 0xFFB3180F, 0xFFF0493D, 0xFFC4271C,
        listOf("01-oy", "02-kun", "04-yil", "05-sozlamalar"), mapOf(1 to "06-qora-rejim")),
    Known("notes", "notes", "com.liquid.notes", "3279c04158b40863c6d6af69f6da5951c6465ea3037a57ff71b1a1688c5b91db",
        "MROS Notes", "Qaydlar va ro‘yxatlar", 0xFFA14A00, 0xFFD97B06, 0xFFB45309,
        listOf("02-eslatmalar", "03-royxat", "01-jildlar", "04-qora-rejim"), mapOf(1 to "04-qora-rejim")),
    Known("mrgram", "mrgram", "uz.mrgram.mrgram", "1711daddffb42ceadcbee7b897c50f0e6499e3a6bebea86c05a2283631fdd0f9",
        "mrgram", "Lenta, xabarlar, hikoyalar", 0xFF101013, 0xFF3A3A42, 0xFF17171A,
        listOf("02-lenta", "05-profil", "03-xabarlar", "06-qidiruv")),
    Known("mtm", "mmt", "uz.mtm.hisobot", "1b46c9775687af28b8d921aa014351c3b3a76fb7256515a66a2ad6f2c53d3bee",
        "MTM hisobot", "Oylik ovqat hisoboti", 0xFF0A5A50, 0xFF17907F, 0xFF0F6E63,
        listOf("01-kunlik", "02-jadval", "03-mahsulotlar", "04-hisobot")),
)

/** GitHub'dagi oxirgi reliz. */
data class Release(
    val version: String,
    val notes: String,
    val date: String,
    /** Ochiq yuklash manzili. */
    val url: String,
    /** Yopiq repo uchun API manzili (kalit bilan). */
    val apiUrl: String,
    val size: Long,
    /** GitHub bergan SHA-256, bo'lmasa bo'sh. */
    val sha256: String,
)

enum class Status { INSTALL, UPDATE, OPEN, LOCKED }

data class App(
    val repo: String,
    val known: Known?,
    val title: String,
    val about: String,
    val release: Release?,
    val pkg: String?,
    val installed: String?,
) {
    val from get() = known?.from ?: tone(0.55f)
    val to get() = known?.to ?: tone(0.85f)
    val card get() = known?.card ?: tone(0.62f)

    val status: Status
        get() = when {
            installed != null && release != null && Ver.newer(release.version, installed) -> Status.UPDATE
            installed != null -> Status.OPEN
            release != null -> Status.INSTALL
            else -> Status.LOCKED
        }

    fun show(v: String) = Ver.shown(v, known?.split ?: false)

    /** "8.6.2 dan 17.0.0 ga"; ko'rinishi bir xil bo'lsa (Android 17 dan past) faqat yangi versiya. */
    fun change(from: String?, to: String): String {
        val b = show(to)
        val a = from?.let(::show)
        return if (a == null || a == b) "Versiya $b" else "$a dan $b ga"
    }

    private fun tone(value: Float): Long {
        val hue = ((repo.hashCode() % 360) + 360) % 360
        return android.graphics.Color.HSVToColor(floatArrayOf(hue.toFloat(), 0.72f, value)).toLong() and 0xFFFFFFFF
    }
}

object Ver {
    private val num = Regex("""\d+(?:\.\d+){1,3}""")

    /** "MROS Keyboard v17.0.1", "v17.0.0-b60" kabi matndan versiya. */
    fun parse(vararg texts: String?): String? = texts.firstNotNullOfOrNull { t -> t?.let { num.find(it)?.value } }

    fun newer(a: String, b: String): Boolean {
        val x = parts(a)
        val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = (x.getOrNull(i) ?: 0).compareTo(y.getOrNull(i) ?: 0)
            if (d != 0) return d > 0
        }
        return false
    }

    private fun parts(v: String) = (parse(v) ?: v).split('.').map { it.toIntOrNull() ?: 0 }

    /**
     * Android 17 da haqiqiy versiya, undan pastida 16.9.9 (oxirgi raqami qavsda, yangisini ajratish uchun).
     * Faqat 17 dan boshlangan ilovalarda: eski 4.0.7 o'z holicha ko'rinadi.
     */
    fun shown(v: String, split: Boolean, sdk: Int = Build.VERSION.SDK_INT): String {
        val p = parts(v)
        return if (!split || sdk >= 37 || p.first() < 17) v else "16.9.9"
    }
}
