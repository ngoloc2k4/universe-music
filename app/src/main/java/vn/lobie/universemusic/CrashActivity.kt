package vn.lobie.universemusic

import android.app.Activity
import android.content.ActivityNotFoundException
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
import android.widget.Toast
import cat.ereza.customactivityoncrash.CustomActivityOnCrash

class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val stack = CustomActivityOnCrash.getStackTraceFromIntent(intent)
            ?: "Unknown error"
        // The library's own details string: build version, current
        // date, device, OS version, stack trace and user actions.
        // Hand-building it here dropped the date and user actions
        // that the default error screen used to copy.
        val fullLog =
            CustomActivityOnCrash.getAllErrorDetailsFromIntent(this, intent)
        val config = CustomActivityOnCrash.getConfigFromIntent(intent)
        val padding = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
        }
        root.addView(Button(this).apply {
            text = "Kiểm tra bản cập nhật"
            setOnClickListener {
                val url =
                    "https://github.com/ngoloc2k4/universe-music/releases/tag/beta"
                try {
                    startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    )
                } catch (e: ActivityNotFoundException) {
                    // No browser on this device: crashing inside the
                    // crash screen would lose the update path and
                    // the log. Copy the link instead.
                    val clipboard =
                        getSystemService(Context.CLIPBOARD_SERVICE)
                            as ClipboardManager
                    clipboard.setPrimaryClip(
                        ClipData.newPlainText("beta", url)
                    )
                    Toast.makeText(
                        this@CrashActivity,
                        "Không mở được trình duyệt, đã sao chép link bản beta",
                        Toast.LENGTH_LONG
                    ).show()
                }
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
            setOnClickListener {
                // finish() alone leaves the error process (and any
                // half-initialised app state in it) alive; the
                // library default also kills the process.
                if (config != null) {
                    CustomActivityOnCrash.closeApplication(
                        this@CrashActivity, config
                    )
                } else {
                    finish()
                }
            }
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
