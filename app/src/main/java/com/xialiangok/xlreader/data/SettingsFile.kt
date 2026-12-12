package com.xialiangok.xlreader.data

import java.io.File
import kotlin.math.roundToInt

/**
 * 设置与主题文件的格式.
 *
 * 2026-11-14 起设置文件放进私有目录的 `shared_prefs` 里 (和 SharedPreferences 的 xml 同层),
 * 内容改成 JSON, 不再往 `xlreader_settings.xml` 里写:
 * - `xlreader_settings.txt.xlr`: 字号 / 边距 / 时间 UI / 上次目录 / 上次打开的书 / 常亮 /
 *   屏幕亮度 / 调试日志开关;
 * - `xlreader_settings_theme.txt.xlr`: 全部主题 (五色 + 亮度 + 跟随开关) 与当前使用的下标.
 *
 * 文件名和文件里的字段层次都保持原样, 只是外面套的是 JSON 的花括号而不是原来的 `name{}`.
 * 解析故意写得宽松: 缺键走默认值, 多余键忽略, 手写格式不完全一致也能读; 遇到 2026-11-14
 * 之前的旧文本格式也能读进来 (用于首次启动时自动迁移, 迁移完就不再写旧格式).
 */

/** 设置文件名 (位置在 [SHARED_PREFS_DIR] 里). */
const val SETTINGS_FILE_NAME = "xlreader_settings.txt.xlr"

/** 主题文件名 (位置在 [SHARED_PREFS_DIR] 里). */
const val THEME_FILE_NAME = "xlreader_settings_theme.txt.xlr"

/** 私有目录里放设置文件的那一层: 和系统 SharedPreferences 的 xml 放在一起. */
const val SHARED_PREFS_DIR = "shared_prefs"

/** `screen{}` 段里的一整套设置. */
internal data class ScreenSettings(
    val titleFontSize: Int = ReaderPreferences.DEFAULT_TITLE_FONT_SIZE,
    val fontSize: Int = ReaderPreferences.DEFAULT_FONT_SIZE,
    val smallFontSize: Int = ReaderPreferences.DEFAULT_SMALL_FONT_SIZE,
    val fileListFontSize: Int = ReaderPreferences.DEFAULT_FILE_LIST_FONT_SIZE,
    val spacingLevel: Int = ReaderPreferences.DEFAULT_SPACING_LEVEL,
    val marginTop: Int = ReaderPreferences.DEFAULT_MARGIN_TOP,
    val marginBottom: Int = ReaderPreferences.DEFAULT_MARGIN_BOTTOM,
    val controlSpacing: Int = ReaderPreferences.DEFAULT_CONTROL_SPACING,
    val homeHoverTop: Int = ReaderPreferences.DEFAULT_HOME_HOVER,
    val homeHoverBottom: Int = ReaderPreferences.DEFAULT_HOME_HOVER,
    val timeDisplay: TimeDisplay = TimeDisplay.Phone,
    val latestPath: String? = null,
    val lastBookPath: String? = null,
    val keepScreenOn: Boolean = false,
    val screenBrightness: Float = ReaderPreferences.BRIGHTNESS_SYSTEM,
    val debug: Boolean = false,
) {
    /** 把这份设置与当前生效主题合成一份偏好. */
    fun toPreferences(theme: ReaderTheme): ReaderPreferences = ReaderPreferences(
        titleFontSize = titleFontSize,
        fontSize = fontSize,
        smallFontSize = smallFontSize,
        fileListFontSize = fileListFontSize,
        spacingLevel = spacingLevel,
        marginTop = marginTop,
        marginBottom = marginBottom,
        controlSpacing = controlSpacing,
        homeHoverTop = homeHoverTop,
        homeHoverBottom = homeHoverBottom,
        keepScreenOn = keepScreenOn,
        timeDisplay = timeDisplay,
        screenBrightness = screenBrightness,
        debug = debug,
        themeName = theme.name,
        textColor = theme.textColor,
        textBrightness = theme.textBrightness,
        accentColor = theme.infoColor,
        accentBrightness = theme.infoBrightness,
        accentFollow = theme.infoFollow,
        backgroundColor = theme.backgroundColor,
        backgroundBrightness = theme.backgroundBrightness,
        backgroundFollow = theme.backgroundFollow,
        buttonColor = theme.edgeColor,
        buttonBrightness = theme.edgeBrightness,
        buttonFollow = theme.edgeFollow,
        folderColor = theme.fileNameColor,
        folderBrightness = theme.fileNameBrightness,
        folderFollow = theme.fileNameFollow,
    )
}

