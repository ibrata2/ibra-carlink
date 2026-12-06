package com.ibraprogram.carlink

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView

class MainActivity : Activity() {

    private val prefs by lazy { getSharedPreferences("carlink", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Auto-open remembered mode (unless we came back from "change mode")
        if (!intent.getBooleanExtra(EXTRA_CHOOSE, false)) {
            when (prefs.getString(KEY_MODE, null)) {
                MODE_CAR -> { startActivity(Intent(this, ReceiverActivity::class.java)); finish(); return }
                MODE_PHONE -> { startActivity(Intent(this, SenderActivity::class.java)); finish(); return }
            }
        }

        val remember = CheckBox(this).apply {
            text = getString(R.string.remember)
            setTextColor(Ui.MUTED)
            buttonTintList = android.content.res.ColorStateList.valueOf(Ui.RED)
            isChecked = prefs.getString(KEY_MODE, null) != null
        }

        fun go(mode: String, cls: Class<*>) {
            prefs.edit().putString(KEY_MODE, if (remember.isChecked) mode else null).apply()
            startActivity(Intent(this, cls))
            finish()
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 20), Ui.dp(context, 24), Ui.dp(context, 20), Ui.dp(context, 24))
        }
        root.addView(ImageView(this).apply {
            setImageResource(R.drawable.logo)
            adjustViewBounds = true
        }, LinearLayout.LayoutParams(Ui.dp(this, 120), Ui.dp(this, 120)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        root.addView(Ui.text(this, getString(R.string.app_name), 26f, Ui.RED, true).also { Ui.centered(it) }, Ui.lp(this, 10))
        root.addView(Ui.text(this, getString(R.string.tagline), 15f, Ui.MUTED).also { Ui.centered(it) }, Ui.lp(this, 2))

        root.addView(Ui.card(this, getString(R.string.mode_car), getString(R.string.mode_car_desc)) {
            go(MODE_CAR, ReceiverActivity::class.java)
        }, Ui.lp(this, 22))
        root.addView(Ui.card(this, getString(R.string.mode_phone), getString(R.string.mode_phone_desc)) {
            go(MODE_PHONE, SenderActivity::class.java)
        }, Ui.lp(this, 12))
        root.addView(Ui.card(this, getString(R.string.mode_iphone), getString(R.string.mode_iphone_desc)) {
            AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.iphone_title)
                .setMessage(R.string.iphone_body)
                .setPositiveButton(R.string.close, null)
                .show()
        }, Ui.lp(this, 12))

        root.addView(remember, Ui.lp(this, 16))
        root.addView(Ui.button(this, getString(R.string.up_check), false) { Updater.checkNow(this) }, Ui.lp(this, 12))
        root.addView(Ui.button(this, getString(R.string.about), false) { Ui.showAbout(this) }, Ui.lp(this, 8))

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
        Updater.autoCheck(this)
    }

    override fun onResume() {
        super.onResume()
        Updater.resume(this)
    }

    companion object {
        const val KEY_MODE = "mode"
        const val MODE_CAR = "car"
        const val MODE_PHONE = "phone"
        const val EXTRA_CHOOSE = "choose"

        fun chooseAgain(a: Activity) {
            a.getSharedPreferences("carlink", MODE_PRIVATE).edit().remove(KEY_MODE).apply()
            a.startActivity(Intent(a, MainActivity::class.java).putExtra(EXTRA_CHOOSE, true))
            a.finish()
        }
    }
}
