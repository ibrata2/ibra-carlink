package com.ibraprogram.carlink

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

/**
 * iPhone support (AirPlay Screen Mirroring). Only the car and TV editions contain the
 * AirPlay receiver, so it is reached by name and does nothing in the phone edition.
 */
object Iphone {
    private const val SERVICE = "io.github.jqssun.airplay.service.AirPlayService"
    private const val ACTION_START = "io.github.jqssun.airplay.START_SERVER"
    private const val SCREEN = "io.github.jqssun.airplay.MainActivity"

    val supported: Boolean by lazy {
        try { Class.forName(SERVICE); true } catch (_: Throwable) { false }
    }

    /** Starts advertising this screen to iPhones as "IBRA CARLINK". */
    fun start(c: Context) {
        if (!supported) return
        try {
            val i = Intent().setClassName(c, SERVICE).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
        } catch (e: Exception) {
            Log.w("IBRA-CARLINK", "AirPlay start failed: $e")
        }
    }

    /** Opens the iPhone screen (settings and status of the AirPlay receiver). */
    fun open(c: Context) {
        if (!supported) return
        try { c.startActivity(Intent().setClassName(c, SCREEN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
    }
}
