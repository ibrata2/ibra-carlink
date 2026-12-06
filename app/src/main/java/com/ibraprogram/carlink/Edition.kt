package com.ibraprogram.carlink

import android.app.Activity
import android.app.Service
import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** Which device this APK is built for (car / tv / phone). */
object Edition {
    val id: String = BuildConfig.EDITION
    val isReceiver: Boolean get() = id == "car" || id == "tv"
    val isTv: Boolean get() = id == "tv"
    /** Name of the APK asset this edition updates from. */
    val apkName: String get() = "IBRA-CARLINK-${id.uppercase(Locale.ROOT)}.apk"
}

/** App language: Arabic by default, English optional (from the About window). */
object Lang {
    fun code(c: Context): String = c.getSharedPreferences("carlink", Context.MODE_PRIVATE).getString("lang", "ar") ?: "ar"

    fun set(a: Activity, code: String) {
        a.getSharedPreferences("carlink", Context.MODE_PRIVATE).edit().putString("lang", code).apply()
        a.recreate()
    }

    fun wrap(c: Context): Context {
        val l = Locale(code(c))
        Locale.setDefault(l)
        val cfg = Configuration(c.resources.configuration)
        cfg.setLocale(l)
        cfg.setLayoutDirection(l)
        return c.createConfigurationContext(cfg)
    }
}

open class BaseActivity : Activity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Lang.wrap(newBase))
    }
}

open class BaseService : Service() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Lang.wrap(newBase))
    }
    override fun onBind(intent: android.content.Intent?): android.os.IBinder? = null
}