/** 读 `xlreader_settings.txt.xlr`; 文件不存在或读坏了就返回默认值. */
internal fun readScreenSettings(file: File): ScreenSettings {
    val text = file.readText()
    return if (text.trimStart().startsWith("{")) readJsonScreenSettings(text) else readLegacyScreenSettings(text)
}

/** 生成 `xlreader_settings.txt.xlr` 的 JSON 内容. */
internal fun screenSettingsText(value: ScreenSettings): String = JsonText.stringify(
    mapOf(
        "screen" to mapOf(
            "fontsize" to mapOf(
                "max" to value.titleFontSize,
                "middle" to value.fontSize,
                "min" to value.smallFontSize,
                "flielist" to value.fileListFontSize,
            ),
            "distance" to mapOf(
                "section" to value.spacingLevel,
                "topscreen" to value.marginTop,
                "bottomscreen" to value.marginBottom,
                "other" to value.controlSpacing,
            ),
            "homehover" to mapOf(
                "top" to value.homeHoverTop,
                "bottom" to value.homeHoverBottom,
            ),
            "timeui" to timeDisplayToken(value.timeDisplay),
            "latestpath" to value.latestPath.orEmpty(),
            "lastbook" to value.lastBookPath.orEmpty(),
            "readerkeeplight" to value.keepScreenOn,
            "screenlight" to screenLightNumber(value.screenBrightness),
            "debug" to value.debug,
        ),
    ),
) + "\n"

/** 读主题文件; 没有内容时返回默认的一套 system. */
internal fun readThemeSet(file: File): ReaderThemeSet {
    val text = file.readText()
    return if (text.trimStart().startsWith("{")) readJsonThemeSet(text) else readLegacyThemeSet(text)
}

/** 生成主题文件的 JSON 内容. */
internal fun themeSetText(value: ReaderThemeSet): String {
    val themes = value.themes.ifEmpty { listOf(ReaderTheme()) }
    val using = value.usingIndex.coerceIn(0, themes.lastIndex)
    val items = themes.map { theme ->
        mapOf(
            "themename" to theme.name.replace("\"", ""),
            "textcolor" to colorJson(theme.textColor, theme.textBrightness, null),
            "edgecolor" to colorJson(theme.edgeColor, theme.edgeBrightness, theme.edgeFollow),
            "fliename" to colorJson(theme.fileNameColor, theme.fileNameBrightness, theme.fileNameFollow),
            "infocolor" to colorJson(theme.infoColor, theme.infoBrightness, theme.infoFollow),
            "backgroundcolor" to colorJson(theme.backgroundColor, theme.backgroundBrightness, theme.backgroundFollow),
        )
    }
    return JsonText.stringify(mapOf("usingitem" to using, "item" to items)) + "\n"
}

// ---- JSON 读取 ----

