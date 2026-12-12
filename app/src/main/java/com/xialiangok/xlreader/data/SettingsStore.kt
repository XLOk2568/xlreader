package com.xialiangok.xlreader.data

import android.content.Context
import java.io.File
import java.util.concurrent.Executors

/**
 * 阅读偏好设置.
 *
 * 2026-11-14 起: 字号 / 边距 / 时间 UI / 上次目录 / 上次打开的书 / 常亮 / 屏幕亮度 / 调试日志
 * 写进私有目录 `shared_prefs` 里的 `xlreader_settings.txt.xlr`; 颜色写进同目录的
 * `xlreader_settings_theme.txt.xlr`. 两份都是 JSON, 用户可以直接改.
 *
 * 不再使用 SharedPreferences 的 `xlreader_settings.xml`: 最近打开的书路径也搬进了设置文件
 * ([ScreenSettings.lastBookPath]). 体感手势仍由 SenseStore 用自己那份 SharedPreferences 存.
 */
class SettingsStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefsDir = File(appContext.dataDir, SHARED_PREFS_DIR)
    private val settingsFile = File(prefsDir, SETTINGS_FILE_NAME)
    private val themeFile = File(prefsDir, THEME_FILE_NAME)
    private val ioLock = Any()

    /**
     * 上次浏览的目录写得很频繁 (每进一个目录一次), 不在这条路上做同步 IO.
     * 单线程串行写, 后来的目录一定覆盖先前的.
     */
    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "xlreader-settings").apply { isDaemon = true }
    }

    /** 读取全部偏好, 越界或损坏的值都会被夹回合法范围. */
    fun read(): ReaderPreferences = loadScreenSettings().toPreferences(readThemes().active)

    /** 写回字号 / 边距等活动设置, 同时把当前颜色收回主题文件里的当前主题. */
    fun save(value: ReaderPreferences) {
        val themes = readThemes()
        val active = themes.active
        val updatedThemes = themes.copy(
            themes = themes.themes.mapIndexed { index, theme ->
                if (index == themes.usingIndex) value.toTheme(value.themeName.ifBlank { active.name }) else theme
            },
        )
        writeText(themeFile, themeSetText(updatedThemes))

        val screen = loadScreenSettings().copy(
            titleFontSize = value.titleFontSize
                .coerceIn(ReaderPreferences.MIN_FONT_SIZE, ReaderPreferences.MAX_FONT_SIZE),
            fontSize = value.fontSize
                .coerceIn(ReaderPreferences.MIN_FONT_SIZE, ReaderPreferences.MAX_FONT_SIZE),
            smallFontSize = value.smallFontSize
                .coerceIn(ReaderPreferences.MIN_FONT_SIZE, ReaderPreferences.MAX_FONT_SIZE),
            fileListFontSize = value.fileListFontSize
                .coerceIn(ReaderPreferences.MIN_FONT_SIZE, ReaderPreferences.MAX_FONT_SIZE),
            spacingLevel = value.spacingLevel
                .coerceIn(ReaderPreferences.MIN_SPACING_LEVEL, ReaderPreferences.MAX_SPACING_LEVEL),
            marginTop = value.marginTop.coerceAtLeast(ReaderPreferences.MIN_MARGIN),
            marginBottom = value.marginBottom.coerceAtLeast(ReaderPreferences.MIN_MARGIN),
            controlSpacing = value.controlSpacing
                .coerceIn(ReaderPreferences.MIN_CONTROL_SPACING, ReaderPreferences.MAX_CONTROL_SPACING),
            homeHoverTop = value.homeHoverTop
                .coerceIn(ReaderPreferences.MIN_HOME_HOVER, ReaderPreferences.MAX_HOME_HOVER),
            homeHoverBottom = value.homeHoverBottom
                .coerceIn(ReaderPreferences.MIN_HOME_HOVER, ReaderPreferences.MAX_HOME_HOVER),
            keepScreenOn = value.keepScreenOn,
            timeDisplay = value.timeDisplay,
            screenBrightness = value.screenBrightness,
            debug = value.debug,
        )
        writeText(settingsFile, screenSettingsText(screen))
    }

    /** 主题页保存整套主题 (含 usingitem). */
    fun saveThemes(value: ReaderThemeSet) {
        writeText(themeFile, themeSetText(value))
    }

    /** 读主题文件, 没有就生成默认的一套 system. */
    fun readThemes(): ReaderThemeSet {
        ensureThemeFile()
        return runCatching { readThemeSet(themeFile) }.getOrElse { ReaderThemeSet.Default }
    }

    /** 上次浏览的目录, 没记录过 (或那本目录已经被删了) 返回 null. */
    fun readBrowserDir(): String? = loadScreenSettings().latestPath

    /** 调试日志开关是不是开着; 崩溃处理器在写日志前会读一次. */
    fun isDebugEnabled(): Boolean = loadScreenSettings().debug

    /**
     * 记下当前浏览的目录, 下次启动直接回到这里.
     *
     * 设置文件是普通文本, 每次进出目录都整份重写; 用单线程后台写避免在这条路径上做同步 IO.
     */
    fun saveBrowserDir(path: String) {
        val screen = loadScreenSettings().copy(latestPath = path)
        writer.execute {
            runCatching { writeText(settingsFile, screenSettingsText(screen)) }
        }
    }

    /**
     * 最近一次打开的那本 epub, 没记录过返回 null.
     *
     * 这**不是**「上次停在哪个目录」的替代品, 目录走 [readBrowserDir] (设置文件里的 latestpath).
     * 它只用来给文件列表做一次启动定位, 和书并排的 DirInfo.xlr 万一被删了,
     * 还能退回「上次打开的那本书」这个位置.
     */
    fun readLastBookPath(): String? = loadScreenSettings().lastBookPath

    /** 记下最近一次打开的 epub. */
    fun saveLastBookPath(path: String) {
        val screen = loadScreenSettings().copy(lastBookPath = path)
        writer.execute {
            runCatching { writeText(settingsFile, screenSettingsText(screen)) }
        }
    }

    private fun loadScreenSettings(): ScreenSettings {
        ensureSettingsFile()
        return runCatching { readScreenSettings(settingsFile) }.getOrElse { ScreenSettings() }
    }

    /** 首次运行 (或刚从旧版本升级) 时把设置文件建出来; 旧位置的文本格式会迁移成 JSON. */
    private fun ensureSettingsFile() {
        if (settingsFile.isFile) return
        val legacy = File(appContext.dataDir, SETTINGS_FILE_NAME)
        val value = if (legacy.isFile) {
            runCatching { readScreenSettings(legacy) }.getOrElse { ScreenSettings() }
        } else {
            ScreenSettings()
        }
        writeText(settingsFile, screenSettingsText(value))
        // 迁移成功才删旧的; 写失败时旧文件留着, 下次启动还能再迁移一次.
        if (settingsFile.isFile) legacy.delete()
    }

    private fun ensureThemeFile() {
        if (themeFile.isFile) return
        val legacy = File(appContext.dataDir, THEME_FILE_NAME)
        val value = if (legacy.isFile) {
            runCatching { readThemeSet(legacy) }.getOrElse { ReaderThemeSet.Default }
        } else {
            ReaderThemeSet.Default
        }
        writeText(themeFile, themeSetText(value))
        if (themeFile.isFile) legacy.delete()
    }

    /**
     * 先写临时文件再改名, 读写并发时不会读到被截断的半份文件.
     * 改名在 Android 的 ext4 上是原子的, 失败就退回直接覆盖.
     */
    private fun writeText(file: File, text: String) {
        synchronized(ioLock) {
            runCatching {
                file.parentFile?.mkdirs()
                val temp = File(file.parentFile, file.name + ".tmp")
                temp.writeText(text)
                if (!temp.renameTo(file)) {
                    file.writeText(text)
                    temp.delete()
                }
            }
        }
    }
}
