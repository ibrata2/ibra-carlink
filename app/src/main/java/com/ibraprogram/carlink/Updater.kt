package com.ibraprogram.carlink

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Checks GitHub releases for a newer IBRA CARLINK, downloads the APK and opens the installer.
 */
object Updater {
    private const val API = "https://api.github.com/repos/ibrata2/ibra-carlink/releases/latest"
    private const val PAGE = "https://github.com/ibrata2/ibra-carlink/releases/latest"
    private const val AUTO_INTERVAL_MS = 6 * 60 * 60 * 1000L

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var busy = false
    private var pendingInstall: Uri? = null

    data class Release(val version: String, val notes: String, val apkUrl: String?)

    private fun prefs(c: Context) = c.getSharedPreferences("carlink", Context.MODE_PRIVATE)

    fun autoEnabled(c: Context) = prefs(c).getBoolean("auto_update", true)
    fun setAuto(c: Context, on: Boolean) = prefs(c).edit().putBoolean("auto_update", on).apply()

    fun currentVersion(c: Context): String =
        try { c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "0" } catch (_: Exception) { "0" }

    /** Silent check on launch (at most every 6 hours). */
    fun autoCheck(a: Activity) {
        val p = prefs(a)
        val now = System.currentTimeMillis()
        if (now - p.getLong("last_check", 0) < AUTO_INTERVAL_MS) return
        p.edit().putLong("last_check", now).apply()
        check(a, manual = false)
    }

    /** "Search for the latest version" button. */
    fun checkNow(a: Activity) {
        prefs(a).edit().putLong("last_check", System.currentTimeMillis()).apply()
        check(a, manual = true)
    }

    private fun check(a: Activity, manual: Boolean) {
        if (busy) return
        busy = true
        val waiting = if (manual) progressDialog(a, a.getString(R.string.up_checking), indeterminate = true) else null
        Thread {
            val rel = try { fetch() } catch (_: Exception) { null }
            main.post {
                busy = false
                waiting?.first?.dismiss()
                if (a.isFinishing) return@post
                val cur = currentVersion(a)
                when {
                    rel == null -> if (manual) toast(a, a.getString(R.string.up_failed))
                    newer(rel.version, cur) -> {
                        if (!manual && autoEnabled(a) && rel.apkUrl != null) download(a, rel)
                        else offer(a, rel, cur)
                    }
                    else -> if (manual) {
                        AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle(R.string.up_title)
                            .setMessage(a.getString(R.string.up_latest, cur))
                            .setPositiveButton(R.string.close, null)
                            .show()
                    }
                }
            }
        }.start()
    }

    private fun fetch(): Release {
        val con = URL(API).openConnection() as HttpURLConnection
        con.connectTimeout = 10000
        con.readTimeout = 15000
        con.setRequestProperty("Accept", "application/vnd.github+json")
        con.setRequestProperty("User-Agent", "IBRA-CARLINK")
        try {
            val body = con.inputStream.bufferedReader().use { it.readText() }
            val j = JSONObject(body)
            val tag = j.optString("tag_name").removePrefix("v").removePrefix("V")
            var apk: String? = null
            val assets = j.optJSONArray("assets")
            if (assets != null) for (i in 0 until assets.length()) {
                val o = assets.getJSONObject(i)
                // only the APK of this edition (car / tv / phone)
                if (o.optString("name").equals(Edition.apkName, true)) { apk = o.optString("browser_download_url"); break }
            }
            return Release(tag, j.optString("body"), apk)
        } finally {
            con.disconnect()
        }
    }