private fun readJsonScreenSettings(text: String): ScreenSettings {
    val root = runCatching { JsonText.parse(text) }.getOrNull().jsonObject()
    // 正常写出去的有 screen 这一层; 用户把外层删了也照读.
    val screen = (root["screen"] ?: root).jsonObject()
    val font = screen.jsonObject("fontsize")
    val distance = screen.jsonObject("distance")
    val hover = screen.jsonObject("homehover")
    val defaults = ScreenSettings()

    return ScreenSettings(
        titleFontSize = (font["max"].jsonInt() ?: defaults.titleFontSize)
            .coerceIn(ReaderPreferences.MIN_FONT_SIZE, ReaderPreferences.MAX_FONT_SIZE),
        fontSize = (font["middle"].jsonInt() ?: defaults.fontSize)
            .coerceIn(ReaderPreferences.MIN_FONT_SIZE, ReaderPreferences.MAX_FONT_SIZE),
        smallFontSize = (font["min"].jsonInt() ?: defaults.smallFontSize)
            .coerceIn(ReaderPreferences.MIN_FONT_SIZE, ReaderPreferences.MAX_FONT_SIZE),
        fileListFontSize = (font["flielist"].jsonInt() ?: defaults.fileListFontSize)
            .coerceIn(ReaderPreferences.MIN_FONT_SIZE, ReaderPreferences.MAX_FONT_SIZE),
        spacingLevel = (distance["section"].jsonInt() ?: defaults.spacingLevel)
            .coerceIn(ReaderPreferences.MIN_SPACING_LEVEL, ReaderPreferences.MAX_SPACING_LEVEL),
        marginTop = (distance["topscreen"].jsonInt() ?: defaults.marginTop)
            .coerceAtLeast(ReaderPreferences.MIN_MARGIN),
        marginBottom = (distance["bottomscreen"].jsonInt() ?: defaults.marginBottom)
            .coerceAtLeast(ReaderPreferences.MIN_MARGIN),
        controlSpacing = (distance["other"].jsonInt() ?: defaults.controlSpacing)
            .coerceIn(ReaderPreferences.MIN_CONTROL_SPACING, ReaderPreferences.MAX_CONTROL_SPACING),
        homeHoverTop = (hover["top"].jsonInt() ?: defaults.homeHoverTop)
            .coerceIn(ReaderPreferences.MIN_HOME_HOVER, ReaderPreferences.MAX_HOME_HOVER),
        homeHoverBottom = (hover["bottom"].jsonInt() ?: defaults.homeHoverBottom)
            .coerceIn(ReaderPreferences.MIN_HOME_HOVER, ReaderPreferences.MAX_HOME_HOVER),
        timeDisplay = parseTimeDisplay(screen["timeui"].jsonString()),
        latestPath = screen["latestpath"].jsonString()?.trim()?.takeIf { it.isNotEmpty() },
        lastBookPath = screen["lastbook"].jsonString()?.trim()?.takeIf { it.isNotEmpty() },
        keepScreenOn = screen["readerkeeplight"].jsonBool() ?: defaults.keepScreenOn,
        screenBrightness = parseScreenLight(screen["screenlight"]),
        debug = screen["debug"].jsonBool() ?: defaults.debug,
    )
}

private fun readJsonThemeSet(text: String): ReaderThemeSet {
    val root = runCatching { JsonText.parse(text) }.getOrNull().jsonObject()
    val using = root["usingitem"].jsonInt() ?: 0
    val themes = root["item"].jsonArray().mapNotNull { parseJsonTheme(it.jsonObject()) }
    if (themes.isEmpty()) return ReaderThemeSet.Default
    return ReaderThemeSet(themes = themes, usingIndex = using.coerceIn(0, themes.lastIndex))
}

private fun parseJsonTheme(values: Map<String, Any?>): ReaderTheme? {
    if (values.isEmpty()) return null
    val name = values["themename"]
        ?.jsonString()
        ?.trim()
        ?.trim('"', '\'')
        ?.takeIf { it.isNotEmpty() }
        ?: ReaderPreferences.DEFAULT_THEME_NAME
    val defaults = ReaderTheme(name = name)
    val text = values.jsonObject("textcolor")
    val edge = values.jsonObject("edgecolor")
    // 用户口径里这个键写作 fliename; 也接受拼写正确的 filename, 手改时不容易踩坑.
    val fileName = values["fliename"]?.jsonObject() ?: values.jsonObject("filename")
    val info = values.jsonObject("infocolor")
    val background = values.jsonObject("backgroundcolor")

    return ReaderTheme(
        name = name,
        textColor = rgbOfJson(text, defaults.textColor),
        textBrightness = brightnessOfJson(text, defaults.textBrightness),
        edgeColor = rgbOfJson(edge, defaults.edgeColor),
        edgeBrightness = brightnessOfJson(edge, defaults.edgeBrightness),
        edgeFollow = followOfJson(edge, defaults.edgeFollow),
        fileNameColor = rgbOfJson(fileName, defaults.fileNameColor),
        fileNameBrightness = brightnessOfJson(fileName, defaults.fileNameBrightness),
        fileNameFollow = followOfJson(fileName, defaults.fileNameFollow),
        infoColor = rgbOfJson(info, defaults.infoColor),
        infoBrightness = brightnessOfJson(info, defaults.infoBrightness),
        infoFollow = followOfJson(info, defaults.infoFollow),
        backgroundColor = rgbOfJson(background, defaults.backgroundColor),
        backgroundBrightness = brightnessOfJson(background, defaults.backgroundBrightness),
        backgroundFollow = followOfJson(background, defaults.backgroundFollow),
    )
}

