package com.qingyou.swpu

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * 全局崩溃捕获：堆栈写入 files/crash_last.txt（自动脱敏会话 Cookie），下次启动由 AppRoot 弹窗展示。
 */
object CrashGuard : Thread.UncaughtExceptionHandler {
    private const val FILE_NAME = "crash_last.txt"
    private var defaultHandler: Thread.UncaughtExceptionHandler? = null

    fun install(app: QingYouApplication) {
        defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler(this)
    }

    fun lastCrashFile(app: QingYouApplication): File = File(app.filesDir, FILE_NAME)

    fun clear(app: QingYouApplication) {
        runCatching { lastCrashFile(app).delete() }
    }

    internal fun redactSensitive(raw: String): String =
        raw
            .replace(Regex("""(?i)(Cookie\s*:\s*)[^\r\n]+"""), "$1[REDACTED]")
            .replace(Regex("""(?i)(JSESSIONID|_WEU|CASTGC|MOD_AUTH_CAS|route)\s*=\s*[^;\s\r\n]+"""), "$1=[REDACTED]")

    override fun uncaughtException(t: Thread, e: Throwable) {
        runCatching {
            val sw = StringWriter()
            e.printStackTrace(PrintWriter(sw))
            val app = QingYouApplication.instance
            val sanitized = redactSensitive(sw.toString())
            lastCrashFile(app).writeText(
                buildString {
                    appendLine("time=${System.currentTimeMillis()}")
                    appendLine("thread=${t.name}")
                    appendLine(sanitized)
                },
            )
        }
        defaultHandler?.uncaughtException(t, e)
    }
}
