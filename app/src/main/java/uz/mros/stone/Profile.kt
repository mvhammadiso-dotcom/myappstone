package uz.mros.stone

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

/** Foydalanuvchi haqida: faqat shu telefonda saqlanadi, hech qayerga yuborilmaydi. photo: rasm qo'yilgan vaqt, 0 bo'lsa rasm yo'q. */
data class Profile(val name: String, val surname: String, val year: Int, val male: Boolean, val photo: Long) {
    fun save(sp: SharedPreferences) = sp.edit().putString("p_ism", name).putString("p_fam", surname).putInt("p_yil", year).putBoolean("p_ogil", male).putLong("p_rasm", photo).apply()

    companion object {
        fun load(sp: SharedPreferences): Profile? {
            val n = sp.getString("p_ism", null) ?: return null
            return Profile(n, sp.getString("p_fam", "")!!, sp.getInt("p_yil", 0), sp.getBoolean("p_ogil", true), sp.getLong("p_rasm", 0))
        }

        fun file(c: Context) = File(c.filesDir, "profil.jpg")

        /** Yil bo'sh yoki haqiqatga yaqin bo'lishi kerak. */
        fun goodYear(s: String, now: Int = Calendar.getInstance().get(Calendar.YEAR)) = s.isEmpty() || (s.toIntOrNull() ?: 0) in now - 120..now
    }
}

/** Tanlangan rasmni o'rtasidan kvadrat qilib, kichraytirib o'qiydi. */
private fun square(c: Context, uri: Uri): Bitmap {
    val b = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, i, _ ->
            val k = maxOf(1, minOf(i.size.width, i.size.height) / 512)
            d.setTargetSampleSize(k)
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, o) }
        o.inSampleSize = maxOf(1, minOf(o.outWidth, o.outHeight) / 512)
        o.inJustDecodeBounds = false
        c.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, o) } ?: throw java.io.IOException("rasm o'qilmadi")
    }
    val s = minOf(b.width, b.height)
    return Bitmap.createScaledBitmap(Bitmap.createBitmap(b, (b.width - s) / 2, (b.height - s) / 2, s, s), 512, 512, true)
}

