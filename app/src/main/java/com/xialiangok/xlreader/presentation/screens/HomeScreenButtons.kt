package com.xialiangok.xlreader.presentation.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.Text
import com.xialiangok.xlreader.data.TimeDisplay
import com.xialiangok.xlreader.presentation.theme.LocalReaderPreferences
import com.xialiangok.xlreader.presentation.theme.readerButtonBorder
import com.xialiangok.xlreader.presentation.theme.readerButtonColors

/**
 * 文件列表的几种模式, 顺序就是模式选择框里从上到下依次列出来的顺序.
 *
 * 浏览模式是正常状态: 点条目就是进目录 / 开书.
 * 选择模式每项左侧多一个复选框, 操作区换成移动 / 复制 / 粘贴 / 删除;
 * 快速分类模式跟选择模式一样点本体进目录, 但只有文件夹带复选框 (挑出来的文件夹写进
 * shared_prefs 的 xlreader_lanfastflie.txt.xlr, 局域网传文件时按它覆盖同名文件);
 * 重命名模式只能选一项, 操作区换成重命名; 插件模式列出可用的插件.
 */
internal enum class FileMode(val label: String) {
    Select("选择模式"),
    QuickClassify("快速分类"),
    Rename("重命名模式"),
    Plugin("插件模式"),
    Browse("浏览模式"),
}

/**
 * 文件列表底部那一整块按钮 (上一级 / 快速定位 / 模式 / 其他).
 *
 * 2026-10-31 起它们不再钉在文件列表末尾, 而是单独一页;
 * 2026-11-14 起 PhoneUI / None 时由文件列表顶部的「▽ 时间 ▽」点开 (WearUI 仍用悬浮按钮):
 * 这一页顶部是「△ 时间 △」(两个三角一起朝上), 单击它或列表空白处 (或系统返回) 回到文件列表.
 * 2026-11-29 起模式选择挪进单独的询问框 ([ChooseModeDialog], 见 choosemodel.kt):
 * 这一页只留一个「选择模式(...) ▶」入口, 不再原地展开模式列表.
 *
 * @param currentMode  正在使用的模式, 显示在「选择模式(...)」里并打勾.
 * @param onSelectMode 选了某个模式.
 * @param canNavigateUp 当前不在存储根目录 (根目录没有上一级可回).
 * @param onNavigateUp 返回上一级目录.
 * @param onLocate     快速定位到当前文件夹里 DirInfo.xlr 记着的那本书.
 * @param onClose      关掉这一页, 回到文件列表.
 * @param actions      各模式自己的操作按钮. 由文件列表页提供: 那些操作依赖列表页的勾选 /
 *   剪贴板 / 弹窗状态, 放在这一页得把一大堆状态和回调搬过来, 不划算.
 */
@Composable
internal fun HomeScreenButtons(
    currentMode: FileMode,
    onSelectMode: (FileMode) -> Unit,
    canNavigateUp: Boolean,
    onNavigateUp: () -> Unit,
    onLocate: () -> Unit,
    onClose: () -> Unit,
    listState: LazyListState,
    actions: LazyListScope.() -> Unit,
) {
    // 这一页是「悬浮按钮点开」的附页: 返回只关掉它, 不该把文件列表也退掉.
    BackHandler(onBack = onClose)

    // 模式选择框开没开. 只活在这一页: 关掉这一页再进来是关着的.
    var modeChoosing by remember { mutableStateOf(false) }
    // PhoneUI / None 用顶部「△ 时间 △」这一行回文件列表 (单击空白处也行);
    // WearUI 的弧形时间塞不进三角, 保留原来的悬浮 × 按钮.
    val timeToggle = LocalReaderPreferences.current.timeDisplay != TimeDisplay.Wear

    WearListScreen(
        listState = listState,
        timeText = if (timeToggle) {
            { ReaderTimeToggle(expanded = true, onClick = onClose) }
        } else {
            { ReaderTimeText() }
        },
        // 单击列表空白处也算「回去」: 这一页只是个附页, 到处都能退出去.
        onTap = onClose,
    ) {
        if (canNavigateUp) {
            item(key = "buttons.up") { ActionButton("上一级", onNavigateUp) }
        }
        item(key = "buttons.locate") { ActionButton("快速定位", onLocate) }

        item(key = "buttons.mode.header") {
            ListSubHeader { Text(text = "模式", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
        }
        // 2026-11-29 起这一页不再原地展开模式列表, 点它弹单独的询问框 (choosemodel.kt),
        // 外观跟删除确认框同一套; 选完模式框自己关, 这一页还停着, 下面换成的操作按钮马上能看到.
        item(key = "buttons.mode.toggle") {
            Button(
                onClick = { modeChoosing = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RectangleShape,
                colors = readerButtonColors(),
                border = readerButtonBorder(),
            ) {
                Text(
                    text = "选择模式(${currentMode.label}) ▶",
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item(key = "buttons.other.header") {
            ListSubHeader { Text(text = "其他", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
        }
        actions()
    }

    // 模式选择框: 画在页面之上, 选完 (或取消) 只关它自己, 按钮页原样留着.
    if (modeChoosing) {
        ChooseModeDialog(
            currentMode = currentMode,
            onSelect = { mode ->
                onSelectMode(mode)
                modeChoosing = false
            },
            onDismiss = { modeChoosing = false },
        )
    }
}

/**
 * 文件列表右下的悬浮按钮 (只在「时间显示 = WearUI」时保留).
 *
 * 2026-11-14 起 PhoneUI / None 的切换改由顶部「▽ 时间 ▽」那一行负责, 这个悬浮按钮
 * 只在 WearUI 下出现 (弧形时间没法在两边加三角): 文件列表上是 ▲ (点开按钮页),
 * 按钮页上是 × (点一下回到文件列表). 离屏幕下沿的距离取设置里的「底部悬浮下边距」.
 *
 * 按钮自己按内容取宽度, 不撑满屏幕: 它就是一个小浮标, 别占掉下面一整条.
 *
 * 2026-11-01 起宽度只留 [FloatingButtonMinWidth] (原来 72dp 太宽, 三角挤在左边);
 * 文字用 fillMaxWidth + 居中: Button 的内容 Row 默认从左边排, 不铺满就贴左.
 */
private val FloatingButtonMinWidth = 48.dp

@Composable
internal fun HomeFloatingButton(expanded: Boolean, onClick: () -> Unit) {
    val bottom = LocalReaderPreferences.current.homeHoverBottom.dp
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Button(
            onClick = onClick,
            modifier = Modifier
                .padding(horizontal = 8.dp)
                .padding(bottom = bottom)
                .widthIn(min = FloatingButtonMinWidth),
            shape = RectangleShape,
            colors = readerButtonColors(),
            border = readerButtonBorder(),
        ) {
            Text(
                text = if (expanded) "▽" else "△", //▽△◁▷
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
