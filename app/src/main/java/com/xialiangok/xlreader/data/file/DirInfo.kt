package com.xialiangok.xlreader.data.file

import com.xialiangok.xlreader.data.JsonText
import com.xialiangok.xlreader.data.jsonObject
import com.xialiangok.xlreader.data.jsonString
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 目录信息文件 `DirInfo.xlr`, 和 epub 并排放在同一层目录里.
 *
 * 原来分两个文件: `xlrLatest.txt` (只写上次打开那本书的文件名) 和 `epubsorting.txt.xlr`
 * (逗号分隔的 epub 顺序). 现在合成一份 JSON, 两个作用照旧:
 *
 * ```json
 * {
 *   "lastflie": "2.epub",
 *   "sorting": {
 *     "2.epub": { "bandingCacheDir": "xlrcache/20261212020601" },
 *     "1.epub": { "bandingCacheDir": "xlrcache/20261212020735" }
 *   }
 * }
 * ```
 *
 * - `lastflie` 顶替 xlrLatest.txt: 启动 / 回列表时按文件名认出并定位那本 epub;
 * - `sorting` 顶替 epubsorting.txt.xlr: 键的先后就是 epub 的列表顺序 (JSON 对象保序),
 *   所以排序不再用逗号分隔的一串名字;
 * - 每个 epub 名下的 `bandingCacheDir` 记着它的解压目录, 相对本目录, 形如
 *   `xlrcache/20261212020601` (年月日时分秒). 更新缓存 (增量解压) 就在这个目录里覆盖写,
 *   不再像以前那样和书同名.
 *
 * 老版本的两个文件在 [migrateLegacyDirInfo] 里一次性转过来并删掉.
 */
const val DIR_INFO_NAME = "DirInfo.xlr"

/** 解压目录的父目录名, 和书并排. */
const val XLR_CACHE_DIR_NAME = "xlrcache"

/** 老版本的两个文件名, 只在迁移时用. */
const val LEGACY_LATEST_NAME = "xlrLatest.txt"
const val LEGACY_SORTING_NAME = "epubsorting.txt.xlr"

/** 解压目录时间戳的格式: 年月日时分秒. */
private const val CACHE_TIME_PATTERN = "yyyyMMddHHmmss"

/** 目录信息文件的位置: 和 epub 并排. */
fun dirInfoFile(dir: File): File = File(dir, DIR_INFO_NAME)

/** 解压目录的父目录: `<目录>/xlrcache`. */
fun xlrCacheParent(dir: File): File = File(dir, XLR_CACHE_DIR_NAME)

/** 一条排序 / 缓存记录: 键是 epub 文件名. */
data class DirInfoEntry(val epubName: String, val cacheDir: String?)

/** 一份目录信息. */
data class DirInfo(val lastFile: String?, val entries: List<DirInfoEntry>) {
  companion object {
    val EMPTY = DirInfo(null, emptyList())
  }
}

/**
 * 顺着这个目录往上找最近的 `DirInfo.xlr`.
 *
 * 老版本那两份文件也是和书并排的, 子目录里看不到; 子目录里的书既没有自己的记录,
 * 也没有原书路径可比时, 就靠它认出该往哪个缓存目录写.
 */
fun findDirInfoOwner(dir: File, root: File = File(defaultRootPath())): File? {
  var current: File? = dir
  while (current != null) {
    if (dirInfoFile(current).isFile) return current
    val parent = parentWithinRoot(current, root) ?: return null
    current = parent
  }
  return null
}

/** 读一份目录信息; 文件不在 / 格式不对时为空. */
fun readDirInfo(dir: File): DirInfo {
  val text = runCatching { dirInfoFile(dir).readText() }.getOrNull() ?: return DirInfo.EMPTY
  val root = runCatching { JsonText.parse(text) }.getOrNull()?.jsonObject()
    ?: return DirInfo.EMPTY
  val entries = root["sorting"].jsonObject().map { (name, value) ->
    DirInfoEntry(name, value.jsonObject()["bandingCacheDir"].jsonString()?.trim())
  }
  return DirInfo(root["lastflie"].jsonString()?.trim()?.takeIf { it.isNotEmpty() }, entries)
}

/**
 * 写一份目录信息, **整文件覆写**.
 *
 * 失败就返回 false 静默放弃: 这只是给界面用的便利文件, 不该让「返回文件列表」失败.
 */