    /** true when [remote] is a higher version than [local] (1.2.10 > 1.2.9). */
    fun newer(remote: String, local: String): Boolean {
        fun parts(v: String) = v.split('.', '-', ' ').map { s -> s.filter { it.isDigit() }.toIntOrNull() ?: 0 }
        val r = parts(remote); val l = parts(local)
        for (i in 0 until maxOf(r.size, l.size)) {
            val x = r.getOrElse(i) { 0 }; val y = l.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun offer(a: Activity, rel: Release, cur: String) {
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(a, 22), Ui.dp(a, 12), Ui.dp(a, 22), 0)
            addView(Ui.text(a, a.getString(R.string.up_found, rel.version, cur), 16f, android.graphics.Color.WHITE, true))
            val notes = rel.notes.trim()
            if (notes.isNotEmpty()) addView(Ui.text(a, notes.take(900), 14f, Ui.MUTED), Ui.lp(a, 10))
        }
        val auto = CheckBox(a).apply {
            text = a.getString(R.string.up_auto)
            setTextColor(Ui.MUTED)
            buttonTintList = android.content.res.ColorStateList.valueOf(Ui.RED)
            isChecked = autoEnabled(a)
            setOnCheckedChangeListener { _, on -> setAuto(a, on) }
        }
        box.addView(auto, Ui.lp(a, 10))
        AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.up_title)
            .setView(box)
            .setPositiveButton(R.string.up_now) { _, _ ->
                if (rel.apkUrl != null) download(a, rel) else Ui.open(a, PAGE)
            }
            .setNegativeButton(R.string.up_later, null)
            .show()
    }

    private fun download(a: Activity, rel: Release) {
        val url = rel.apkUrl ?: return
        val dm = a.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val name = "IBRA-CARLINK-${rel.version}.apk"
        try { a.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.listFiles()?.forEach { if (it.name.endsWith(".apk")) it.delete() } } catch (_: Exception) {}
        val req = DownloadManager.Request(Uri.parse(url))
            .setTitle("IBRA CARLINK ${rel.version}")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationInExternalFilesDir(a, Environment.DIRECTORY_DOWNLOADS, name)
        val id = try { dm.enqueue(req) } catch (e: Exception) { toast(a, a.getString(R.string.up_failed)); return }

        val (dlg, views) = progressDialog(a, a.getString(R.string.up_downloading, rel.version), indeterminate = false)
        val (bar, label) = views
        val poll = object : Runnable {
            override fun run() {
                val c = dm.query(DownloadManager.Query().setFilterById(id))
                if (c == null || !c.moveToFirst()) { c?.close(); dlg.dismiss(); toast(a, a.getString(R.string.up_failed)); return }
                val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                c.close()
                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        dlg.dismiss()
                        val uri = dm.getUriForDownloadedFile(id)
                        if (uri != null) install(a, uri) else toast(a, a.getString(R.string.up_failed))
                    }
                    DownloadManager.STATUS_FAILED -> { dlg.dismiss(); toast(a, a.getString(R.string.up_failed)) }
                    else -> {
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt()
                            bar.progress = pct
                            label.text = "$pct%  ·  ${done / 1024 / 1024}/${total / 1024 / 1024} MB"
                        }
                        if (dlg.isShowing) main.postDelayed(this, 400)
                    }
                }
            }
        }
        main.postDelayed(poll, 300)
    }

    private fun install(a: Activity, uri: Uri) {
        if (Build.VERSION.SDK_INT >= 26 && !a.packageManager.canRequestPackageInstalls()) {
            pendingInstall = uri
            AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.up_title)
                .setMessage(R.string.up_allow_install)
                .setPositiveButton(R.string.tx_open_settings) { _, _ ->
                    try {
                        a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.packageName)))
                    } catch (_: Exception) {}
                }
                .setNegativeButton(R.string.up_later, null)
                .show()
            return
        }
        pendingInstall = null
        try {
            a.startActivity(Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            toast(a, a.getString(R.string.up_failed))
        }
    }

    /** Call from onResume: finishes an install that waited for the "unknown apps" permission. */
    fun resume(a: Activity) {
        val uri = pendingInstall ?: return
        if (Build.VERSION.SDK_INT >= 26 && a.packageManager.canRequestPackageInstalls()) install(a, uri)
    }

    private fun progressDialog(a: Activity, title: String, indeterminate: Boolean): Pair<AlertDialog, Pair<ProgressBar, TextView>> {
        val bar = ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = indeterminate
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(Ui.RED)
            indeterminateTintList = android.content.res.ColorStateList.valueOf(Ui.RED)
        }
        val label = Ui.text(a, "", 14f, Ui.MUTED)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(a, 22), Ui.dp(a, 16), Ui.dp(a, 22), Ui.dp(a, 8))
            addView(bar)
            addView(label, Ui.lp(a, 6))
        }
        val d = AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(title)
            .setView(box)
            .setCancelable(true)
            .show()
        return d to (bar to label)
    }

    private fun toast(a: Activity, s: String) = Toast.makeText(a, s, Toast.LENGTH_LONG).show()
}