/** 3D odamcha yoki o'z rasmi. */
@Composable
fun Avatar(male: Boolean, photo: ImageBitmap?, size: Dp, modifier: Modifier = Modifier) {
    val c = LocalContext.current
    val doll by produceState<ImageBitmap?>(null, male) {
        value = withContext(Dispatchers.IO) { c.assets.open(if (male) "odam/ogil.webp" else "odam/qiz.webp").use { BitmapFactory.decodeStream(it).asImageBitmap() } }
    }
    val colors = if (male) listOf(Color(0xFFBFE3FF), Color(0xFF6FB4FF)) else listOf(Color(0xFFFFE0EC), Color(0xFFFFA3C4))
    Box(modifier.size(size).clip(CircleShape).background(Brush.verticalGradient(colors)), Alignment.BottomCenter) {
        val img = photo ?: doll
        if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
private fun savedPhoto(store: Store): ImageBitmap? {
    val c = LocalContext.current
    val stamp = store.profile?.photo ?: 0
    val b by produceState<ImageBitmap?>(null, stamp) {
        value = if (stamp == 0L) null else withContext(Dispatchers.IO) { BitmapFactory.decodeFile(Profile.file(c).path)?.asImageBitmap() }
    }
    return if (stamp == 0L) null else b
}

@Composable
private fun MyAvatar(store: Store, size: Dp) {
    val look = LocalLook.current
    if (store.profile != null) Avatar(store.profile!!.male, savedPhoto(store), size)
    else Box(Modifier.size(size).clip(CircleShape).background(look.pill), Alignment.Center) { Glyph(Ic.PERSON, size * .55f, 2f, look.accent) }
}

/** Yuqori o'ng burchakdagi profil rasmi. Do'kon yangilanishi chiqqan bo'lsa qizil nuqta. */
@Composable
fun ProfileButton(store: Store, nav: Nav) {
    val news = store.self.status == Status.UPDATE
    Box(Modifier.press { nav.go(Page("profile")) }.semantics { contentDescription = if (news) "Profil, do‘kon yangilanishi bor" else "Profil" }) {
        Box(Modifier.size(46.dp), Alignment.Center) { MyAvatar(store, 42.dp) }
        if (news) Box(Modifier.align(Alignment.TopEnd).size(13.dp).border(2.dp, LocalLook.current.bg, CircleShape).padding(1.dp).background(Color(0xFFD92D20), CircleShape))
    }
}

@Composable
fun ProfilePage(store: Store, nav: Nav) {
    val look = LocalLook.current
    val context = LocalContext.current
    val p = store.profile
    val self = store.self
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp, top + 14.dp, 20.dp, bottom + 24.dp), Arrangement.spacedBy(16.dp)) {
        RoundGlass(Ic.BACK, "Orqaga", null, tint = look.pill) { nav.back() }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            MyAvatar(store, 120.dp)
            T(p?.let { "${it.name} ${it.surname}".trim() } ?: "Profil to‘ldirilmagan", 27, Modifier.padding(top = 14.dp).semantics { heading() }, 800, lines = 2, align = TextAlign.Center)
            if (p != null && p.year > 0) T("${p.year}-yil", 15, Modifier.padding(top = 3.dp), color = look.soft)
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(look.pill)) {
            Line(Ic.PERSON, if (p == null) "Profilni to‘ldirish" else "Profilni tahrirlash") { nav.go(Page("edit")) }
            Line(Ic.GEAR, "Sozlamalar") { nav.go(Page("settings")) }
            Line(Ic.PEN, "Kamchilik yozish") { AppNotice.report(context as Activity) }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(look.pill)) {
            Row(Modifier.fillMaxWidth().padding(16.dp, 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                AppIcon(self, 52.dp)
                Column(Modifier.weight(1f)) {
                    T("Mr App Stone", 17, weight = 600, lines = 1)
                    val line = when {
                        store.loading -> "Tekshirilmoqda"
                        self.status == Status.UPDATE -> self.change(self.installed, self.release!!.version)
                        else -> "${self.show(self.installed ?: "17.0.0")}, eng yangisi"
                    }
                    T(line, 14, Modifier.padding(top = 2.dp), color = look.soft, lines = 1)
                }
                val up = self.status == Status.UPDATE
                Pill(
                    if (!up) "Tekshirish" else if (store.busy(self.repo)) "Kuting" else if (store.ready(self.repo)) "O‘rnatish" else "Yangilash",
                    if (up) look.accent else look.track, if (up) look.onAccent else look.accent, if (up) "Do‘konni yangilash" else "Do‘kon yangilanishini tekshirish",
                ) {
                    if (!up) store.refresh(true)
                    else if (store.busy(self.repo)) store.sheet = self.repo
                    else begin(store, listOf(self)) { store.sheet = self.repo }
                }
            }
        }
    }
}

@Composable
private fun Line(icon: String, text: String, onClick: () -> Unit) {
    val look = LocalLook.current
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).press(onClick = onClick).padding(horizontal = 18.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Glyph(icon, 23.dp, 2f, look.accent)
        T(text, 17, Modifier.weight(1f), 500, lines = 1)
        Glyph(Ic.NEXT, 18.dp, 2.2f, look.soft)
    }
}

