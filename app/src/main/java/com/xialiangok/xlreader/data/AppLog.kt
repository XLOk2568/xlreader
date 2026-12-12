package com.xialiangok.xlreader.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 排查用的日志, 落在应用私有 data 目录根部的 `log.txt` (数据目录页里能直接看到).
 *
 * 为什么写文件而不是 logcat: 手表上不方便连 adb, 用户自己就能打开 data 目录看.
 * 写入是同步的, 崩溃前也要能落盘; 超过 [MAX_LOG_BYTES] 就先清空, 免得无限变长.
 */
const val APP_LOG_NAME = "log.txt"

/** 日志文件最大长度, 超过就清空重来. */
private const val MAX_LOG_BYTES = 256 * 1024L

/** 追加一行普通日志. */
fun appendAppLog(context: Context, message: String) {
    appendRaw(context, message)
}

/** 追加一条异常日志 (带完整堆栈). */
fun appendAppLog(context: Context, tag: String, throwable: Throwable) {
    appendRaw(context, "$tag\n${throwable.stackTraceToString()}")
}

/** 真正写文件的那一步; 自己再出错就什么都不做, 不能把排查工具变成新的崩溃源. */
private fun appendRaw(context: Context, body: String) {
    runCatching {
        val file = File(context.applicationContext.dataDir, APP_LOG_NAME)
        if (file.length() > MAX_LOG_BYTES) file.delete()
        val time = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        file.appendText("[$time] $body\n")
    }
}