private fun rgbOfJson(values: Map<String, Any?>, fallback: Int): Int {
    if (values.isEmpty()) return fallback
    return packRgb(
        values["r"].jsonInt() ?: redOf(fallback),
        values["g"].jsonInt() ?: greenOf(fallback),
        values["b"].jsonInt() ?: blueOf(fallback),
    )
}

/** 亮度写成百分数 (90 表示 90%); 也接受 0.9 这种小数写法. */
private fun brightnessOfJson(values: Map<String, Any?>, fallback: Float): Float {
    val raw = values["s"] ?: return fallback
    val number = raw.jsonNumber()
    if (number != null) {
        return if (number % 1.0 != 0.0) number.toFloat().coerceIn(0f, 1f) else (number / 100.0).toFloat().coerceIn(0f, 1f)
    }
    val token = raw.jsonString()?.trim().orEmpty()
    if (token.isEmpty()) return fallback
    return if (token.contains('.')) {
        token.toFloatOrNull()?.coerceIn(0f, 1f) ?: fallback
    } else {
        ((token.toIntOrNull() ?: return fallback) / 100f).coerceIn(0f, 1f)
    }
}

private fun followOfJson(values: Map<String, Any?>, fallback: Boolean): Boolean =
    values["a"]?.jsonBool() ?: fallback

private fun colorJson(rgb: Int, brightness: Float, follow: Boolean?): Map<String, Any?> = buildMap {
    put("r", redOf(rgb))
    put("g", greenOf(rgb))
    put("b", blueOf(rgb))
    put("s", (brightness.coerceIn(0f, 1f) * 100).roundToInt())
    if (follow != null) put("a", if (follow) 1 else 0)
}

// ---- 旧文本格式 (2026-11-14 之前) 的解析, 只用于把老文件迁移成 JSON ----

private fun readLegacyScreenSettings(text: String): ScreenSettings {
    val screen = blockOf(text, "screen") ?: text
    val font = pairs(blockOf(screen, "fontsize") ?: "")
    val distance = pairs(blockOf(screen, "distance") ?: "")
    val hover = pairs(blockOf(screen, "homehover") ?: "")
    val defaults = ScreenSettings()

    return ScreenSettings(
        titleFontSize = (font["max"]?.toIntOrNull() ?: defaults.titleFontSize)
            .coerceIn(ReaderPreferences.MIN_FONT_SIZE, ReaderPreferences.MAX_FONT_SIZE),
        fontSize = (font["middle"]?.toIntOrNull() ?: defaults.fontSize)
            .coerceIn(ReaderPreferences.MIN_FONT_SIZE, ReaderPreferences.MAX_FONT_SIZE),
        smallFontSize = (font["min"]?.toIntOrNull() ?: defaults.smallFontSize)
            .coerceIn(ReaderPreferences.MIN_FONT_SIZE, ReaderPreferences.MAX_FONT_SIZE),
        fileListFontSize = (font["flielist"]?.toIntOrNull() ?: defaults.fileListFontSize)
            .coerceIn(ReaderPreferences.MIN_FONT_SIZE, ReaderPreferences.MAX_FONT_SIZE),
        spacingLevel = (distance["section"]?.toIntOrNull() ?: defaults.spacingLevel)
            .coerceIn(ReaderPreferences.MIN_SPACING_LEVEL, ReaderPreferences.MAX_SPACING_LEVEL),
        marginTop = (distance["topscreen"]?.toIntOrNull() ?: defaults.marginTop)
            .coerceAtLeast(ReaderPreferences.MIN_MARGIN),
        marginBottom = (distance["bottomscreen"]?.toIntOrNull() ?: defaults.marginBottom)
            .coerceAtLeast(ReaderPreferences.MIN_MARGIN),
        controlSpacing = (distance["other"]?.toIntOrNull() ?: defaults.controlSpacing)
            .coerceIn(ReaderPreferences.MIN_CONTROL_SPACING, ReaderPreferences.MAX_CONTROL_SPACING),
        homeHoverTop = (hover["top"]?.toIntOrNull() ?: defaults.homeHoverTop)
            .coerceIn(ReaderPreferences.MIN_HOME_HOVER, ReaderPreferences.MAX_HOME_HOVER),
        homeHoverBottom = (hover["bottom"]?.toIntOrNull() ?: defaults.homeHoverBottom)
            .coerceIn(ReaderPreferences.MIN_HOME_HOVER, ReaderPreferences.MAX_HOME_HOVER),
        timeDisplay = parseTimeDisplay(blockOf(screen, "timeui")),
        latestPath = blockOf(screen, "latestpath")?.trim()?.takeIf { it.isNotEmpty() },
        keepScreenOn = parseFlag(blockOf(screen, "readerkeeplight"), defaults.keepScreenOn),
        screenBrightness = parseLegacyScreenLight(blockOf(screen, "screenlight")),
    )
}