/** Ism, familiya, yil, jins va rasm. [first]: do'konga birinchi kirish. */
@Composable
fun ProfileForm(store: Store, first: Boolean, done: () -> Unit) {
    val look = LocalLook.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val old = store.profile
    var name by rememberSaveable { mutableStateOf(old?.name ?: "") }
    var surname by rememberSaveable { mutableStateOf(old?.surname ?: "") }
    var year by rememberSaveable { mutableStateOf(old?.year?.takeIf { it > 0 }?.toString() ?: "") }
    var male by rememberSaveable { mutableStateOf(old?.male) }
    var fresh by remember { mutableStateOf<Bitmap?>(null) }
    var removed by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf("") }
    val kept = savedPhoto(store)
    val shown = fresh?.asImageBitmap() ?: kept.takeIf { !removed }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            try {
                fresh = withContext(Dispatchers.IO) { square(context, uri) }
                error = ""
            } catch (e: Exception) {
                error = "Bu rasmni ochib bo‘lmadi, boshqasini tanlang"
            }
        }
    }
    val save: () -> Unit = {
        val n = name.trim()
        val m = male
        when {
            n.isEmpty() -> error = "Ismingizni yozing"
            !Profile.goodYear(year) -> error = "Tug‘ilgan yilni to‘g‘ri yozing, masalan 2001"
            m == null -> error = "O‘g‘il yoki qizni tanlang"
            else -> scope.launch {
                val f = fresh
                val stamp = when {
                    f != null -> withContext(Dispatchers.IO) { Profile.file(context).outputStream().use { f.compress(Bitmap.CompressFormat.JPEG, 90, it) }; System.currentTimeMillis() }
                    removed -> withContext(Dispatchers.IO) { Profile.file(context).delete(); 0L }
                    else -> old?.photo ?: 0L
                }
                store.saveProfile(Profile(n, surname.trim(), year.toIntOrNull() ?: 0, m, stamp))
                done()
            }
        }
    }
    val ime = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp, top + 14.dp, 20.dp, maxOf(bottom, ime) + 24.dp), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            if (first) T("Tanishaylik", 34, Modifier.semantics { heading() }, 800) else RoundGlass(Ic.BACK, "Orqaga", null, tint = look.pill, onClick = done)
            if (first) Pill("Keyinroq", look.pill, look.accent, "Keyinroq") { store.saveProfile(null) }
        }
        if (!first) T("Profil", 34, Modifier.semantics { heading() }, 800)
        T("Bu ma’lumotlar faqat shu telefonda saqlanadi.", 15, color = look.soft)
        if (shown != null) Column(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) { Avatar(male ?: true, shown, 116.dp) }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(12.dp)) {
            listOf(true to "O‘g‘il", false to "Qiz").forEach { (m, t) ->
                val on = male == m
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(28.dp)).background(look.pill).border(if (on) 3.dp else 0.dp, if (on) look.accent else Color.Transparent, RoundedCornerShape(28.dp))
                        .press { male = m; error = "" }.semantics { selected = on; contentDescription = t }.padding(vertical = 16.dp),
                    Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally,
                ) {
                    Avatar(m, null, if (shown == null) 112.dp else 72.dp)
                    T(t, 17, weight = 600, color = if (on) look.accent else look.ink)
                }
            }
        }
        BigButton(if (shown == null) "O‘z rasmingizni qo‘yish" else "Boshqa rasm tanlash", Modifier.fillMaxWidth(), look.pill, look.accent, Ic.PHOTO) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        if (shown != null) BigButton("Rasmni olib tashlash", Modifier.fillMaxWidth(), look.pill, look.ink) { fresh = null; removed = true }
        Field(name, "Ism", Modifier.fillMaxWidth().padding(top = 6.dp), names = true) { name = it.take(40); error = "" }
        Field(surname, "Familiya", Modifier.fillMaxWidth(), names = true) { surname = it.take(40) }
        Field(year, "Tug‘ilgan yil", Modifier.fillMaxWidth(), number = true) { v -> year = v.filter { it in '0'..'9' }.take(4); error = "" }
        if (error.isNotEmpty()) T(error, 15, weight = 600, color = if (look.dark) Color(0xFFFF7A70) else Color(0xFFC5221A))
        BigButton(if (first) "Davom etish" else "Saqlash", Modifier.fillMaxWidth().padding(top = 4.dp), onClick = save)
    }
}
