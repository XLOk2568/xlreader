package com.xialiangok.xlreader.presentation.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import com.xialiangok.xlreader.data.ReaderTheme
import com.xialiangok.xlreader.data.ReaderThemeSet
import com.xialiangok.xlreader.data.applyBrightness
import com.xialiangok.xlreader.data.blueOf
import com.xialiangok.xlreader.data.followedBrightness
import com.xialiangok.xlreader.data.greenOf
import com.xialiangok.xlreader.data.packRgb
import com.xialiangok.xlreader.data.redOf
import com.xialiangok.xlreader.data.stepBrightness
import com.xialiangok.xlreader.data.stepChannel
import com.xialiangok.xlreader.presentation.BindGestureActions
import com.xialiangok.xlreader.presentation.scrollByDp
import com.xialiangok.xlreader.presentation.theme.readerButtonBorder
import com.xialiangok.xlreader.presentation.theme.readerButtonColors
import com.xialiangok.xlreader.presentation.theme.rgbColor
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 主题设置页.
 *
 * 从设置页的「主题设置」按钮进来. 颜色不再散落在设置页的两个分组里,
 * 统一在这里按主题管理:
 * - 主题列表可切换 / 新建 / 删除, 当前使用的那套打勾;
 * - 每套主题五色: 正文 / 边缘 / 文件名 / 信息(强调) / 背景;
 * - 除正文外每色可单独开关「亮度跟随正文」 (对应主题文件里的 a 标志):
 *   正文亮度相对默认 90% 变了多少倍, 这一项的显示亮度就跟着乘多少倍,
 *   界面上把原始亮度与显示亮度都列出来.
 *
 * 当前章节 / 最近打开 / 强调 / 目录开关条四者已经合并成同一个信息色,
 * 所以这里不再有它们各自的条目.
 *
 * 数据落在私有目录 shared_prefs 的 xlreader_settings_theme.txt.xlr (JSON), 没文件时自动生成
 * 一套 system.
 */
