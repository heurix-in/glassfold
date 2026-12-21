package com.heurix.glassfold.data

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * If the app ever closes because of an error, the details are written to a small file inside the app's own
 * storage. The next time the app opens it shows a strip offering to send those details, so the cause can be
 * fixed even when it only happens on one phone. Nothing leaves the phone unless the person taps Send.
 */
object CrashLog {
    private const val FILE = "last-crash.txt"

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                val version = runCatching {
                    app.packageManager.getPackageInfo(app.packageName, 0).versionName
                }.getOrNull() ?: "?"
                val text = buildString {
                    appendLine("Gallery X $version crash report")
                    appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
                    appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                    appendLine("Thread: ${thread.name}")
                    appendLine()
                    append(sw.toString().take(12000))
                }
                File(app.filesDir, FILE).writeText(text)
            }
            before?.uncaughtException(thread, e)
        }
    }

    fun pending(ctx: Context): String? = runCatching {
        File(ctx.filesDir, FILE).takeIf { it.exists() }?.readText()
    }.getOrNull()

    fun dismiss(ctx: Context) {
        runCatching { File(ctx.filesDir, FILE).delete() }
    }
}
