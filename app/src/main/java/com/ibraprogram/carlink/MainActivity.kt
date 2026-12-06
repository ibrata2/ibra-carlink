package com.ibraprogram.carlink

import android.content.Intent
import android.os.Bundle

/** Launcher entry: every edition opens its own screen directly. */
class MainActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val target = if (Edition.isReceiver) ReceiverActivity::class.java else SenderActivity::class.java
        startActivity(Intent(this, target).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION))
        finish()
    }
}
