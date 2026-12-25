package vn.lobie.universemusic

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import cat.ereza.customactivityoncrash.CustomActivityOnCrash

class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val stack = CustomActivityOnCrash.getStackTraceFromIntent(intent)
            ?: "Unknown error"
        val fullLog = buildString {
            appendLine("Build version: ${BuildConfig.VERSION_NAME}")
            appendLine("Device: ${Build.MODEL}")
            appendLine(
                "OS version: Android ${Build.VERSION.RELEASE} " +
                    "(SDK ${Build.VERSION.SDK_INT})"
            )
            appendLine()
            appendLine("Stack trace:")
            append(stack)
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }
        root.addView(Button(this).apply {
            text = "Kiểm tra bản cập nhật"
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(
                    "https://github.com/ngoloc2k4/universe-music/releases/tag/beta"
                )))
            }
        })
        root.addView(Button(this).apply {
            text = "Sao chép nhật ký"
            setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE)
                    as ClipboardManager
                clipboard.setPrimaryClip(
                    ClipData.newPlainText("log", fullLog)
                )
                Toast.makeText(
                    this@CrashActivity, "Đã sao chép nhật ký",
                    Toast.LENGTH_SHORT
                ).show()
            }
        })
        root.addView(Button(this).apply {
            text = "Đóng"
            setOnClickListener { finish() }
        })
        root.addView(ScrollView(this).apply {
            addView(TextView(this@CrashActivity).apply {
                text = "Chi tiết lỗi\n\n$stack"
                textSize = 13f
            })
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
    }
}
