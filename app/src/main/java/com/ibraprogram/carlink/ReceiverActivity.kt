package com.ibraprogram.carlink

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaFormat
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.Executors

/** Runs on the car head unit: listens for a phone and shows its screen. */
class ReceiverActivity : BaseActivity(), SurfaceHolder.Callback {

    private lateinit var root: FrameLayout
    private lateinit var surfaceView: SurfaceView
    private lateinit var infoPanel: View
    private lateinit var addressText: TextView
    private lateinit var statusText: TextView
    private lateinit var sideBar: LinearLayout

    private val main = Handler(Looper.getMainLooper())
    private val sendExec = Executors.newSingleThreadExecutor()
    private val surfaceLock = Object()

    @Volatile private var surface: Surface? = null
    @Volatile private var running = true
    @Volatile private var channel: Channel? = null
    @Volatile private var decoder: MediaCodec? = null
    private val decoderLock = Object()

    private var server: ServerSocket? = null
    private var nsd: NsdManager? = null
    private var nsdListener: NsdManager.RegistrationListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var videoW = 0
    private var videoH = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        buildUi()
        startServer()
        registerNsd()
        refreshAddress()
        Updater.autoCheck(this)
        Iphone.start(this)
    }

    override fun onResume() {
        super.onResume()
        Updater.resume(this)
    }

    // ---------------------------------------------------------------- UI

    private fun buildUi() {
        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        surfaceView = SurfaceView(this)
        surfaceView.contentDescription = "carlink-video"
        surfaceView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        surfaceView.holder.addCallback(this)
        root.addView(surfaceView, FrameLayout.LayoutParams(1, 1, Gravity.CENTER))
        setupTouch()

        // Waiting panel: two columns (info | address + buttons) so it fits car and TV screens
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(context, 28), Ui.dp(context, 18), Ui.dp(context, 28), Ui.dp(context, 18))
        }
        val colInfo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val colAddr = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(ImageView(this).apply { setImageResource(R.drawable.logo) },
            LinearLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 84)))
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(context, 14), 0, Ui.dp(context, 14), 0) }
        titles.addView(Ui.text(this, getString(R.string.brand), 26f, Ui.RED, true))
        titles.addView(Ui.badge(this, getString(R.string.edition_label)))
        statusText = Ui.text(this, getString(R.string.rx_waiting), 17f, Color.WHITE)
        titles.addView(statusText)
        top.addView(titles)
        colInfo.addView(top)
        colInfo.addView(Ui.text(this, getString(R.string.rx_steps), 15f, Color.WHITE), Ui.lp(this, 16))
        if (Iphone.supported) {
            colInfo.addView(Ui.text(this, getString(R.string.rx_iphone_title), 16f, Ui.RED, true), Ui.lp(this, 14))
            colInfo.addView(Ui.text(this, getString(R.string.rx_iphone_steps), 15f, Color.WHITE), Ui.lp(this, 4))
        }

        colAddr.addView(Ui.text(this, getString(R.string.rx_address), 14f, Ui.MUTED).also { Ui.centered(it) }, Ui.lp(this, 0))
        addressText = Ui.text(this, "", 32f, Color.WHITE, true).also { Ui.centered(it) }
        addressText.background = Ui.bg(this, Ui.CARD, 16, 1, Ui.RED_DARK)
        addressText.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 8))
        colAddr.addView(addressText, Ui.lp(this, 4))
        colAddr.addView(Ui.button(this, getString(R.string.up_check), false) { Updater.checkNow(this) }, Ui.lp(this, 14))
        colAddr.addView(Ui.button(this, getString(R.string.about), false) { Ui.showAbout(this) }, Ui.lp(this, 8))
        if (Iphone.supported) colAddr.addView(Ui.button(this, getString(R.string.rx_iphone_screen), false) { Iphone.open(this) }, Ui.lp(this, 8))

        panel.addView(colInfo, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.25f))
        panel.addView(colAddr, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(this@ReceiverActivity, 22) })

        infoPanel = ScrollView(this).apply { addView(panel); isFillViewport = true; setBackgroundColor(Ui.BG) }
        root.addView(infoPanel, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // Side bar with phone buttons (shown while connected)
        sideBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = Ui.bg(context, Color.argb(170, 15, 15, 15), 16)
            setPadding(Ui.dp(context, 4), Ui.dp(context, 6), Ui.dp(context, 4), Ui.dp(context, 6))
            visibility = View.GONE
        }
        fun side(label: String, action: () -> Unit) {
            sideBar.addView(TextView(this).apply {
                text = label
                textSize = 22f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                isFocusable = true
                background = Ui.focusBg(context, android.graphics.Color.TRANSPARENT)
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)))
        }
        side("◀") { sendKey(Proto.KEY_BACK) }
        side("●") { sendKey(Proto.KEY_HOME) }
        side("■") { sendKey(Proto.KEY_RECENTS) }
        side("✕") { channel?.close() }
        root.addView(sideBar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.START or Gravity.CENTER_VERTICAL).apply { marginStart = Ui.dp(this@ReceiverActivity, 6) })

        setContentView(root)
        hideSystemUi()
    }

    @Suppress("DEPRECATION")
    private fun hideSystemUi() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    private fun refreshAddress() {
        val ips = Proto.localIPv4().map { it.second }
        addressText.text = if (ips.isEmpty()) getString(R.string.rx_no_network) else ips.joinToString("\n")
        if (channel == null) main.postDelayed({ if (!isFinishing) refreshAddress() }, 3000)
    }

    private fun setConnected(name: String?) {
        main.post {
            if (name != null) {
                infoPanel.visibility = View.GONE
                sideBar.visibility = View.VISIBLE
                statusText.text = getString(R.string.rx_connected, name)
            } else {
                infoPanel.visibility = View.VISIBLE
                sideBar.visibility = View.GONE
                statusText.text = getString(R.string.rx_waiting)
                surfaceView.layoutParams = FrameLayout.LayoutParams(1, 1, Gravity.CENTER)
                refreshAddress()
            }
        }
    }

    /** Letterbox the video inside the screen keeping its aspect ratio. */
    private fun layoutVideo(w: Int, h: Int) {
        main.post {
            val pw = root.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            val ph = root.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
            // keep a strip free for the side buttons so they never cover the phone screen
            val side = Ui.dp(this, 66)
            val scale = minOf((pw - side).toFloat() / w, ph.toFloat() / h)
            surfaceView.layoutParams = FrameLayout.LayoutParams((w * scale).toInt(), (h * scale).toInt(), Gravity.CENTER)
                .apply { marginStart = side }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTouch() {
        surfaceView.setOnTouchListener { v, ev ->
            if (channel == null || v.width == 0) return@setOnTouchListener false
            val action = when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> Proto.TOUCH_DOWN
                MotionEvent.ACTION_MOVE -> Proto.TOUCH_MOVE
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> Proto.TOUCH_UP
                else -> return@setOnTouchListener true
            }
            val x = (ev.getX(0) / v.width).coerceIn(0f, 1f)
            val y = (ev.getY(0) / v.height).coerceIn(0f, 1f)
            val payload = Channel.touch(action, x, y)
            sendExec.execute { try { channel?.send(Proto.T_TOUCH, payload) } catch (_: Exception) {} }
            true
        }
    }

    private fun sendKey(k: Int) {
        sendExec.execute { try { channel?.send(Proto.T_KEY, Channel.ints(k)) } catch (_: Exception) {} }
    }

    // ---------------------------------------------------------------- Surface

    override fun surfaceCreated(holder: SurfaceHolder) {
        synchronized(surfaceLock) { surface = holder.surface; surfaceLock.notifyAll() }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        releaseDecoder()
        synchronized(surfaceLock) { surface = null }
    }

    private fun waitSurface(): Surface? {
        synchronized(surfaceLock) {
            var waited = 0
            while (surface == null && running && waited < 10000) {
                surfaceLock.wait(100); waited += 100
            }
            return surface
        }
    }

    // ---------------------------------------------------------------- Network

    private fun startServer() {
        Thread({
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress(Proto.PORT))
                server = ss
                while (running) {
                    val s = try { ss.accept() } catch (e: Exception) { if (!running) break else continue }
                    val old = channel
                    if (old != null) old.close()
                    Thread({ handleClient(s) }, "carlink-client").start()
                }
            } catch (_: Exception) {
            }
        }, "carlink-server").start()
    }

    private fun handleClient(s: Socket) {
        val ch: Channel
        try {
            s.tcpNoDelay = true
            ch = Channel(s)
        } catch (_: Exception) { return }
        channel = ch
        try {
            val dm = resources.displayMetrics
            val sw = maxOf(dm.widthPixels, root.width)
            val sh = maxOf(dm.heightPixels, root.height)
            ch.send(Proto.T_HELLO, Channel.ints(sw, sh, text = Build.MODEL ?: "Car"))
            while (running) {
                val (type, p) = ch.read()
                when (type) {
                    Proto.T_CONFIG -> {
                        val bb = ByteBuffer.wrap(p)
                        videoW = bb.int; videoH = bb.int
                        val name = Channel.textAfter(p, 8).ifBlank { "Phone" }
                        layoutVideo(videoW, videoH)
                        setConnected(name)
                        setupDecoder(videoW, videoH)
                    }
                    Proto.T_FRAME -> feed(p)
                    Proto.T_PING -> {}
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("IBRA-CARLINK", "receiver session ended: $e")
        } finally {
            ch.close()
            if (channel === ch) {
                channel = null
                releaseDecoder()
                setConnected(null)
            }
        }
    }

    private fun setupDecoder(w: Int, h: Int) {
        releaseDecoder()
        val surf = waitSurface() ?: return
        // Give the SurfaceView a moment to take its new size
        Thread.sleep(120)
        val d = openDecoder(w, h, surf)
        synchronized(decoderLock) { decoder = d }
        Thread({ drain(d) }, "carlink-render").start()
    }

    /** Try every H.264 decoder (hardware first), with and without low-latency mode. */
    private fun openDecoder(w: Int, h: Int, surf: Surface): MediaCodec {
        val mime = MediaFormat.MIMETYPE_VIDEO_AVC
        val infos = android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { !it.isEncoder && it.supportedTypes.any { t -> t.equals(mime, true) } }
            .sortedBy {
                val sw = if (Build.VERSION.SDK_INT >= 29) it.isSoftwareOnly
                         else it.name.startsWith("OMX.google.") || it.name.startsWith("c2.android.")
                if (sw) 1 else 0
            }
        var last: Exception? = null
        for (info in infos) for (lowLatency in listOf(true, false)) {
            if (lowLatency && Build.VERSION.SDK_INT < 30) continue
            var c: MediaCodec? = null
            try {
                val fmt = MediaFormat.createVideoFormat(mime, w, h)
                if (lowLatency) fmt.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
                c = MediaCodec.createByCodecName(info.name)
                c.configure(fmt, surf, null, 0)
                c.start()
                android.util.Log.i("IBRA-CARLINK", "decoder ${info.name} ${w}x$h lowLatency=$lowLatency")
                return c
            } catch (e: Exception) {
                android.util.Log.w("IBRA-CARLINK", "decoder ${info.name} lowLatency=$lowLatency failed: $e")
                try { c?.release() } catch (_: Exception) {}
                last = e
            }
        }
        throw last ?: IllegalStateException("no H.264 decoder")
    }

    private fun feed(p: ByteArray) {
        val d = decoder ?: return
        val bb = ByteBuffer.wrap(p)
        val flags = bb.int
        val pts = bb.long
        val len = p.size - 12
        try {
            var idx = -1
            var tries = 0
            while (idx < 0 && tries < 40 && decoder === d) {
                idx = d.dequeueInputBuffer(25_000); tries++
            }
            if (idx < 0) return
            val buf = d.getInputBuffer(idx) ?: return
            buf.clear()
            buf.put(p, 12, len)
            val codecFlags = if (flags and Proto.FLAG_CODEC_CONFIG != 0) MediaCodec.BUFFER_FLAG_CODEC_CONFIG else 0
            d.queueInputBuffer(idx, 0, len, pts, codecFlags)
        } catch (_: Exception) {
        }
    }

    private fun drain(d: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        while (running && decoder === d) {
            try {
                val idx = d.dequeueOutputBuffer(info, 20_000)
                if (idx >= 0) d.releaseOutputBuffer(idx, true)
            } catch (_: Exception) {
                break
            }
        }
    }

    private fun releaseDecoder() {
        val d: MediaCodec?
        synchronized(decoderLock) { d = decoder; decoder = null }
        if (d != null) {
            try { d.stop() } catch (_: Exception) {}
            try { d.release() } catch (_: Exception) {}
        }
    }

    // ---------------------------------------------------------------- Discovery

    private fun registerNsd() {
        try {
            val wifi = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
            multicastLock = wifi.createMulticastLock("carlink").apply { setReferenceCounted(false); acquire() }
        } catch (_: Exception) {}
        try {
            val info = NsdServiceInfo().apply {
                serviceName = "IBRA CARLINK - " + (Build.MODEL ?: "Car")
                serviceType = Proto.SERVICE_TYPE
                port = Proto.PORT
            }
            val l = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(i: NsdServiceInfo) {}
                override fun onRegistrationFailed(i: NsdServiceInfo, e: Int) {}
                override fun onServiceUnregistered(i: NsdServiceInfo) {}
                override fun onUnregistrationFailed(i: NsdServiceInfo, e: Int) {}
            }
            nsd = getSystemService(NSD_SERVICE) as NsdManager
            nsd?.registerService(info, NsdManager.PROTOCOL_DNS_SD, l)
            nsdListener = l
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        running = false
        try { nsdListener?.let { nsd?.unregisterService(it) } } catch (_: Exception) {}
        try { multicastLock?.release() } catch (_: Exception) {}
        try { server?.close() } catch (_: Exception) {}
        channel?.close()
        releaseDecoder()
        sendExec.shutdownNow()
        super.onDestroy()
    }
}
