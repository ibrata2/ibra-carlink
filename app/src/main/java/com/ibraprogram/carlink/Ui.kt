package com.ibraprogram.carlink

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

object Ui {
    val RED = Color.parseColor("#E50914")
    val RED_DARK = Color.parseColor("#8A0610")
    val BG = Color.parseColor("#0A0A0A")
    val CARD = Color.parseColor("#171717")
    val MUTED = Color.parseColor("#B8B8B8")

    fun dp(c: Context, v: Number): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), c.resources.displayMetrics).toInt()

    fun bg(c: Context, color: Int, radius: Int = 18, stroke: Int = 0, strokeColor: Int = RED) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(c, radius).toFloat()
            if (stroke > 0) setStroke(dp(c, stroke), strokeColor)
        }

    fun text(c: Context, s: CharSequence, size: Float = 16f, color: Int = Color.WHITE, bold: Boolean = false): TextView =
        TextView(c).apply {
            text = s
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        }

    fun button(c: Context, s: CharSequence, primary: Boolean = true, onClick: () -> Unit): Button =
        Button(c).apply {
            text = s
            isAllCaps = false
            textSize = 16f
            setTextColor(Color.WHITE)
            background = if (primary) bg(c, RED, 14) else bg(c, CARD, 14, 1, RED_DARK)
            setPadding(dp(c, 18), dp(c, 12), dp(c, 18), dp(c, 12))
            setOnClickListener { onClick() }
        }

    fun card(c: Context, title: String, desc: String, onClick: () -> Unit): LinearLayout =
        LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = bg(c, CARD, 18, 1, RED_DARK)
            setPadding(dp(c, 18), dp(c, 16), dp(c, 18), dp(c, 16))
            isClickable = true
            isFocusable = true
            addView(text(c, title, 19f, Color.WHITE, true))
            addView(text(c, desc, 14f, MUTED).apply { setPadding(0, dp(c, 4), 0, 0) })
            setOnClickListener { onClick() }
        }

    fun lp(c: Context, top: Int = 12): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(c, top) }

    fun open(a: Activity, url: String) {
        try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
    }

    fun showAbout(a: Activity) {
        val ver = try { a.packageManager.getPackageInfo(a.packageName, 0).versionName } catch (_: Exception) { "" }
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(a, 22), dp(a, 18), dp(a, 22), dp(a, 8))
            addView(text(a, a.getString(R.string.about_body, ver), 15f, Color.WHITE))
            addView(button(a, a.getString(R.string.open_site)) { open(a, "https://ibraprogram.netlify.app/") }, lp(a, 16))
            addView(button(a, a.getString(R.string.open_telegram), false) { open(a, "https://t.me/ibraprogram") }, lp(a, 8))
            addView(button(a, a.getString(R.string.open_tiktok), false) { open(a, "https://www.tiktok.com/@ibraprogram") }, lp(a, 8))
            addView(button(a, a.getString(R.string.up_check)) { Updater.checkNow(a) }, lp(a, 16))
            addView(android.widget.CheckBox(a).apply {
                text = a.getString(R.string.up_auto)
                setTextColor(MUTED)
                buttonTintList = android.content.res.ColorStateList.valueOf(RED)
                isChecked = Updater.autoEnabled(a)
                setOnCheckedChangeListener { _, on -> Updater.setAuto(a, on) }
            }, lp(a, 6))
        }
        AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.about_title)
            .setView(box)
            .setPositiveButton(R.string.close, null)
            .show()
    }

    fun centered(v: View) {
        if (v is TextView) v.gravity = Gravity.CENTER
    }
}
