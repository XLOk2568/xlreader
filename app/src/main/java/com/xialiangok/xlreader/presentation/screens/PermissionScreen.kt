package com.xialiangok.xlreader.presentation.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.xialiangok.xlreader.presentation.theme.readerButtonBorder
import com.xialiangok.xlreader.presentation.theme.readerButtonColors

/**
 * 权限引导页。
 *
 * Android 11 起，读取 `.epub` 这类非媒体文件无法通过 READ_EXTERNAL_STORAGE 完成，
 * 而 Wear OS 又没有系统文件选择器（SAF），所以只能申请「所有文件访问」，
 * 由用户到系统设置里手动打开。
 */
@Composable
fun PermissionScreen(
    onOpenSettings: () -> Unit,
    onRecheck: () -> Unit,
) {
    WearListScreen {
        item {
            ListHeader { Text("需要文件访问权限", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
        }
        item {
            Text(
                text = "读电子书需要「所有文件访问」权限",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item { ControlSpacer() }
        item {
            Button(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth(), shape = RectangleShape, colors = readerButtonColors(), border = readerButtonBorder()) {
                Text("去系统设置授权", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
        item {
            Button(onClick = onRecheck, modifier = Modifier.fillMaxWidth(), shape = RectangleShape, colors = readerButtonColors(), border = readerButtonBorder()) {
                Text("重新检查", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
