package com.kerohazem.kerodownload

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.MediaController
import android.widget.VideoView

class PlayerActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val vv = VideoView(this)
        val root = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
        root.addView(vv, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        setContentView(root)
        val mc = MediaController(this); mc.setAnchorView(vv)
        vv.setMediaController(mc)
        vv.setVideoURI(intent.data)
        vv.setOnPreparedListener { it.start() }
        vv.setOnErrorListener { _, _, _ -> android.widget.Toast.makeText(this, "تعذر التشغيل", android.widget.Toast.LENGTH_SHORT).show(); finish(); true }
    }
}
