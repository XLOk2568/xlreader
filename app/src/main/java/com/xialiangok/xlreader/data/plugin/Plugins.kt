package com.xialiangok.xlreader.data.plugin

import android.content.Context
import com.xialiangok.xlreader.data.file.appDataDir
import java.io.File

/** 插件目录名: 放在 app 私有 data 目录下, 和设置 / 历史这些文件并列. */
const val PLUGINS_DIR_NAME = "plugins"

/**
 * 插件目录 (`/data/user/0/<包名>/plugins`).
 *
 * 不存在就建; 建不出来时返回的仍然是不存在的目录, 调用方按拷贝失败提示.
 */
fun pluginsDir(context: Context): File =
    File(appDataDir(context), PLUGINS_DIR_NAME).apply { if (!exists()) mkdirs() }
