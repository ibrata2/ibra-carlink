package com.ibraprogram.carlink

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.ArrayDeque

/** Runs on the Android phone: pick a car screen and start casting. */
class SenderActivity : Activity() {

    private val prefs by lazy { getSharedPreferences("carlink", MODE_PRIVATE) }
    private val main = Handler(Looper.getMainLooper())

    private lateinit var statusText: TextView
    private lateinit var controlText: TextView
    private lateinit var foundBox: LinearLayout
    private lateinit var searchText: TextView
    private lateinit var ipEdit: EditText
    private lateinit var stopBtn: android.widget.Button

    private var nsd: NsdManager? = null
    private var discovery: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private val found = LinkedHashMap<String, String>() // name -> host
    private var pendingHost: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        if (Build.VERSION.SDK_INT >= 33) {
            try { requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 5) } catch (_: Exception) {}
        }
        Updater.autoCheck(this)
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 20), Ui.dp(context, 20), Ui.dp(context, 20), Ui.dp(context, 24))
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(ImageView(this).apply { setImageResource(R.drawable.logo) }, LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64)))
        val ht = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(context, 12), 0, Ui.dp(context, 12), 0) }
        ht.addView(Ui.text(this, getString(R.string.app_name), 22f, Ui.RED, true))
        ht.addView(Ui.text(this, getString(R.string.tx_title), 15f, Ui.MUTED))
        head.addView(ht)
        root.addView(head)

        statusText = Ui.text(this, getString(R.string.tx_idle), 17f, android.graphics.Color.WHITE, true)
        statusText.background = Ui.bg(this, Ui.CARD, 14, 1, Ui.RED_DARK)
        statusText.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12))
        root.addView(statusText, Ui.lp(this, 16))

        stopBtn = Ui.button(this, getString(R.string.tx_stop)) {
            startService(Intent(this, CastService::class.java).setAction(CastService.ACTION_STOP))
        }
        root.addView(stopBtn, Ui.lp(this, 8))

        controlText = Ui.text(this, "", 15f, android.graphics.Color.WHITE)
        controlText.background = Ui.bg(this, Ui.CARD, 14)
        controlText.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12))
        controlText.setOnClickListener { askAccessibility() }
        root.addView(controlText, Ui.lp(this, 12))

        root.addView(Ui.text(this, getString(R.string.tx_found), 17f, Ui.RED, true), Ui.lp(this, 18))
        searchText = Ui.text(this, getString(R.string.tx_searching), 14f, Ui.MUTED)
        root.addView(searchText, Ui.lp(this, 4))
        foundBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(foundBox, Ui.lp(this, 4))

        root.addView(Ui.text(this, getString(R.string.tx_manual), 15f, Ui.MUTED), Ui.lp(this, 18))
        ipEdit = EditText(this).apply {
            setText(prefs.getString("last_ip", ""))
            hint = "192.168.43.12"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setTextColor(android.graphics.Color.WHITE)
            setHintTextColor(android.graphics.Color.GRAY)
            textSize = 20f
            textDirection = TextView.TEXT_DIRECTION_LTR
            gravity = Gravity.CENTER
            background = Ui.bg(context, Ui.CARD, 14, 1, Ui.RED_DARK)
            setPadding(Ui.dp(context, 14), Ui.dp(context, 10), Ui.dp(context, 14), Ui.dp(context, 10))
        }
        root.addView(ipEdit, Ui.lp(this, 6))
        root.addView(Ui.button(this, getString(R.string.tx_connect)) {
            val ip = ipEdit.text.toString().trim()
            if (!Regex("""^\d{1,3}(\.\d{1,3}){3}$""").matches(ip)) {
                Toast.makeText(this, R.string.tx_bad_address, Toast.LENGTH_LONG).show()
            } else start(ip)
        }, Ui.lp(this, 8))

        root.addView(Ui.text(this, getString(R.string.tx_sound_hint), 14f, Ui.MUTED), Ui.lp(this, 18))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        row.addView(Ui.button(this, getString(R.string.rx_change_mode), false) { MainActivity.chooseAgain(this) })
        row.addView(Ui.button(this, getString(R.string.up_check), false) { Updater.checkNow(this) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = Ui.dp(this@SenderActivity, 10) })
        row.addView(Ui.button(this, getString(R.string.about), false) { Ui.showAbout(this) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = Ui.dp(this@SenderActivity, 10) })
        root.addView(row, Ui.lp(this, 16))

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        Updater.resume(this)
        CastService.listener = { refreshStatus() }
        refreshStatus()
        startDiscovery()
    }

    override fun onPause() {
        stopDiscovery()
        CastService.listener = null
        super.onPause()
    }

    private fun refreshStatus() {
        val to = CastService.status
        statusText.text = if (to != null) getString(R.string.tx_casting, to) else getString(R.string.tx_idle)
        stopBtn.visibility = if (to != null) android.view.View.VISIBLE else android.view.View.GONE
        CastService.lastError?.let {
            CastService.lastError = null
            Toast.makeText(this, getString(R.string.tx_failed, it), Toast.LENGTH_LONG).show()
        }
        val on = ControlService.isEnabled(this)
        controlText.text = getString(if (on) R.string.tx_control_on else R.string.tx_control_off)
        controlText.setTextColor(if (on) android.graphics.Color.parseColor("#4CD964") else android.graphics.Color.WHITE)
    }

    private fun askAccessibility() {
        if (ControlService.isEnabled(this)) return
        android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setMessage(R.string.tx_control_help)
            .setPositiveButton(R.string.tx_open_settings) { _, _ ->
                try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (_: Exception) {}
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    // ---------------------------------------------------------------- Cast

    private fun start(host: String) {
        prefs.edit().putString("last_ip", host).apply()
        if (CastService.status != null) {
            startService(Intent(this, CastService::class.java).setAction(CastService.ACTION_STOP))
        }
        pendingHost = host
        val delay = if (CastService.status != null) 900L else 0L
        main.postDelayed({
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            @Suppress("DEPRECATION")
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE)
        }, delay)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_CAPTURE) return
        val host = pendingHost ?: return
        if (resultCode != RESULT_OK || data == null) return
        val i = Intent(this, CastService::class.java)
            .putExtra(CastService.EXTRA_CODE, resultCode)
            .putExtra(CastService.EXTRA_DATA, data)
            .putExtra(CastService.EXTRA_HOST, host)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
    }

    // ---------------------------------------------------------------- Discovery

    private fun startDiscovery() {
        if (discovery != null) return
        try {
            val wifi = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
            multicastLock = wifi.createMulticastLock("carlink-tx").apply { setReferenceCounted(false); acquire() }
        } catch (_: Exception) {}
        val m = getSystemService(NSD_SERVICE) as NsdManager
        nsd = m
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, e: Int) {}
            override fun onStopDiscoveryFailed(t: String, e: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) {
                main.post { resolveQueue.add(info); resolveNext() }
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                main.post { found.remove(info.serviceName); renderFound() }
            }
        }
        discovery = l
        try { m.discoverServices(Proto.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l) } catch (_: Exception) { discovery = null }
    }

    @Suppress("DEPRECATION")
    private fun resolveNext() {
        if (resolving) return
        val next = resolveQueue.pollFirst() ?: return
        resolving = true
        try {
            nsd?.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(i: NsdServiceInfo, e: Int) {
                    main.post { resolving = false; resolveNext() }
                }
                override fun onServiceResolved(i: NsdServiceInfo) {
                    val host = i.host?.hostAddress
                    main.post {
                        resolving = false
                        if (host != null && !host.contains(":")) { found[i.serviceName] = host; renderFound() }
                        resolveNext()
                    }
                }
            })
        } catch (_: Exception) { resolving = false }
    }

    private fun renderFound() {
        foundBox.removeAllViews()
        searchText.visibility = if (found.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
        for ((name, host) in found) {
            foundBox.addView(Ui.card(this, name.removePrefix("IBRA CARLINK - "), host) { start(host) }, Ui.lp(this, 8))
        }
    }

    private fun stopDiscovery() {
        try { discovery?.let { nsd?.stopServiceDiscovery(it) } } catch (_: Exception) {}
        discovery = null
        try { multicastLock?.release() } catch (_: Exception) {}
    }

    companion object { const val REQ_CAPTURE = 41 }
}