fun writeDirInfo(dir: File, info: DirInfo): Boolean = runCatching {
  val sorting = LinkedHashMap<String, Any?>()
  for (entry in info.entries) {
    if (entry.epubName in sorting) continue
    sorting[entry.epubName] = mapOf("bandingCacheDir" to entry.cacheDir)
  }
  val json = mapOf("lastflie" to info.lastFile, "sorting" to sorting)
  dirInfoFile(dir).writeText(JsonText.stringify(json) + "\n")
  true
}.getOrDefault(false)

/** 这次解压目录用的后缀: 年月日时分秒. */
fun newCacheStamp(): String = SimpleDateFormat(CACHE_TIME_PATTERN, Locale.US).format(Date())

/**
 * 在 [parent] 里定好一个全新的解压目录 (`xlrcache/时间戳`), 重名就等到下一秒再取.
 *
 * 只算名字、**不建目录**: 目录由解压流程在临时目录换过来时那一刻才建出来 ——
 * 提前建好的话, 换目录那一步会撞上一个「已存在」的空目录.
 *
 * 只在第一次解压时用; 之后更新缓存都写回同一个目录 (见 EpubExtractor).
 */
fun newCacheDir(parent: File): File {
  while (true) {
    val dir = File(xlrCacheParent(parent), newCacheStamp())
    if (!dir.exists()) return dir
    // 同一秒里连着解压两本 (上一次刚好删掉) 才会撞上, 等满一秒再换个名字最省事.
    Thread.sleep(1000)
  }
}

/** [cacheDir] 相对 [parent] 的写法 (`/` 分隔); 不在它下面就退成绝对路径. */
fun cacheDirValue(parent: File, cacheDir: File): String {
  val relative = runCatching { cacheDir.relativeTo(parent).path }.getOrDefault("")
  return if (relative.isNotEmpty() && !relative.startsWith("..")) {
    relative.replace(File.separatorChar, '/')
  } else {
    cacheDir.absolutePath
  }
}

/** 把 [value] 还原成 [parent] 下的目录. */
fun resolveCacheDir(parent: File, value: String): File =
  if (value.startsWith(File.separator) || value.startsWith("/")) File(value)
  else File(parent, value)

/**
 * 记下某本 epub 的解压目录: 没有记录就补一条, 有就改掉它的 `bandingCacheDir`.
 *
 * 其它书的先后保持不变; 写失败静默放弃 (下次打开会当成没有缓存重新解压).
 * 同一次调用里连着解压两本书时, 第一本先写盘, 第二本新建目录才不会和它撞名.
 */
fun saveCacheDir(epub: File, cacheDir: File): Boolean {
  val parent = epub.parentFile ?: return false
  // 先迁移老版本的文件再读: 否则老排序会被这次整文件覆写冲掉.
  migrateLegacyDirInfo(parent)
  return saveCacheDirEntry(parent, epub.name, cacheDir)
}

/** 把 [parent] 那份 DirInfo 里 [epubName] 的缓存目录改掉 / 补上; 不再回头做迁移. */
private fun saveCacheDirEntry(parent: File, epubName: String, cacheDir: File): Boolean {
  val current = readDirInfo(parent)
  val value = cacheDirValue(parent, cacheDir)
  val exists = current.entries.any { it.epubName == epubName }
  val entries = if (exists) {
    current.entries.map {
      if (it.epubName == epubName) it.copy(cacheDir = value) else it
    }
  } else {
    current.entries + DirInfoEntry(epubName, value)
  }
  return writeDirInfo(parent, current.copy(entries = entries))
}

/**
 * 找出 [epub] 应当使用的解压目录, 顺带把 [DirInfo] 里的记录补齐 / 纠正.
 *
 * 优先级: `DirInfo` 里记着的 > 老版本的同名目录 > 新建一个 `xlrcache/时间戳`.
 * 新建的那个目录当场就记进 `DirInfo.xlr` —— 否则下一次调用又看到「没有记录」,
 * 再建一个同名目录时就撞上自己刚解压出来的那份了. 所以这个函数可以被反复调用 (读缓存状态时).
 */
