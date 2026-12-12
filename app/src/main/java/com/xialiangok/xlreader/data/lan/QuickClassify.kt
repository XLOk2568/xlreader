package com.xialiangok.xlreader.data.lan

import com.xialiangok.xlreader.data.JsonText
import com.xialiangok.xlreader.data.SHARED_PREFS_DIR
import com.xialiangok.xlreader.data.jsonArray
import com.xialiangok.xlreader.data.jsonObject
import com.xialiangok.xlreader.data.jsonString
import java.io.File

/**
 * 快速分类的文件夹清单.
 *
 * 配置放在应用私有目录 `shared_prefs` 里的 `xlreader_lanfastflie.txt.xlr` (和设置 / 主题 /
 * 局域网密码同层), 是 JSON, 用户可以手改:
 * ```
 * {
 *   "folder": [
 *     "/storage/emulated/0/Books/在读",
 *     "/storage/emulated/0/Books/备选"
 *   ]
 * }
 * ```
 *
 * 主页的「快速分类」模式把勾选的文件夹写进这里; 局域网网页上传时勾了「更新文件」,
 * 上传好的文件会覆盖到这些文件夹里的同名文件 (见 [updateQuickClassifyFiles]).
 * 解析故意宽松: 根直接是数组也认, 键写成 `folders` 也认, 空行 / 重复项读的时候直接跳过.
 */
const val QUICK_CLASSIFY_FILE_NAME = "xlreader_lanfastflie.txt.xlr"

/** 一份快速分类清单: 文件夹的绝对路径, 保持用户勾选的先后顺序. */
data class QuickClassifyConfig(val folders: List<String> = emptyList())

/** 配置文件位置. */
fun quickClassifyFile(dataDir: File): File =
    File(File(dataDir, SHARED_PREFS_DIR), QUICK_CLASSIFY_FILE_NAME)

/** 读清单; 文件不存在 / 写坏了就当成空的 (这一页照样能勾选, 不因为一份坏配置崩掉). */
fun readQuickClassifyConfig(dataDir: File): QuickClassifyConfig {
    val file = quickClassifyFile(dataDir)
    if (!file.isFile) return QuickClassifyConfig()
    val text = runCatching { file.readText() }.getOrNull() ?: return QuickClassifyConfig()
    return QuickClassifyConfig(folders = parseQuickClassifyFolders(text))
}

/**
 * 写清单, 返回 null 表示写成功, 否则是给界面看的失败原因.
 *
 * 直接覆盖写目标文件, 不先写 .tmp 再改名 (和 lanip.txt.xlr 一样: 少一步少一个失败点).
 */
fun writeQuickClassifyConfig(dataDir: File, config: QuickClassifyConfig): String? {
    val file = quickClassifyFile(dataDir)
    val text = JsonText.stringify(mapOf("folder" to config.folders)) + "\n"
    return runCatching {
        file.parentFile?.mkdirs()
        file.writeText(text)
    }.exceptionOrNull()?.let { "${it.javaClass.simpleName}: ${it.message ?: "写入失败"}" }
        ?: if (file.isFile) null else "写入后文件仍然不存在"
}

/**
 * 去重分类文件夹: 有父目录时只留父目录, 并去掉重复项 (保持先后顺序).
 *
 * 用户口径: 存了 a/b/c、a/b、a 这种时候仅保留 a —— 反正 [quickClassifyTargets] 遍历
 * 父目录时会连子文件夹一起找, 留着子目录既多余又会让同一个文件被覆盖好几遍.
 */
fun dedupeQuickClassifyFolders(folders: List<String>): List<String> {
    val paths = folders
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .mapNotNull { runCatching { File(it).canonicalFile }.getOrNull() }
    return paths.filterIndexed { index, path ->
        paths.indices.none { other ->
            other != index && path.startsWith(paths[other])
        }
    }.map { it.path }.distinct()
}

/**
 * 清单里每个分类文件夹 (连同它下面的所有子文件夹) 与 [file] 同名的那个文件.
 *
 * 遍历子文件夹: 清单里只存父目录, 文件在深层子目录里也要一起更新.
 * 只收真正存在的普通文件: 目录已经删掉、里面没有同名文件都不算 —— 用户口径是
 * 「与文件夹下的文件同名」才覆盖, 不是往空文件夹里塞一份新的. 传进来的这份自己不算,
 * 否则就是自己拷自己.
 */
fun quickClassifyTargets(dataDir: File, file: File): List<File> {
    val roots = dedupeQuickClassifyFolders(readQuickClassifyConfig(dataDir).folders)
        .mapNotNull { runCatching { File(it).canonicalFile }.getOrNull() }
        .filter { it.isDirectory }
    return roots.asSequence()
        .flatMap { root ->
            // 安全遍历: 子目录读不了 (权限 / 已经删掉) 就跳过它, 整个更新不因此失败.
            sequence {
                yield(root)
                root.walkTopDown()
                    .filter { it != root && it.isDirectory }
                    .forEach { yield(it) }
            }
        }
        .map { File(it, file.name) }
        .filter { it.absolutePath != file.absolutePath && it.isFile }
        .distinct()
        .toList()
}

/**
 * 把 [file] 覆盖到快速分类文件夹里的同名文件, 返回真正覆盖成功的个数.
 *
 * 只在网页上传勾了「更新文件」时走这里: 分类文件夹里存的往往是同一本书的旧版本,
 * 传一份新的上去就等于把那几处一起更新.
 */
fun updateQuickClassifyFiles(dataDir: File, file: File): Int {
    if (!file.isFile) return 0
    return quickClassifyTargets(dataDir, file).count { target ->
        runCatching { file.copyTo(target, overwrite = true) }.isSuccess
    }
}

/** 解析清单内容: 对象里的 `folder` / `folders`, 或者根直接是数组; 其余情况返回空表. */
private fun parseQuickClassifyFolders(text: String): List<String> {
    val root = runCatching { JsonText.parse(text) }.getOrNull()
    val values: List<Any?> = when (root) {
        is List<*> -> root
        is Map<*, *> -> {
            val map = root.jsonObject()
            map["folder"].jsonArray().ifEmpty { map["folders"].jsonArray() }
        }

        else -> emptyList()
    }
    return values.mapNotNull { it.jsonString()?.trim()?.takeIf(String::isNotEmpty) }.distinct()
}
