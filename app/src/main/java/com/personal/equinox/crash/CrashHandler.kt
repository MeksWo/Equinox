package com.personal.equinox.crash

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.util.Log
import com.personal.equinox.BuildConfig
import java.io.File
import java.io.FileWriter
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.system.exitProcess

/**
 * Global uncaught exception handler that intercepts process termination,
 * records a diagnostic crash dump to persistent storage, and displays a
 * resilient recovery interface via [CrashActivity].
 */
object CrashHandler {
    private const val TAG = "EquinoxCrash"
    private var defaultHandler: Thread.UncaughtExceptionHandler? = null

    fun init(app: Application) {
        if (defaultHandler != null) return
        defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            handleCrash(app, thread, throwable)
        }
    }

    private fun handleCrash(app: Application, thread: Thread, throwable: Throwable) {
        val isCrashProcess = runCatching {
            val processName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Application.getProcessName()
            } else {
                File("/proc/self/cmdline").readText().trim('\u0000', ' ', '\n', '\r')
            }
            processName.endsWith(":crash")
        }.getOrDefault(false)

        if (isCrashProcess) {
            defaultHandler?.uncaughtException(thread, throwable)
            return
        }

        val sw = StringWriter()
        val pw = PrintWriter(sw)
        throwable.printStackTrace(pw)
        val stackTrace = sw.toString()

        val threadIdStr = try {
            thread.javaClass.getMethod("threadId").invoke(thread)?.toString() ?: thread.id.toString()
        } catch (_: Throwable) {
            @Suppress("DEPRECATION")
            thread.id.toString()
        }

        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val report = buildString {
            appendLine("=== EQUINOX FATAL CRASH REPORT ===")
            appendLine("Timestamp: $timestamp")
            appendLine("App Version: ${BuildConfig.VERSION_NAME} (code: ${BuildConfig.VERSION_CODE})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Android OS: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Thread: ${thread.name} (id: $threadIdStr)")
            appendLine("Exception: ${throwable::class.java.name}")
            appendLine("Message: ${throwable.message ?: "No error message"}")
            appendLine("\n--- FULL STACK TRACE ---")
            appendLine(stackTrace)
        }

        Log.e(TAG, report, throwable)

        // Write report to internal storage
        runCatching {
            val internalFile = File(app.filesDir, "crash_log.txt")
            FileWriter(internalFile, false).use { it.write(report) }
        }

        // Write report to external app files dir (accessible without root)
        runCatching {
            app.getExternalFilesDir(null)?.let { dir ->
                val externalFile = File(dir, "crash_log.txt")
                FileWriter(externalFile, false).use { it.write(report) }
            }
        }

        // Launch the isolated crash screen in its own process
        runCatching {
            val intent = Intent(app, CrashActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                putExtra(CrashActivity.EXTRA_CRASH_REPORT, report)
            }
            app.startActivity(intent)
        }

        try {
            Thread.sleep(300)
        } catch (_: InterruptedException) {}

        // Terminate the crashed process
        Process.killProcess(Process.myPid())
        exitProcess(10)
    }
}
