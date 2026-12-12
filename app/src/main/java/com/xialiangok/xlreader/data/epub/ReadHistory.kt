package com.xialiangok.xlreader.data.epub

import androidx.compose.runtime.Immutable
import com.xialiangok.xlreader.data.JsonText
import com.xialiangok.xlreader.data.jsonInt
import com.xialiangok.xlreader.data.jsonObject
import java.io.File

/** 上次读到的位置。 */
@Immutable
data class ReadingPosition(
    /** 章号。 */
    val chapter: Int,
    /** 章内第几个条目（列表下标，含标题等前置项）。 */
    val item: Int,
)

/**
 * 阅读进度：存在解压目录里的 `bookinfo.xlr`（JSON）。
 *
 * 放在书自己的目录里，而不是应用私有存储，好处是跟着书走：
 * 用户把这个目录整体删掉，进度也就一起清掉了，不会留下孤儿数据。
 * 解压目录本身也在书旁边（`xlrcache/时间戳`，见 DirInfo），所以进度同样跟着书走。
 *
 * 格式：
 *
 * ```json
 * {
 *   "1": { "chapter": 3, "item": 12 }
 * }
 * ```
 *
 * 键是**章号**，值是那一个章节里读到的位置。正常阅读只会有一个键（正在读的那一章），
 * 保留成对象是为了以后能按章各记一份，同时手改时也看得出是哪一章。
 * 老版本的 `history.txt`（`chapter=` / `item=` 两行）读到时会自动转过来并删掉。
 */
object ReadHistory {

    /** 文件名。解压器在「更新缓存」时要靠它把进度带过去，所以是 internal 而不是 private。 */
    internal const val FILE_NAME = "bookinfo.xlr"

    /** 老版本的文件名，只在迁移时用。 */
    private const val LEGACY_FILE_NAME = "history.txt"

    /** 读取进度；文件不存在或内容损坏都返回 null。 */
    fun load(bookDir: File): ReadingPosition? {
        migrateLegacy(bookDir)
        return readFrom(bookDir)
    }

    /** 写入进度；失败就静默放弃——记不住位置不该影响阅读。 */
    fun save(bookDir: File, position: ReadingPosition) {
        runCatching { writeTo(bookDir, position) }
    }

    private fun readFrom(bookDir: File): ReadingPosition? {
        val file = File(bookDir, FILE_NAME)
        if (!file.isFile) return null
        return runCatching {
            val root = JsonText.parse(file.readText()).jsonObject()
            // 只认章号是整数的键（手改时可能多写了别的说明）；挑章号最大的那个,
            // 也就是「正在读的那一章」—— 正常只有一条。
            root.entries
                .mapNotNull { (key, value) ->
                    val chapter = key.trim().toIntOrNull() ?: return@mapNotNull null
                    val item = value.jsonObject()["item"].jsonInt() ?: return@mapNotNull null
                    if (chapter >= 0) ReadingPosition(chapter, item.coerceAtLeast(0)) else null
                }
                .maxByOrNull { it.chapter }
        }.getOrNull()
    }

    /** 整文件覆写：只留一个键（这次读到的那一章），不把别的章的旧记录留着. */
    private fun writeTo(bookDir: File, position: ReadingPosition) {
        val json = linkedMapOf<String, Any?>(
            position.chapter.toString() to linkedMapOf(
                "chapter" to position.chapter,
                "item" to position.item,
            ),
        )
        val target = File(bookDir, FILE_NAME)
        // 先写临时文件再整体换过去: 写到一半断电也不会留下一份读不出来的进度.
        val temp = File(bookDir, "$FILE_NAME.tmp")
        temp.writeText(JsonText.stringify(json) + "\n")
        if (!temp.renameTo(target)) {
            // Windows 上目标已存在时 rename 会失败: 换不成也照样把内容写进去.
            temp.delete()
            target.writeText(JsonText.stringify(json) + "\n")
        }
    }

    /**
     * 把老版本的 `history.txt` 转成 `bookinfo.xlr` 并删掉它.
     *
     * 只在「已经读到过某处」时迁移；老文件损坏就当没读过，也不删它.
     */
    private fun migrateLegacy(bookDir: File) {
        val legacy = File(bookDir, LEGACY_FILE_NAME)
        if (!legacy.isFile) return
        val position = runCatching {
            var chapter = -1
            var item = 0
            legacy.readLines().forEach { line ->
                val key = line.substringBefore('=', "").trim()
                val value = line.substringAfter('=', "").trim().toIntOrNull() ?: return@forEach
                when (key) {
                    "chapter" -> chapter = value
                    "item" -> item = value
                }
            }
            if (chapter >= 0) ReadingPosition(chapter, item.coerceAtLeast(0)) else null
        }.getOrNull() ?: return
        val written = runCatching {
            writeTo(bookDir, position)
            true
        }.getOrDefault(false)
        if (written) legacy.delete()
    }
}
