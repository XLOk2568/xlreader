package com.xialiangok.xlreader.data.plugin

import android.content.Context
import com.xialiangok.xlreader.data.JsonText
import com.xialiangok.xlreader.data.jsonObject
import com.xialiangok.xlreader.data.jsonString
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile

/** 插件包根目录里的清单文件. */
const val PLUGIN_MANIFEST_NAME = "manifest.json"

/** 插件只认 Android 平台 (手表上跑的就是 Android). */
const val PLUGIN_PLATFORM_ANDROID = "Android"

/**
 * 插件清单 (`manifest.json`).
 *
 * 插件是一个 zip, 根目录 (或唯一一层包装目录里) 放这份清单:
 * ```
 * {
 *   "name": "txt 转 epub",
 *   "folder": "txttoepub",
 *   "platform": "Android",
 *   "minVersion": "1.0.2611.49",
 *   "version": "1.0.0",
 *   "entry": "main.js",
 *   "description": "把 txt 按「第x章」切成章节, 生成 epub"
 * }
 * ```
 * `folder` 是装进 data/plugins 之后建的目录名; `entry` 是入口脚本, 默认 main.js.
 */
data class PluginManifest(
  val name: String,
  val folder: String,
  val platform: String,
  val minVersion: String,
  val version: String,
  val entry: String,
  val description: String,
)

/** 已经解压到 `data/plugins/<folder>` 的插件. */
data class InstalledPlugin(
  val manifest: PluginManifest,
  val dir: File,
) {
  /** 入口脚本文件. */
  val entryFile: File get() = File(dir, manifest.entry)
}

/** 一个插件包解压后最多占多少字节, 防止误装一个几 GB 的包把存储吃满. */
private const val MAX_PLUGIN_BYTES = 32L * 1024 * 1024

/** 清单本身只允许这么小, 避免把 manifest 当脚本传. */
private const val MAX_MANIFEST_BYTES = 64L * 1024

/** 读清单: 格式不对抛 IllegalArgumentException, 消息直接用给用户看. */
fun parsePluginManifest(text: String): PluginManifest {
  // 用户手写的清单可能带 BOM, 直接丢给 JSON 解析会失败.
  val json = JsonText.parse(text.removePrefix("\uFEFF")).jsonObject()
  val folder = json["folder"].jsonString()?.trim().orEmpty()
  require(validFolderName(folder)) { "manifest 里的 folder 不合法" }
  val entry = json["entry"].jsonString()?.trim().takeUnless { it.isNullOrEmpty() } ?: "main.js"
  require(validEntryPath(entry)) { "manifest 里的 entry 不合法" }
  return PluginManifest(
    name = json["name"].jsonString()?.trim().takeUnless { it.isNullOrBlank() } ?: folder,
    folder = folder,
    platform = json["platform"].jsonString()?.trim().orEmpty(),
    minVersion = json["minVersion"].jsonString()?.trim().orEmpty(),
    version = json["version"].jsonString()?.trim().orEmpty(),
    entry = entry,
    description = json["description"].jsonString()?.trim().orEmpty(),
  )
}

/**
 * 平台 / 最低版本校验.
 *
 * 返回 null 表示能装, 否则是给用户看的原因. 安装和运行前都会查一次:
 * 安装后 app 版本可能变过 (比如降级), 运行前再查一遍才保险.
 */
fun pluginCompatibilityProblem(context: Context, manifest: PluginManifest): String? {
  if (!manifest.platform.equals(PLUGIN_PLATFORM_ANDROID, ignoreCase = true)) {
    val platform = manifest.platform.ifBlank { "未知平台" }
    return "这是 $platform 的插件, 只能装 Android 平台的"
  }
  val current = appVersionName(context)
  if (compareVersions(current, manifest.minVersion) < 0) {
    return "插件要求 XLreader ${manifest.minVersion} 以上, 当前是 $current"
  }
  return null
}

/** 当前安装的 app 版本名 (就是 build.gradle.kts 里的 versionName). */
fun appVersionName(context: Context): String = runCatching {
  @Suppress("DEPRECATION")
  context.packageManager.getPackageInfo(context.packageName, 0).versionName
}.getOrNull()?.takeIf { it.isNotBlank() } ?: "0"

/**
 * 比较两个点分版本号, 左边大返回正数, 相等返回 0.
 *
 * 缺的段按 0 算 (`1.0` 与 `1.0.0` 相等); 非数字段当 0, 不让手改坏的 manifest 把比较搞崩.
 */
fun compareVersions(left: String, right: String): Int {
  val a = left.split('.')
  val b = right.split('.')
  for (index in 0 until maxOf(a.size, b.size)) {
    val diff = (a.getOrNull(index)?.trim()?.toIntOrNull() ?: 0) -
      (b.getOrNull(index)?.trim()?.toIntOrNull() ?: 0)
    if (diff != 0) return diff
  }
  return 0
}

/**
 * 安装一个插件包: 读清单 → 校验 → 解压到 `data/plugins/<folder>`.
 *
 * 返回 null 表示成功, 否则是给用户看的失败原因. 同名目录整个替换 (旧版本的文件不残留),
 * 但先解到临时目录, 成功了才换上去 —— 解压到一半失败不会留下半个插件.
 */
