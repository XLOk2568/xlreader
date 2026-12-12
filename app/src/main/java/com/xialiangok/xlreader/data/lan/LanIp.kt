package com.xialiangok.xlreader.data.lan

import com.xialiangok.xlreader.data.SHARED_PREFS_DIR
import com.xialiangok.xlreader.data.JsonText
import com.xialiangok.xlreader.data.jsonObject
import com.xialiangok.xlreader.data.jsonString
import java.io.File

/**
 * 局域网无线管理的密码.
 *
 * 配置放在应用私有目录 `shared_prefs` 里的 `lanip.txt.xlr` (和设置 / 主题文件同层),
 * 现在是 JSON, 用户可以直接手改. 默认内容:
 * ```
 * {
 *   "key": "88888888"
 * }
 * ```
 * `key` 是网页登录密码, 只允许 4~8 位数字; 写得不符合就退回默认密码.
 *
 * 地址与端口不再可配 (2026-11-14 用户口径: 只留下密码自定义): 服务自动用本机的
 * 局域网地址, 端口固定 [LanFileManagerServer.DEFAULT_PORT], 被占用才退系统分配端口.
 * 之前文件里的 `ip` / `port` 字段读的时候直接忽略, 下次保存会把它们丢掉.
 */
const val LANIP_FILE_NAME = "lanip.txt.xlr"

/** 默认密码; 首次创建配置时明着写进 key, 用户手改成空也退到它. */
const val LANIP_DEFAULT_KEY = "88888888"

/** 密码只允许 4~8 位数字. */
const val LANIP_KEY_MIN_LENGTH = 4

/** 密码只允许 4~8 位数字. */
const val LANIP_KEY_MAX_LENGTH = 8

/** 密码的形态: 4~8 位纯数字. */
val LANIP_KEY_LIKE = Regex("""^\d{$LANIP_KEY_MIN_LENGTH,$LANIP_KEY_MAX_LENGTH}$""")

/** 一份配置. */
data class LanIpConfig(
    val key: String = LANIP_DEFAULT_KEY,
)

/** 配置文件位置. */
fun lanIpFile(dataDir: File): File = File(File(dataDir, SHARED_PREFS_DIR), LANIP_FILE_NAME)

/** 2026-11-14 之前的老位置 (data 目录根部), 只用于首次迁移. */
private fun legacyLanIpFile(dataDir: File): File = File(dataDir, LANIP_FILE_NAME)

/**
 * 读配置; 文件不存在时按默认内容创建一份 (密码直接写成 88888888).
 *
 * 解析宽松: 文件写坏了 / 少了字段就退回默认值, 不报错也不覆盖用户的文件.
 * key 留空或不是 4~8 位数字也按默认密码算.
 */
fun readLanIpConfig(dataDir: File): LanIpConfig {
    val file = lanIpFile(dataDir)
    if (!file.isFile) {
        // 首次使用还没有这个文件: 按默认值建一份 (旧位置有文件就先迁移).
        // 写不进去也只返回默认值, 这一页照样能显示, 不能因此崩掉.
        ensureLanIpFile(dataDir)
    }
    val text = runCatching { file.readText() }.getOrElse { return LanIpConfig() }
    return parseLanIpText(text)
}

/**
 * 写配置, 返回 null 表示写成功, 否则是给界面看的失败原因.
 *
 * 密码原样写进 `key`, 默认密码也明着写 88888888 (用户口径: 不是空着表示默认).
 * 直接覆盖写目标文件, 不再先写 .tmp 再改名: 少一步少一个失败点
 * (之前改名那一步的异常被 runCatching 吞掉, 文件没建出来也看不出来).
 */
fun writeLanIpConfig(dataDir: File, config: LanIpConfig): String? {
    val file = lanIpFile(dataDir)
    val text = JsonText.stringify(
        mapOf(
            "key" to config.key,
        ),
    ) + "\n"
    return runCatching {
        file.parentFile?.mkdirs()
        file.writeText(text)
    }.exceptionOrNull()?.let { "${it.javaClass.simpleName}: ${it.message ?: "写入失败"}" }
        ?: if (file.isFile) null else "写入后文件仍然不存在"
}

/**
 * 确保 `lanip.txt.xlr` 存在: 不存在就按默认内容建一份, 已存在就原样保留.
 *
 * 返回 null 表示文件已经在了, 否则是创建失败的原因 (由调用方显示在界面上).
 * 入口是「无线局域网设置」页 (lanip.kt) 和设置页上的那个按钮 —— 这一页只负责
 * 读写这个配置文件, 不启动局域网服务.
 *
 * 老版本把文件放在 data 目录根部 (纯文本格式): 首次检查到新位置没有文件时,
 * 把老文件解析出来写成 JSON 再删掉老的, 用户改过的密码不会丢.
 */
fun ensureLanIpFile(dataDir: File): String? {
    val file = lanIpFile(dataDir)
    if (file.isFile) return null
    val legacy = legacyLanIpFile(dataDir)
    val migrated = if (legacy.isFile) {
        runCatching { parseLegacyLanIpText(legacy.readText()) }.getOrNull()
    } else {
        null
    }
    val failure = writeLanIpConfig(dataDir, migrated ?: LanIpConfig())
    if (failure == null) legacy.delete()
    return failure
}

/** 解析配置文件内容: 优先按 JSON 读, 读不懂再按老版本的 `ip{...}` 格式读. */
private fun parseLanIpText(text: String): LanIpConfig {
    val root = runCatching { JsonText.parse(text) }.getOrNull().jsonObject()
    if (root.isNotEmpty()) {
        val key = root["key"].jsonString()?.sanitizeKey() ?: LANIP_DEFAULT_KEY
        return LanIpConfig(key = key)
    }
    return parseLegacyLanIpText(text)
}

/** 老版本 (2026-11-14 之前) 的纯文本格式, 只在迁移时用; 地址与端口直接忽略. */
private fun parseLegacyLanIpText(text: String): LanIpConfig {
    val match = IP_BLOCK.find(text) ?: return LanIpConfig()
    val key = match.groupValues[1].sanitizeKey()
    return LanIpConfig(key = key)
}

/** 密码收口: 去掉首尾空白, 不是 4~8 位数字就退回默认密码. */
private fun String.sanitizeKey(): String = trim().takeIf { LANIP_KEY_LIKE.matches(it) } ?: LANIP_DEFAULT_KEY

/** `ip{ 地址:端口,key{密码} }`, 允许换行 / 空格; 新格式只认 key, 其他字段忽略. */
private val IP_BLOCK = Regex("""ip\s*\{\s*[^,{}\s]+\s*:\s*\d+\s*,\s*key\s*\{([^}]*)\}""")
