package uz.mros.stone

import android.Manifest
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf

class MainActivity : ComponentActivity() {
    private val tab = mutableIntStateOf(0)
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tezlik.start(this)
        val store = Store.get(this)
        tab.intValue = savedInstanceState?.getInt("tab") ?: intent.getIntExtra("tab", 0)
        intent.getStringExtra("sheet")?.let { if (savedInstanceState == null) store.sheet = it }
        warmUpGlass()
        setContent {
            val dark = when (store.theme) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }
            LaunchedEffect(dark) {
                val clear = android.graphics.Color.TRANSPARENT
                val s = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
                enableEdgeToEdge(s, s)
                if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
                AppNotice.forceDark = dark
            }
            CompositionLocalProvider(LocalLook provides if (dark) Black else White) { Root(store, tab) { askNotifications() } }
        }
        if (store.autoCheck) CheckJob.plan(this, true)
        window.decorView.post { AppNotice.updated(this, null) }
    }

    private val net = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = Store.get(applicationContext).online()
    }

    override fun onStart() {
        super.onStart()
        Store.get(this).visible = true
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(net)
    }

    override fun onStop() {
        super.onStop()
        Store.get(this).visible = false
        getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(net)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("sheet")?.let { Store.get(this).sheet = it }
        if (intent.hasExtra("tab")) tab.intValue = intent.getIntExtra("tab", 0)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab.intValue)
    }

    override fun onResume() {
        super.onResume()
        Store.get(this).refresh(false)
    }

    /** Birinchi o'rnatishdan keyin: yangilanishlar haqida xabar berish uchun. */
    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
