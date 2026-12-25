package vn.lobie.universemusic

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import cat.ereza.customactivityoncrash.CustomActivityOnCrash

class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val stack = CustomActivityOnCrash.getStackTraceFromIntent(intent)
            ?: "Unknown error"
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }
        layout.addView(TextView(this).apply {
            text = "Chi tiết lỗi\n\n$stack"
            textSize = 13f
        })
        layout.addView(Button(this).apply {
            text = "Kiểm tra bản cập nhật"
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(
                    "https://github.com/ngoloc2k4/universe-music/releases/tag/beta"
                )))
            }
        })
        layout.addView(Button(this).apply {
            text = "Sao chép nhật ký"
            setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE)
                    as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("log", stack))
            }
        })
        layout.addView(Button(this).apply {
            text = "Đóng"
            setOnClickListener { finish() }
        })
        setContentView(ScrollView(this).apply { addView(layout) })
    }
}
