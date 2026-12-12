package com.xialiangok.xlreader.data.file

import java.io.File

/**
 * 目录里 epub 的显示顺序, 现在记在并排的 [DIR_INFO_NAME] 的 `sorting` 里.
 *
 * `sorting` 的键就是 epub 文件名, 键的先后即列表顺序 (JSON 对象保序),
 * 所以不再像老版本 `epubsorting.txt.xlr` 那样写成一串逗号分隔的名字.
 * 和最近打开标记一样是给界面用的便利文件, 自己不出现在文件列表里.
 */
fun epubSortingFile(dir: File): File = dirInfoFile(dir)

/** 读出顺序文件里的 epub 文件名; 文件不在 / 读不出来时为空. */
fun readEpubSortingNames(dir: File): List<String> {
  migrateLegacyDirInfo(dir)
  return readDirInfo(dir).entries.map { it.epubName }
}

/**
 * 按顺序文件给这个目录的 epub 排序.
 *
 * 文件里没记过的 epub (新传进来的 / 刚改名的) 排在最前面, 文件里已经不存在的那几本直接丢掉:
 * 于是「新 epub 放第一」不用谁专门去写文件, 每次列目录都自然成立.
 */
fun orderEpubEntries(dir: File, epubs: List<FileEntry>): List<FileEntry> {
  if (epubs.isEmpty()) return epubs
  val saved = readEpubSortingNames(dir)
  val byName = epubs.associateBy { it.name }
  val ordered = saved.mapNotNull { byName[it] }.distinctBy { it.path }
  val known = ordered.mapTo(HashSet()) { it.name }
  val added = epubs.filterNot { it.name in known }.sortedBy { it.name.lowercase() }
  return added + ordered
}

/**
 * 离开某本 epub 时重写它所在目录的顺序: 这本排第一, 其余保持原来的顺序,
 * 顺序里没有的书按名字排在后面. 整文件覆写; 写失败静默放弃 (只是排序, 不该影响返回列表).
 */
fun writeEpubSorting(epub: File): Boolean = runCatching {
  val dir = epub.parentFile ?: return@runCatching false
  val epubs = dir.listFiles { child ->
    child.isFile && child.name.endsWith(".epub", ignoreCase = true)
  }?.map { it.name }.orEmpty()
  // 书已经不在了 (刚被删 / 挪走) 就不写, 免得把一本不存在的书写进顺序.
  if (epub.name !in epubs) return@runCatching false
  migrateLegacyDirInfo(dir)
  val current = readDirInfo(dir)
  val saved = current.entries.filter {
    it.epubName != epub.name && it.epubName in epubs
  }
  val rest = epubs.filter { name ->
    name != epub.name && saved.none { it.epubName == name }
  }.sortedBy { it.lowercase() }
  // 没解压过的书没有缓存目录, 但要留在顺序里, 于是补一条空的记录.
  val first = current.entries.firstOrNull { it.epubName == epub.name }
    ?: DirInfoEntry(epub.name, null)
  val entries = listOf(first) + saved + rest.map { DirInfoEntry(it, null) }
  writeDirInfo(dir, current.copy(entries = entries))
}.getOrDefault(false)