private fun readLegacyThemeSet(text: String): ReaderThemeSet {
    val using = Regex("usingitem\\s*:\\s*(\\d+)").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    val themes = blocksOf(text, "item").mapNotNull(::parseLegacyTheme)
    if (themes.isEmpty()) return ReaderThemeSet.Default
    return ReaderThemeSet(themes = themes, usingIndex = using.coerceIn(0, themes.lastIndex))
}

private fun parseLegacyTheme(item: String): ReaderTheme? {
    val values = pairs(item)
    if (values.isEmpty()) return null
    val name = values["themename"]
        ?.trim()
        ?.trim('"', '\'')
        ?.takeIf { it.isNotEmpty() }
        ?: ReaderPreferences.DEFAULT_THEME_NAME
    val defaults = ReaderTheme(name = name)
    val text = values["textcolor"]
    val edge = values["edgecolor"]
    // 用户口径里这个键写作 fliename; 也接受拼写正确的 filename, 手改时不容易踩坑.
    val fileName = values["fliename"] ?: values["filename"]
    val info = values["infocolor"]
    val background = values["backgroundcolor"]

    return ReaderTheme(
        name = name,
        textColor = rgbOf(text, defaults.textColor),
        textBrightness = brightnessOf(text, defaults.textBrightness),
        edgeColor = rgbOf(edge, defaults.edgeColor),
        edgeBrightness = brightnessOf(edge, defaults.edgeBrightness),
        edgeFollow = followOf(edge, defaults.edgeFollow),
        fileNameColor = rgbOf(fileName, defaults.fileNameColor),
        fileNameBrightness = brightnessOf(fileName, defaults.fileNameBrightness),
        fileNameFollow = followOf(fileName, defaults.fileNameFollow),
        infoColor = rgbOf(info, defaults.infoColor),
        infoBrightness = brightnessOf(info, defaults.infoBrightness),
        infoFollow = followOf(info, defaults.infoFollow),
        backgroundColor = rgbOf(background, defaults.backgroundColor),
        backgroundBrightness = brightnessOf(background, defaults.backgroundBrightness),
        backgroundFollow = followOf(background, defaults.backgroundFollow),
    )
}

private fun rgbOf(raw: String?, fallback: Int): Int {
    val values = pairs(raw.orEmpty())
    if (values.isEmpty()) return fallback
    return packRgb(
        values["r"]?.toIntOrNull() ?: redOf(fallback),
        values["g"]?.toIntOrNull() ?: greenOf(fallback),
        values["b"]?.toIntOrNull() ?: blueOf(fallback),
    )
}

/** 亮度写成百分数 (90 表示 90%); 也接受 0..1 的小数写法. */
private fun brightnessOf(raw: String?, fallback: Float): Float {
    val token = pairs(raw.orEmpty())["s"]?.trim().orEmpty()
    if (token.isEmpty()) return fallback
    return if (token.contains('.')) {
        token.toFloatOrNull()?.coerceIn(0f, 1f) ?: fallback
    } else {
        ((token.toIntOrNull() ?: return fallback) / 100f).coerceIn(0f, 1f)
    }
}

private fun followOf(raw: String?, fallback: Boolean): Boolean {
    val token = pairs(raw.orEmpty())["a"]?.trim().orEmpty()
    if (token.isEmpty()) return fallback
    return parseFlag(token, fallback)
}

// ---- 解析小工具 ----

/** 取第一段 `name{...}` 的花括号内容. */
private fun blockOf(text: String, name: String): String? = blocksOf(text, name).firstOrNull()

