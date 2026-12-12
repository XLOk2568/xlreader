package com.xialiangok.xlreader.presentation.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.xialiangok.xlreader.presentation.theme.LocalReaderPreferences
import com.xialiangok.xlreader.presentation.theme.readerButtonBorder
import com.xialiangok.xlreader.presentation.theme.readerButtonColors

/**
 * 模式选择框.
 *
 * 2026-11-29 起模式列表不再在按钮页里展开 (原来点「选择模式(...) ▶」变 ▼ 列出来),
 * 改成单独的询问框: 四种模式平铺成一列按钮, 当前那个带勾并换成强调色,
 * 点一下直接切过去并关框, 想反悔就按取消.
 *
 * 外观与删除确认框同一套 (手表屏高只有两百来 dp, 平铺出来会顶出屏幕):
 * 底色取主题背景色, 跟页面同一块底, 不再用固定的 surfaceContainer;
 * 上下留白取设置里的上边距 / 下边距, 用首尾 Spacer 实现;
 * 内容高了靠列表自己滚, 不许被裁掉; 按钮撑满宽度, 与询问框里的按钮对齐.
 *
 * @param currentMode 正在使用的模式, 只有它带勾.
 * @param onSelect 选了某个模式 (切过去并关框).
 * @param onDismiss 关掉框 (取消 / 返回 / 点空白处), 模式不变.
 */
@Composable
internal fun ChooseModeDialog(
    currentMode: FileMode,
    onSelect: (FileMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val prefs = LocalReaderPreferences.current
    Dialog(onDismissRequest = onDismiss) {
        LazyColumn(
            state = rememberLazyListState(),
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item { Spacer(Modifier.height(prefs.marginTop.dp)) }
            item {
                Text(
                    text = "选择模式",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            items(FileMode.entries) { mode ->
                val selected = mode == currentMode
                Button(
                    onClick = { onSelect(mode) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RectangleShape,
                    colors = readerButtonColors(),
                    border = readerButtonBorder(),
                ) {
                    // 当前模式带勾并换成强调色 (同原来页面里展开的列表).
                    Text(
                        text = if (selected) "✓ ${mode.label}" else mode.label,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RectangleShape,
                    colors = readerButtonColors(),
                    border = readerButtonBorder(),
                ) {
                    Text("取消", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
            item { Spacer(Modifier.height(prefs.marginBottom.dp)) }
        }
    }
}
