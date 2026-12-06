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

    /** Background that shows a white frame when focused with a TV remote. */
    fun focusBg(c: Context, color: Int, strokeColor: Int = 0, radius: Int = 14): android.graphics.drawable.StateListDrawable =
        android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), bg(c, if (color == Color.TRANSPARENT) Color.argb(90, 255, 255, 255) else color, radius, 3, Color.WHITE))
            addState(intArrayOf(android.R.attr.state_pressed), bg(c, RED_DARK, radius))
            addState(intArrayOf(), if (strokeColor != 0) bg(c, color, radius, 1, strokeColor) else bg(c, color, radius))
        }

    fun badge(c: Context, s: CharSequence): TextView =
        text(c, s, 13f, Color.WHITE, true).apply {
            background = bg(c, RED_DARK, 10)
            setPadding(dp(c, 10), dp(c, 3), dp(c, 10), dp(c, 3))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(c, 4) }
        }

    fun button(c: Context, s: CharSequence, primary: Boolean = true, onClick: () -> Unit): Button =
        Button(c).apply {
            text = s
            isAllCaps = false
            textSize = 16f
            setTextColor(Color.WHITE)
            isFocusable = true
            background = if (primary) focusBg(c, RED) else focusBg(c, CARD, RED_DARK)
            setPadding(dp(c, 18), dp(c, 12), dp(c, 18), dp(c, 12))
            setOnClickListener { onClick() }
        }

    fun card(c: Context, title: String, desc: String, onClick: () -> Unit): LinearLayout =
        LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = focusBg(c, CARD, RED_DARK, 18)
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
            addView(badge(a, a.getString(R.string.edition_label)))
            addView(text(a, a.getString(R.string.about_body, ver), 15f, Color.WHITE), lp(a, 10))
            if (Iphone.supported) addView(text(a, a.getString(R.string.iphone_credit), 12f, MUTED), lp(a, 8))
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
            addView(button(a, a.getString(R.string.lang_switch), false) {
                Lang.set(a, if (Lang.code(a) == "ar") "en" else "ar")
            }, lp(a, 8))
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