/** 取全部 `name{...}` 的花括号内容, 用于主题文件里一串 item. */
private fun blocksOf(text: String, name: String): List<String> {
    val result = mutableListOf<String>()
    val marker = "$name{"
    var from = 0

    while (true) {
        val start = text.indexOf(marker, from)
        if (start < 0) break
        // 避免把 usingitem 里的 item 当成块名 (前面是字母就当单词的一部分).
        val prev = text.getOrNull(start - 1)
        if (prev != null && (prev.isLetterOrDigit() || prev == '_')) {
            from = start + 1
            continue
        }
        val open = start + marker.length - 1
        var depth = 0
        var end = -1
        var i = open
        while (i < text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        end = i
                        break
                    }
                }
            }
            i++
        }
        if (end < 0) break
        result.add(text.substring(open + 1, end))
        from = end + 1
    }
    return result
}

/** 把一段 `key:value,key:value` 拆成 map; 也支持 `key{value}` (主题名就是这样写的). */
private fun pairs(content: String): Map<String, String> {
    val result = LinkedHashMap<String, String>()
    var depth = 0
    var start = 0

    fun flush(end: Int) {
        val part = content.substring(start, end).trim()
        if (part.isEmpty()) return
        val brace = part.indexOf('{')
        val colon = part.indexOf(':')
        if (brace > 0 && (colon < 0 || brace < colon)) {
            // key{...}: 第一个花括号前是键, 花括号里是值; 值里可能还有一层冒号 (颜色).
            val key = part.substring(0, brace).trim()
            val close = part.lastIndexOf('}')
            val value = if (close > brace) part.substring(brace + 1, close).trim() else ""
            if (key.isNotEmpty()) result[key] = value
            return
        }
        if (colon <= 0) return
        val key = part.substring(0, colon).trim()
        val value = part.substring(colon + 1).trim()
        if (key.isNotEmpty()) result[key] = value
    }

    for (i in content.indices) {
        when (content[i]) {
            '{' -> depth++
            '}' -> depth--
            ',' -> if (depth == 0) {
                flush(i)
                start = i + 1
            }
        }
    }
    flush(content.length)
    return result
}

private fun parseFlag(raw: String?, fallback: Boolean): Boolean = when (raw?.trim()?.lowercase()) {
    "true", "1", "on", "yes" -> true
    "false", "0", "off", "no" -> false
    else -> fallback
}

private fun parseTimeDisplay(raw: String?): TimeDisplay = when (raw?.trim()?.lowercase()) {
    "wearui", "wear" -> TimeDisplay.Wear
    "none" -> TimeDisplay.None
    else -> TimeDisplay.Phone
}

private fun timeDisplayToken(value: TimeDisplay): String = when (value) {
    TimeDisplay.Wear -> "wearui"
    TimeDisplay.Phone -> "phoneui"
    TimeDisplay.None -> "none"
}

/** 屏幕亮度: -1 表示跟随系统, 其余按 10..100 的百分数写, 也接受 0..1 小数. */
private fun parseLegacyScreenLight(raw: String?): Float {
    val token = raw?.trim().orEmpty()
    if (token.isEmpty()) return ReaderPreferences.BRIGHTNESS_SYSTEM
    return screenLightOf(token.toDoubleOrNull() ?: return ReaderPreferences.BRIGHTNESS_SYSTEM)
}

/** 屏幕亮度 (JSON 里的数字或字符串): -1 跟随系统, 0..1 小数或 10..100 百分数. */
private fun parseScreenLight(raw: Any?): Float {
    val number = raw.jsonNumber() ?: return ReaderPreferences.BRIGHTNESS_SYSTEM
    return screenLightOf(number)
}

private fun screenLightOf(number: Double): Float = when {
    number < 0.0 -> ReaderPreferences.BRIGHTNESS_SYSTEM
    number <= 1.0 -> number.toFloat().coerceIn(0f, 1f)
    else -> (number / 100.0).toFloat().coerceIn(0f, 1f)
}

/** 屏幕亮度写回文件: 跟随系统写 -1, 其余写 10..100 的百分数. */
private fun screenLightNumber(value: Float): Int =
    if (value < 0f) -1 else (value.coerceIn(0f, 1f) * 100).roundToInt()
