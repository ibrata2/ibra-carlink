package com.ibraprogram.carlink

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.util.Log
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Surface
import android.view.WindowManager
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer

/** Runs on the phone: captures the screen, encodes H.264 and streams it to the car screen. */
class CastService : BaseService() {

    private val main = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    @Volatile private var channel: Channel? = null
    @Volatile private var running = false
    @Volatile private var wantKeyFrame = false
    @Volatile private var sessionId = 0


    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCasting()
            return START_NOT_STICKY
        }
        if (intent == null || running) return START_NOT_STICKY

        startForegroundNow()

        val code = intent.getIntExtra(EXTRA_CODE, 0)
        @Suppress("DEPRECATION")
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33)
            intent.getParcelableExtra(EXTRA_DATA, Intent::class.java) else intent.getParcelableExtra(EXTRA_DATA)
        val host = intent.getStringExtra(EXTRA_HOST) ?: return START_NOT_STICKY
        if (data == null) { stopCasting(); return START_NOT_STICKY }

        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val mp = try { mpm.getMediaProjection(code, data) } catch (e: Exception) { null }
        if (mp == null) { report(null, e = "projection"); stopCasting(); return START_NOT_STICKY }
        projection = mp
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopCasting() }
        }, main)

        running = true
        val id = ++sessionId
        Thread({ session(host, id) }, "carlink-cast").start()
        return START_NOT_STICKY
    }

    private fun startForegroundNow() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CH, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW))
        }
        val stopPi = PendingIntent.getService(this, 1, Intent(this, CastService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val openPi = PendingIntent.getActivity(this, 2, Intent(this, SenderActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        @Suppress("DEPRECATION")
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CH) else Notification.Builder(this)
        val n = b.setSmallIcon(android.R.drawable.ic_menu_share)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notif_text))
            .setContentIntent(openPi)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, getString(R.string.tx_stop), stopPi).build())
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(1, n)
    }

    private fun realMetrics(): DisplayMetrics {
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
        return dm
    }

    /** Fit the phone screen inside the car screen, keep aspect, align to 16. */
    private fun videoSize(phoneW: Int, phoneH: Int, carW: Int, carH: Int): Pair<Int, Int> {
        var scale = minOf(carW.toFloat() / phoneW, carH.toFloat() / phoneH, 1f)
        // keep text readable on very small targets
        if (maxOf(phoneW, phoneH) * scale < 640) scale = minOf(640f / maxOf(phoneW, phoneH), 1f)
        fun a16(v: Float) = maxOf(160, (v.toInt() / 16) * 16)
        return a16(phoneW * scale) to a16(phoneH * scale)
    }

    private class Enc(val codec: MediaCodec, val input: Surface, val w: Int, val h: Int)

    private fun isSoftware(i: MediaCodecInfo): Boolean =
        if (Build.VERSION.SDK_INT >= 29) i.isSoftwareOnly
        else i.name.startsWith("OMX.google.") || i.name.startsWith("c2.android.")

    /** Round a size to what this encoder accepts. */
    private fun fit(caps: MediaCodecInfo.VideoCapabilities?, w0: Int, h0: Int): Pair<Int, Int> {
        if (caps == null) return w0 to h0
        val aw = maxOf(16, caps.widthAlignment); val ah = maxOf(16, caps.heightAlignment)
        fun al(v: Int, a: Int) = maxOf(a, (v / a) * a)
        var w = al(w0, aw); var h = al(h0, ah)
        val wr = caps.supportedWidths; val hr = caps.supportedHeights
        w = al(w.coerceIn(wr.lower, wr.upper), aw); h = al(h.coerceIn(hr.lower, hr.upper), ah)
        if (!caps.isSizeSupported(w, h)) {
            // keep aspect, try a few scales until the encoder accepts it
            for (f in floatArrayOf(1.25f, 1.5f, 2f, 0.8f, 0.6f)) {
                val tw = al((w0 * f).toInt(), aw); val th = al((h0 * f).toInt(), ah)
                if (caps.isSizeSupported(tw, th)) return tw to th
            }
        }
        return w to h
    }

    private fun format(w: Int, h: Int, variant: Int) =
        MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, (w * h * 10).coerceIn(2_000_000, 10_000_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, if (variant >= 2) 1 else 2)
            if (variant <= 1) setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000L)
            if (variant == 0 && Build.VERSION.SDK_INT >= 30) setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
        }

    /** Try every H.264 encoder (hardware first) with simpler settings until one starts. */
    private fun newEncoder(w0: Int, h0: Int): Enc {
        val mime = MediaFormat.MIMETYPE_VIDEO_AVC
        val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { it.isEncoder && it.supportedTypes.any { t -> t.equals(mime, true) } }
            .sortedBy { if (isSoftware(it)) 1 else 0 }
        var last: Exception? = null
        for (info in infos) {
            val caps = try { info.getCapabilitiesForType(mime).videoCapabilities } catch (_: Exception) { null }
            val (w, h) = fit(caps, w0, h0)
            for (variant in 0..2) {
                var c: MediaCodec? = null
                try {
                    c = MediaCodec.createByCodecName(info.name)
                    c.configure(format(w, h, variant), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    val input = c.createInputSurface()
                    c.start()
                    Log.i(TAG, "encoder ${info.name} ${w}x$h variant $variant")
                    return Enc(c, input, w, h)
                } catch (e: Exception) {
                    Log.w(TAG, "encoder ${info.name} ${w}x$h variant $variant failed: $e")
                    try { c?.release() } catch (_: Exception) {}
                    last = e
                }
            }
        }
        throw last ?: IllegalStateException("no H.264 encoder")
    }

    private fun session(host: String, id: Int) {
        var sock: Socket? = null
        try {
            sock = Socket()
            sock.connect(InetSocketAddress(host, Proto.PORT), 6000)
            sock.tcpNoDelay = true
            sock.sendBufferSize = 512 * 1024
            val ch = Channel(sock)
            channel = ch

            val (t, hello) = ch.read()
            if (t != Proto.T_HELLO) throw IllegalStateException("bad hello")
            val hb = ByteBuffer.wrap(hello)
            val cw = hb.int
            val chh = hb.int
            val carName = Channel.textAfter(hello, 8).ifBlank { host }
            val carLong = maxOf(cw, chh); val carShort = minOf(cw, chh)
            report(carName, null)

            Thread({ readControl(ch) }, "carlink-control").start()

            val phoneName = (Build.MANUFACTURER ?: "") + " " + (Build.MODEL ?: "")
            while (running) {
                val dm = realMetrics()
                val landscape = dm.widthPixels > dm.heightPixels
                // car screen is used in its landscape orientation
                val (w0, h0) = videoSize(dm.widthPixels, dm.heightPixels, carLong, carShort)
                val e = newEncoder(w0, h0)
                val enc = e.codec; val input = e.input; val vw = e.w; val vh = e.h

                val vd = display
                if (vd == null) {
                    display = projection!!.createVirtualDisplay("IBRA CARLINK", vw, vh, dm.densityDpi,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, input, null, null)
                } else {
                    vd.resize(vw, vh, dm.densityDpi)
                    vd.setSurface(input)
                }

                ch.send(Proto.T_CONFIG, Channel.ints(vw, vh, text = phoneName.trim()))

                val info = MediaCodec.BufferInfo()
                var lastCheck = System.currentTimeMillis()
                var lastPing = lastCheck
                while (running) {
                    if (wantKeyFrame) {
                        wantKeyFrame = false
                        try { enc.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }) } catch (_: Exception) {}
                    }
                    val idx = enc.dequeueOutputBuffer(info, 50_000)
                    if (idx >= 0) {
                        val buf = enc.getOutputBuffer(idx)
                        if (buf != null && info.size > 0) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            var f = 0
                            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) f = f or Proto.FLAG_CODEC_CONFIG
                            if (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0) f = f or Proto.FLAG_KEY_FRAME
                            ch.sendFrame(f, info.presentationTimeUs, buf, info.size)
                        }
                        enc.releaseOutputBuffer(idx, false)
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastPing > 2000) { ch.send(Proto.T_PING, ByteArray(0)); lastPing = now }
                    if (now - lastCheck > 600) {
                        lastCheck = now
                        val m = realMetrics()
                        if ((m.widthPixels > m.heightPixels) != landscape) break // rotated: rebuild encoder
                    }
                }
                try { enc.stop() } catch (_: Exception) {}
                try { enc.release() } catch (_: Exception) {}
                try { input.release() } catch (_: Exception) {}
            }
        } catch (e: Exception) {
            Log.e(TAG, "cast session failed", e)
            if (running) report(null, e.message ?: e.javaClass.simpleName)
        } finally {
            try { sock?.close() } catch (_: Exception) {}
            main.post { if (id == sessionId) stopCasting() }
        }
    }

    private fun readControl(ch: Channel) {
        try {
            while (running) {
                val (t, p) = ch.read()
                when (t) {
                    Proto.T_TOUCH -> {
                        val bb = ByteBuffer.wrap(p)
                        val action = bb.int; val x = bb.float; val y = bb.float
                        val dm = realMetrics()
                        ControlService.instance?.onTouch(action, x * dm.widthPixels, y * dm.heightPixels)
                    }
                    Proto.T_KEY -> ControlService.instance?.onKey(ByteBuffer.wrap(p).int)
                    Proto.T_SYNC -> wantKeyFrame = true
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun report(connectedTo: String?, e: String?) {
        main.post {
            status = connectedTo
            lastError = e
            listener?.invoke()
        }
    }

    private fun stopCasting() {
        if (!running && projection == null) { stopSelf(); return }
        running = false
        channel?.close()
        channel = null
        try { display?.release() } catch (_: Exception) {}
        display = null
        try { projection?.stop() } catch (_: Exception) {}
        projection = null
        status = null
        listener?.invoke()
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        running = false
        channel?.close()
        super.onDestroy()
    }

    companion object {
        const val TAG = "IBRA-CARLINK"
        const val CH = "cast"
        const val ACTION_STOP = "stop"
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val EXTRA_HOST = "host"

        /** Name of the car screen we are casting to, or null. Main thread only. */
        var status: String? = null
        var lastError: String? = null
        var listener: (() -> Unit)? = null
    }
}
