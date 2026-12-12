package com.xialiangok.xlreader.data.plugin

import android.content.Context
import java.io.File

/**
 * 跑一个已经装好的插件.
 *
 * 入口脚本在 QuickJS 的线程里读, 不占主线程; 脚本抛出的异常原样往上抛,
 * 由界面层换成一句用户能看懂的提示.
 *
 * @param context     用来拿包名 / Toast, 内部只留 applicationContext.
 * @param plugin      要跑的插件.
 * @param currentDir  当前活动的目录, 脚本里是 `xlreader.getCurrentDir()`.
 * @param selectedFiles 当前选中的文件, 脚本里是 `xlreader.getSelectedFilesJson()`.
 * @param confirms    确认框桥, 插件调用 `xlreader.confirm()` 时用.
 */
suspend fun runInstalledPlugin(
  context: Context,
  plugin: InstalledPlugin,
  currentDir: File,
  selectedFiles: List<File>,
  confirms: PluginConfirmController,
): Any? {
  val entry = plugin.entryFile
  require(entry.isFile) { "插件缺少入口文件 ${plugin.manifest.entry}" }
  val session = PluginSession(context.applicationContext, plugin.dir, currentDir, selectedFiles, confirms)
  return QuickJsEngine.runPluginFile(entry, session)
}
