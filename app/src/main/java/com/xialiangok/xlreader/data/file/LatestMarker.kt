package com.xialiangok.xlreader.data.file

import java.io.File

/**
 * 「最近打开的那本书」的标记, 现在记在并排的 [DIR_INFO_NAME] 的 `lastflie` 里.
 *
 * 内容是 epub 的**文件名** (不是完整路径), 和 epub 放在同一层目录里 —— 于是「文件名」
 * 在这个目录内足以唯一指回那本书, 用户把整个目录连书一起挪走, 标记照样有效.
 * 它自己**不出现在文件列表里** ([listDirectory] 按名字把它排除).
 *
 * 老版本单独一个 `xlrLatest.txt`, 读取时先把它并进 [DIR_INFO_NAME] 再删掉.
 */
fun latestMarkerFile(dir: File): File = dirInfoFile(dir)

/**
 * 把刚离开的这本 epub 记进它所在目录的 DirInfo.xlr, **每次整文件覆写**.
 *
 * 写失败 (目录只读、原来的位置被删了) 就静默放弃 —— 这只是个便利标记,
 * 不该因为它让「返回文件列表」这个动作失败.
 */
fun writeLatestMarker(epub: File): Boolean = runCatching {
  val dir = epub.parentFile ?: return@runCatching false
  migrateLegacyDirInfo(dir)
  val current = readDirInfo(dir)
  writeDirInfo(dir, current.copy(lastFile = epub.name))
}.getOrDefault(false)

/** 读出标记里记着的 epub 文件名; 文件不在或内容为空返回 null. */
fun readLatestMarkerName(dir: File): String? {
  migrateLegacyDirInfo(dir)
  return readDirInfo(dir).lastFile
}

/**
 * 在目录列表里找出标记指向的那一项 (按文件名精确匹配).
 *
 * 标记不在、内容为空、或者那本书已经被删/改名/挪出这个目录, 一律返回 null:
 * 调用方据此退回「上次打开路径」兜底, 而不是去指一个列表里根本没有的条目.
 *
 * 会读文件, 请在 IO 线程调用.
 */
fun findLatestMarkerTarget(dir: File, entries: List<FileEntry>): FileEntry? {
  val name = readLatestMarkerName(dir) ?: return null
  return entries.firstOrNull { !it.isDirectory && it.name == name }
}
