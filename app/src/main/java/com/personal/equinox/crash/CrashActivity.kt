package com.personal.equinox.crash

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.personal.equinox.MainActivity

/**
 * Isolated crash diagnostic activity that runs in an independent `:crash` process.
 * Constructed entirely with Android framework views so that it remains 100% resilient
 * even if Jetpack Compose or theme engines fail.
 */
class CrashActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_CRASH_REPORT = "extra_crash_report"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val report = intent.getStringExtra(EXTRA_CRASH_REPORT) ?: "Unknown crash details"

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#121212"))
            setPadding(48, 64, 48, 48)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }

        val titleView = TextView(this).apply {
            text = "Equinox Mengalami Masalah (Crash)"
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, 16)
        }
        rootLayout.addView(titleView)

        val subtitleView = TextView(this).apply {
            text = "Aplikasi mendeteksi error tak terduga. Salin detail laporan di bawah atau reset preferensi bahasa jika terjadi setelah penggantian bahasa."
            setTextColor(Color.parseColor("#BBBBBB"))
            textSize = 13f
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, 28)
        }
        rootLayout.addView(subtitleView)

        val buttonBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 20)
        }

        val copyButton = Button(this).apply {
            text = "Salin Log"
            setBackgroundColor(Color.parseColor("#2A2A2A"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Equinox Crash Log", report))
                Toast.makeText(this@CrashActivity, "Log berhasil disalin ke clipboard", Toast.LENGTH_SHORT).show()
            }
        }
        buttonBar.addView(copyButton)

        val spacer = android.view.View(this).apply {
            layoutParams = LinearLayout.LayoutParams(24, 1)
        }
        buttonBar.addView(spacer)

        val restartButton = Button(this).apply {
            text = "Buka Ulang"
            setBackgroundColor(Color.parseColor("#FFFFFF"))
            setTextColor(Color.BLACK)
            setOnClickListener {
                val restartIntent = Intent(this@CrashActivity, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                startActivity(restartIntent)
                finish()
            }
        }
        buttonBar.addView(restartButton)

        rootLayout.addView(buttonBar)

        val resetSettingsButton = Button(this).apply {
            text = "Reset Preferensi Bahasa & Buka Ulang"
            setBackgroundColor(Color.parseColor("#3B1B1B"))
            setTextColor(Color.parseColor("#FF8888"))
            setOnClickListener {
                runCatching {
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
                }
                Toast.makeText(this@CrashActivity, "Preferensi bahasa direset", Toast.LENGTH_SHORT).show()
                val restartIntent = Intent(this@CrashActivity, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                startActivity(restartIntent)
                finish()
            }
        }
        rootLayout.addView(resetSettingsButton)

        val logScrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f,
            ).apply {
                setMargins(0, 24, 0, 0)
            }
            setBackgroundColor(Color.parseColor("#1C1C1C"))
            setPadding(24, 24, 24, 24)
        }

        val logView = TextView(this).apply {
            text = report
            setTextColor(Color.parseColor("#00FF66"))
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        logScrollView.addView(logView)
        rootLayout.addView(logScrollView)

        setContentView(rootLayout)
    }
}