@Composable
fun SettingsThemeScreen(
    themes: ReaderThemeSet,
    onThemesChange: (ReaderThemeSet) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    BindGestureActions(
        onBack = onBack,
        onScrollBy = { delta -> scope.launch { scrollByDp(listState, delta, density) } },
    )

    val theme = themes.active
    val bodyBrightness = theme.textBrightness
    val usingIndex = themes.usingIndex.coerceIn(0, themes.themes.lastIndex.coerceAtLeast(0))

    /** 只改当前使用的那套主题, 其余主题原样保留. */
    fun updateActive(transform: (ReaderTheme) -> ReaderTheme) {
        if (themes.themes.isEmpty()) return
        val updated = themes.themes.toMutableList()
        updated[usingIndex] = transform(updated[usingIndex])
        onThemesChange(themes.copy(themes = updated))
    }

    WearListScreen(listState = listState) {
        item {
            ListHeader {
                Text(
                    text = "主题",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
        }

        // ---- 主题列表 ----
        item(key = "theme.list.header") {
            ListSubHeader {
                Text(
                    text = "主题列表",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
        }
        themes.themes.forEachIndexed { index, item ->
            item(key = "theme.pick.$index") {
                val selected = index == usingIndex
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Button(
                        onClick = { onThemesChange(themes.copy(usingIndex = index)) },
                        shape = RectangleShape,
                        colors = readerButtonColors(),
                        border = readerButtonBorder(),
                    ) {
                        Text(
                            text = if (selected) "✓ ${item.name}" else item.name,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
            }
        }
        item(key = "theme.add") {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Button(
                    onClick = {
                        // 复制当前主题当新主题, 名字自动取一个没被占用的编号.
                        val used = themes.themes.map { it.name }.toSet()
                        var number = themes.themes.size + 1
                        while ("主题$number" in used) number += 1
                        val created = theme.copy(name = "主题$number")
                        onThemesChange(
                            ReaderThemeSet(
                                themes = themes.themes + created,
                                usingIndex = themes.themes.size,
                            ),
                        )
                    },
                    shape = RectangleShape,
                    colors = readerButtonColors(),
                    border = readerButtonBorder(),
                ) {
                    Text("新建主题", textAlign = TextAlign.Center)
                }
            }
        }
        if (themes.themes.size > 1) {
            item(key = "theme.delete") {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Button(
                        onClick = {
                            val remaining = themes.themes.filterIndexed { index, _ -> index != usingIndex }
                            onThemesChange(ReaderThemeSet(themes = remaining, usingIndex = 0))
                        },
                        shape = RectangleShape,
                        colors = readerButtonColors(),
                        border = readerButtonBorder(),
                    ) {
                        Text("删除当前主题", textAlign = TextAlign.Center)
                    }
                }
            }
        }

        // ---- 当前主题的五色 ----
        themeColorSection(
            title = "正文文字",
            keyPrefix = "theme.text",
            color = theme.textColor,
            brightness = theme.textBrightness,
            follow = null,
            bodyBrightness = bodyBrightness,
            onColorChange = { newColor -> updateActive { it.copy(textColor = newColor) } },
            onBrightnessChange = { newValue -> updateActive { it.copy(textBrightness = newValue) } },
            onFollowChange = {},
        )
        themeColorSection(
            title = "边缘色 (按钮/列表描边)",
            keyPrefix = "theme.edge",
            color = theme.edgeColor,
            brightness = theme.edgeBrightness,
            follow = theme.edgeFollow,
            bodyBrightness = bodyBrightness,
            onColorChange = { newColor -> updateActive { it.copy(edgeColor = newColor) } },
            onBrightnessChange = { newValue -> updateActive { it.copy(edgeBrightness = newValue) } },
            onFollowChange = { newValue -> updateActive { it.copy(edgeFollow = newValue) } },
        )
        themeColorSection(
            title = "文件名颜色",
            keyPrefix = "theme.fileName",
            color = theme.fileNameColor,
            brightness = theme.fileNameBrightness,
            follow = theme.fileNameFollow,
            bodyBrightness = bodyBrightness,
            onColorChange = { newColor -> updateActive { it.copy(fileNameColor = newColor) } },
            onBrightnessChange = { newValue -> updateActive { it.copy(fileNameBrightness = newValue) } },
            onFollowChange = { newValue -> updateActive { it.copy(fileNameFollow = newValue) } },
        )
        themeColorSection(
            title = "强调色 (信息色)",
            keyPrefix = "theme.info",
            color = theme.infoColor,
            brightness = theme.infoBrightness,
            follow = theme.infoFollow,
            bodyBrightness = bodyBrightness,
            onColorChange = { newColor -> updateActive { it.copy(infoColor = newColor) } },
            onBrightnessChange = { newValue -> updateActive { it.copy(infoBrightness = newValue) } },
            onFollowChange = { newValue -> updateActive { it.copy(infoFollow = newValue) } },
        )
        themeColorSection(
            title = "背景色",
            keyPrefix = "theme.background",
            color = theme.backgroundColor,
            brightness = theme.backgroundBrightness,
            follow = theme.backgroundFollow,
            bodyBrightness = bodyBrightness,
            onColorChange = { newColor -> updateActive { it.copy(backgroundColor = newColor) } },
            onBrightnessChange = { newValue -> updateActive { it.copy(backgroundBrightness = newValue) } },
            onFollowChange = { newValue -> updateActive { it.copy(backgroundFollow = newValue) } },
        )

        item { ControlSpacer() }
        item {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Button(
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RectangleShape,
                    colors = readerButtonColors(),
                    border = readerButtonBorder(),
                ) {
                    Text("返回", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        item {
            Text(
                text = THEME_HINT,
                style = MaterialTheme.typography.bodyExtraSmall,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * 一组「标题 + 预览 + RGB + 亮度 + 跟随开关」.
 *
 * [follow] 传 null 表示正文这组, 它自己就是亮度基准, 不显示跟随开关.
 */
private fun LazyListScope.themeColorSection(
    title: String,
    keyPrefix: String,
    color: Int,
    brightness: Float,
    follow: Boolean?,
    bodyBrightness: Float,
    onColorChange: (Int) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onFollowChange: (Boolean) -> Unit,
) {
    item(key = "$keyPrefix.header") {
        ListSubHeader {
            Text(
                text = title,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
    }
    item(key = "$keyPrefix.preview") {
        // 预览用真正会画到屏幕上的颜色 (已按跟随开关算过显示亮度).
        val shown = applyBrightness(color, followedBrightness(brightness, follow == true, bodyBrightness))
        Text(
            text = "#%02X%02X%02X  %s".format(redOf(shown), greenOf(shown), blueOf(shown), title),
            color = rgbColor(shown),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "$keyPrefix.channels") {
        ColorChannelRows(rgb = color, onRgbChange = onColorChange)
    }
    item(key = "$keyPrefix.brightness") {
        Column {
            StepRow(
                label = "亮度",
                value = percentText(brightness),
                onMinus = { onBrightnessChange(stepBrightness(brightness, -1)) },
                onPlus = { onBrightnessChange(stepBrightness(brightness, +1)) },
            )
            if (follow == true) {
                // 用户口径: 亮度跟随开启时, 把原始亮度和实际显示亮度都列出来.
                val shown = followedBrightness(brightness, true, bodyBrightness)
                Text(
                    text = "显示亮度 ${percentText(shown)}",
                    style = MaterialTheme.typography.bodyExtraSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
    if (follow != null) {
        item(key = "$keyPrefix.follow") {
            SwitchButton(
                checked = follow,
                onCheckedChange = onFollowChange,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "亮度跟随正文",
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** R / G / B 三行, 每次走 1 档. */
@Composable
private fun ColorChannelRows(rgb: Int, onRgbChange: (Int) -> Unit) {
    val red = redOf(rgb)
    val green = greenOf(rgb)
    val blue = blueOf(rgb)
    Column {
        StepRow(
            label = "R",
            value = red.toString(),
            onMinus = { onRgbChange(packRgb(stepChannel(red, -1), green, blue)) },
            onPlus = { onRgbChange(packRgb(stepChannel(red, +1), green, blue)) },
        )
        StepRow(
            label = "G",
            value = green.toString(),
            onMinus = { onRgbChange(packRgb(red, stepChannel(green, -1), blue)) },
            onPlus = { onRgbChange(packRgb(red, stepChannel(green, +1), blue)) },
        )
        StepRow(
            label = "B",
            value = blue.toString(),
            onMinus = { onRgbChange(packRgb(red, green, stepChannel(blue, -1))) },
            onPlus = { onRgbChange(packRgb(red, green, stepChannel(blue, +1))) },
        )
    }
}

/** 亮度文案; 允许 0%, 不用 [com.xialiangok.xlreader.data.formatBrightness] 的 1% 下限. */
private fun percentText(value: Float): String =
    "${(value.coerceIn(0f, 1f) * 100).roundToInt()}%"

private const val THEME_HINT =
    "改动立即生效\n" +
            "跟随正文: 亮度按正文同一比例缩放"

