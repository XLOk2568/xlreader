package com.xialiangok.xlreader.data

import androidx.compose.runtime.Immutable

/**
 * 一套主题.
 *
 * 五色: 正文 / 边缘 / 文件名 / 信息(强调) / 背景.
 * 除正文外每项都带一个「亮度跟随」开关 [edgeFollow] 等: 打开后,
 * 正文亮度相对默认 90% 变了多少倍, 这一项的显示亮度也跟着乘多少倍.
 *
 * 文件格式见 SettingsFile.kt 里的读写实现, 对应 xlreader_settings_theme.txt.xlr.
 */
@Immutable
data class ReaderTheme(
    /** 主题名, 允许中文. */
    val name: String = ReaderPreferences.DEFAULT_THEME_NAME,
    /** 正文文字颜色. */
    val textColor: Int = ReaderPreferences.DEFAULT_TEXT_COLOR,
    /** 正文亮度 (原始值), 其他项的跟随基准. */
    val textBrightness: Float = ReaderPreferences.DEFAULT_TEXT_BRIGHTNESS,
    /** 边缘色: 按钮与列表项的描边. */
    val edgeColor: Int = ReaderPreferences.DEFAULT_BUTTON_COLOR,
    val edgeBrightness: Float = ReaderPreferences.DEFAULT_BUTTON_BRIGHTNESS,
    val edgeFollow: Boolean = true,
    /** 文件 / 文件夹名颜色. */
    val fileNameColor: Int = ReaderPreferences.DEFAULT_FOLDER_COLOR,
    val fileNameBrightness: Float = ReaderPreferences.DEFAULT_FOLDER_BRIGHTNESS,
    val fileNameFollow: Boolean = true,
    /** 信息色, 也就是强调色; 当前章节 / 最近打开 / 目录开关条共用它. */
    val infoColor: Int = ReaderPreferences.DEFAULT_ACCENT_COLOR,
    val infoBrightness: Float = ReaderPreferences.DEFAULT_ACCENT_BRIGHTNESS,
    val infoFollow: Boolean = true,
    /** 背景色. */
    val backgroundColor: Int = ReaderPreferences.DEFAULT_BACKGROUND_COLOR,
    val backgroundBrightness: Float = ReaderPreferences.DEFAULT_BACKGROUND_BRIGHTNESS,
    val backgroundFollow: Boolean = true,
)

/** 主题文件里的全部主题 + 当前使用的那一项 (0 起). */
data class ReaderThemeSet(
    val themes: List<ReaderTheme> = listOf(ReaderTheme()),
    val usingIndex: Int = 0,
) {
    /** 当前生效的主题; 下标越界时退回第一个, 文件被手改坏也不会崩. */
    val active: ReaderTheme
        get() = themes.getOrNull(usingIndex)
            ?: themes.firstOrNull()
            ?: ReaderTheme()

    companion object {
        /** 没有主题文件时生成的内容: 只有一套 system. */
        val Default = ReaderThemeSet()
    }
}

/** 把当前生效主题展开成一份偏好; 设置页与正文页读的都是这份. */
fun ReaderPreferences.withTheme(theme: ReaderTheme): ReaderPreferences = copy(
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

/** 反向: 把偏好里的颜色收回成一套主题, 写盘时用. */
fun ReaderPreferences.toTheme(name: String = themeName): ReaderTheme = ReaderTheme(
    name = name,
    textColor = textColor,
    textBrightness = textBrightness,
    edgeColor = buttonColor,
    edgeBrightness = buttonBrightness,
    edgeFollow = buttonFollow,
    fileNameColor = folderColor,
    fileNameBrightness = folderBrightness,
    fileNameFollow = folderFollow,
    infoColor = accentColor,
    infoBrightness = accentBrightness,
    infoFollow = accentFollow,
    backgroundColor = backgroundColor,
    backgroundBrightness = backgroundBrightness,
    backgroundFollow = backgroundFollow,
)