fun resolveEpubCacheDir(epub: File): File {
  val parent = epub.parentFile ?: return File(dirInfoFile(epub).parent, epub.nameWithoutExtension)
  migrateLegacyDirInfo(parent)
  val info = readDirInfo(parent)
  val saved = info.entries.firstOrNull { it.epubName == epub.name }?.cacheDir
  if (saved != null) {
    val resolved = resolveCacheDir(parent, saved)
    // 记着的目录被用户整个删了: 还按这个名字重建, 免得同一本书每次都换新目录.
    if (resolved.isDirectory || !resolved.exists()) return resolved
  }
  // 老版本把解压结果放在和书同名的目录里, 第一次迁移就接着用它.
  val legacy = File(parent, epub.nameWithoutExtension)
  if (legacy.isDirectory && !isInsideCacheParent(parent, legacy)) return legacy

  // 读完之后才定目录名、才回写: 定名字要花时间, 期间读一次就能看到刚写下的记录.
  val created = newCacheDir(parent)
  saveCacheDirEntry(parent, epub.name, created)
  return created
}

private fun isInsideCacheParent(parent: File, dir: File): Boolean =
  dir.parentFile?.name == XLR_CACHE_DIR_NAME && dir.parentFile?.parentFile == parent

/**
 * 把老版本的 `xlrLatest.txt` + `epubsorting.txt.xlr` 并成一份 `DirInfo.xlr`, 并删掉那两个文件.
 *
 * 只迁移这两个文件 (用户明确说过只限这两个), 别的老数据不动. 两条规则:
 * - 顺序照老的来: 先在 `epubsorting.txt.xlr` 里出现过的书按原先后排, 再补上目录里其余 epub
 *   (按名字排序), 和「新 epub 放第一」之后的显示顺序一致;
 * - `bandingCacheDir` 优先沿用已有的同名解压目录, 没有就指向 `xlrcache` 里一个还没被占用的
 *   时间戳目录 —— 第一次打开这本书在那里解压, 目录信息的落盘因此不用硬编码任何路径.
 *
 * 两个老文件都不在、或者已经有 `DirInfo.xlr` 时什么都不做.
 */
fun migrateLegacyDirInfo(dir: File): Boolean {
  val legacyLatest = File(dir, LEGACY_LATEST_NAME)
  val legacySorting = File(dir, LEGACY_SORTING_NAME)
  if (!legacyLatest.isFile && !legacySorting.isFile) return false

  val epubs = dir.listFiles { child ->
    child.isFile && child.name.endsWith(".epub", ignoreCase = true)
  }?.map { it.name }.orEmpty()

  val oldOrder = if (legacySorting.isFile) {
    runCatching { legacySorting.readText() }.getOrNull()
      ?.split(',', '\n')
      ?.map { it.trim() }
      ?.filter { it.isNotEmpty() && it in epubs }
      ?.distinct()
      .orEmpty()
  } else {
    emptyList()
  }
  val names = oldOrder + epubs.filter { it !in oldOrder }.sortedBy { it.lowercase() }

  val oldLatest = if (legacyLatest.isFile) {
    runCatching { legacyLatest.readText() }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
  } else {
    null
  }

  val fresh = epubs.isEmpty() || !dirInfoFile(dir).isFile
  val current = if (fresh) DirInfo.EMPTY else readDirInfo(dir)

  val used = current.entries.mapNotNullTo(HashSet()) { entry ->
    entry.cacheDir?.let { resolveCacheDir(dir, it) }
  }
  val entries = names.map { name ->
    val saved = current.entries.firstOrNull { it.epubName == name }?.cacheDir
    val sameNamed = File(dir, name.substringBeforeLast('.')).takeIf { it.isDirectory }
    val cache = saved
      ?: sameNamed?.let { cacheDirValue(dir, it) }
      ?: nextFreeCacheStamp(dir, used)
    DirInfoEntry(name, cache)
  }

  val written = writeDirInfo(dir, DirInfo(oldLatest, entries))
  if (written) {
    legacyLatest.delete()
    legacySorting.delete()
  }
  return written
}

/** 在 `xlrcache` 里找一个还没被占用的时间戳目录名 (只算名字, 不建目录). */
private fun nextFreeCacheStamp(parent: File, used: MutableSet<File>): String {
  while (true) {
    val stamp = newCacheStamp()
    val dir = File(xlrCacheParent(parent), stamp)
    if (!dir.exists() && dir !in used) {
      used += dir
      return "$XLR_CACHE_DIR_NAME/$stamp"
    }
    Thread.sleep(1000)
  }
}