fun installPluginZip(context: Context, zipFile: File): String? {
  if (!zipFile.isFile) return "文件不存在"
  val pluginsRoot = pluginsDir(context)
  var tempDir: File? = null
  try {
    ZipFile(zipFile).use { zip ->
      val manifestEntry = shallowestManifestEntry(zip) ?: return "压缩包里没有 $PLUGIN_MANIFEST_NAME"
      // `txttoepub/manifest.json` 这种包把清单包了一层, 解压时把这层前缀去掉.
      val prefix = manifestEntry.name.removeSuffix(PLUGIN_MANIFEST_NAME)

      val manifestText = zip.getInputStream(manifestEntry).use { input ->
        readLimited(input, MAX_MANIFEST_BYTES)
      } ?: return "$PLUGIN_MANIFEST_NAME 太大"
      val manifest = try {
        parsePluginManifest(manifestText)
      } catch (e: IllegalArgumentException) {
        return "清单格式不对: ${e.message}"
      }
      pluginCompatibilityProblem(context, manifest)?.let { return it }

      val temp = File(pluginsRoot, ".install-${System.nanoTime()}")
      if (!temp.mkdirs()) return "plugins 目录写不进去"
      tempDir = temp
      val canonicalRoot = temp.canonicalFile
      var totalBytes = 0L

      for (entry in zip.entries().asSequence()) {
        if (entry.isDirectory) continue
        val relative = if (prefix.isEmpty()) entry.name else entry.name.removePrefix(prefix)
        if (relative.isEmpty() || relative.startsWith("__MACOSX/")) continue
        val target = File(temp, relative).canonicalFile
        // 防 zip-slip: 解出来的路径必须还在临时目录里.
        if (!target.path.startsWith(canonicalRoot.path + File.separator)) {
          return "压缩包里有不安全的路径: ${entry.name}"
        }
        totalBytes += entry.size.coerceAtLeast(0L)
        if (totalBytes > MAX_PLUGIN_BYTES) return "插件包太大"
        target.parentFile?.mkdirs()
        zip.getInputStream(entry).use { input -> target.outputStream().use { output -> input.copyTo(output) } }
      }

      val target = File(pluginsRoot, manifest.folder)
      if (target.exists() && !target.deleteRecursively()) return "旧版本删不掉"
      if (!temp.renameTo(target)) {
        // 同一个存储内 rename 基本都会成功; 万一失败就退化成拷贝.
        temp.copyRecursively(target, overwrite = true)
        temp.deleteRecursively()
      }
      tempDir = null
      return null
    }
  } catch (e: ZipException) {
    return "不是有效的 zip 插件包"
  } catch (e: Exception) {
    return e.message ?: "解压失败"
  } finally {
    tempDir?.deleteRecursively()
  }
}

/** 列出装好的插件 (目录里有合格 manifest.json 的才算), 按名字排序. */
fun listInstalledPlugins(context: Context): List<InstalledPlugin> =
  pluginsDir(context).listFiles()
    ?.asSequence()
    ?.filter { it.isDirectory && !it.name.startsWith(".") }
    ?.mapNotNull { dir ->
      val manifestFile = File(dir, PLUGIN_MANIFEST_NAME)
      if (!manifestFile.isFile) return@mapNotNull null
      val manifest = runCatching { parsePluginManifest(manifestFile.readText()) }.getOrNull()
        ?: return@mapNotNull null
      InstalledPlugin(manifest, dir)
    }
    ?.sortedWith(compareBy({ it.manifest.name.lowercase() }, { it.manifest.folder.lowercase() }))
    ?.toList()
    .orEmpty()

/** 根目录优先; 没有就看唯一一层包装目录里的 manifest. */
private fun shallowestManifestEntry(zip: ZipFile): ZipEntry? =
  zip.entries().asSequence()
    .filter { !it.isDirectory }
    .filter { it.name == PLUGIN_MANIFEST_NAME || it.name.endsWith("/$PLUGIN_MANIFEST_NAME") }
    .minByOrNull { it.name.count { char -> char == '/' } }

/** 最多读 [max] 字节, 超了返回 null. */
private fun readLimited(input: InputStream, max: Long): String? {
  val buffer = ByteArray(8 * 1024)
  val out = ByteArrayOutputStream()
  while (true) {
    val read = input.read(buffer)
    if (read <= 0) break
    if (out.size() + read > max) return null
    out.write(buffer, 0, read)
  }
  return out.toString(Charsets.UTF_8.name())
}

/** 插件目录名: 不许是 . / .. / 隐藏目录, 不许带路径分隔符这些文件系统不认的字符. */
private fun validFolderName(name: String): Boolean {
  if (name.isEmpty() || name.length > 64) return false
  if (name == "." || name == ".." || name.startsWith(".")) return false
  if (name.trim() != name) return false
  return name.none {
    it == '/' || it == '\\' || it == ':' || it == '*' || it == '?' ||
      it == '"' || it == '<' || it == '>' || it == '|' || it.code < 0x20
  }
}

/** 入口脚本路径: 必须是插件目录内的相对路径. */
private fun validEntryPath(path: String): Boolean =
  path.isNotBlank() && !path.startsWith("/") &&
    path.split('/').none { it.isEmpty() || it == "." || it == ".." }
