package com.xialiangok.xlreader.presentation.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.xialiangok.xlreader.data.ReaderPreferences
import com.xialiangok.xlreader.data.file.readTextLeniently
import com.xialiangok.xlreader.presentation.BindGestureActions
import com.xialiangok.xlreader.presentation.scrollByDp
import com.xialiangok.xlreader.presentation.theme.LocalReaderPreferences
import com.xialiangok.xlreader.presentation.theme.ReadingMetrics
import com.xialiangok.xlreader.presentation.theme.readerButtonBorder
import com.xialiangok.xlreader.presentation.theme.readerButtonColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 普通文本文件 (.txt / .xlr) 的只读阅读页.
 *
 * 用户口径: 只有「直接阅读」这一个功能 - 用正文的字号和颜色显示纯文本, 单击打开阅读菜单
 * (和 epub 正文同一套菜单, 只是没有「打开目录」), 退出不记任何进度. **不提供编辑**, 以后再说.
 *
 * 文件列表 (内部存储) 和 data 目录列表都从这里进来.
 *
 * @param filePath 要读的文件 (绝对路径).
 * @param onBack   退出阅读, 回到进来时的那个文件列表.
 * @param onOpenSettings 菜单里的「设置」; 返回时按设置页自己的来路处理.
 * @param menuVisible 阅读菜单是否开着, 状态记在根组件上, 和 epub 正文共用一份.
 */
@Composable
fun TextReaderScreen(
  filePath: String,
  preferences: ReaderPreferences,
  onPreferencesChange: (ReaderPreferences) -> Unit,
  onBack: () -> Unit,
  onOpenSettings: () -> Unit,
  menuVisible: Boolean,
  onMenuVisibleChange: (Boolean) -> Unit,
  menuGestureEnabled: Boolean,
  sensorEnabled: Boolean,
  onSensorEnabledChange: (Boolean) -> Unit,
  autoClick: Boolean,
  autoClickDelaySeconds: Int,
) {
  val file = remember(filePath) { File(filePath) }
  val listState = rememberLazyListState()
  val scope = rememberCoroutineScope()
  val density = LocalDensity.current

  // 菜单开着时系统返回先关菜单, 和 epub 正文页一致.
  BackHandler(onBack = if (menuVisible) {
    { onMenuVisibleChange(false) }
  } else {
    onBack
  })

  var state by remember(filePath) { mutableStateOf<TextFileState>(TextFileState.Loading) }
  LaunchedEffect(filePath) {
    state = TextFileState.Loading
    state = withContext(Dispatchers.IO) {
      runCatching { TextFileState.Ready(splitTextLines(readTextLeniently(file))) }
        .getOrElse { TextFileState.Failed(it.message ?: "这个文件读不出来") }
    }
  }

  val bodyFontSize = ReadingMetrics.bodyFontSize(preferences.fontSize)
  val lineHeight = ReadingMetrics.lineHeight(preferences.fontSize)
  // 和正文页一样: 低 24 位是用户选的 RGB, 最高位补成不透明.
  val bodyColor = remember(preferences.effectiveTextColor) {
    Color(0xFF000000.toInt() or preferences.effectiveTextColor)
  }

  // 菜单开着时不登记手势, 由菜单自己接管 (同一时刻只有一个页面能响应手势).
  if (!menuVisible) {
    BindGestureActions(
      onTap = { onMenuVisibleChange(!menuVisible) },
      onBack = onBack,
      onScrollBy = { delta -> scope.launch { scrollByDp(listState, delta, density) } },
    )
  }

  Box(modifier = Modifier.fillMaxSize()) {
    when (val current = state) {
      TextFileState.Loading -> NoticeScreen(title = "正在打开", message = file.name)

      is TextFileState.Failed -> NoticeScreen(
        title = "这个文件打不开",
        message = current.message,
        onAction = onBack,
      )

      is TextFileState.Ready -> WearListScreen(
        // 阅读界面不要时间, 顶部空间留给正文.
        timeText = {},
        listState = listState,
        onTap = { onMenuVisibleChange(!menuVisible) },
      ) {
        if (current.lines.isEmpty()) {
          item {
            Text(
              text = "（空文件）",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
        itemsIndexed(current.lines) { _, line ->
          Text(
            // 空行给一个不换行空格, 否则空 Text 高度为 0, 看起来就像被吃掉了.
            text = line.ifEmpty { "\u00A0" },
            fontSize = bodyFontSize,
            lineHeight = lineHeight,
            color = bodyColor,
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 2.dp),
          )
        }
        item { ControlSpacer() }
      }
    }

    if (menuVisible) {
      ReaderMenuOverlay(
        preferences = preferences,
        onPreferencesChange = onPreferencesChange,
        // 纯文本没有目录, 这一项在菜单里整个不出现.
        onOpenCatalog = {},
        showCatalog = false,
        onBackToFileList = {
          onMenuVisibleChange(false)
          onBack()
        },
        onOpenSettings = onOpenSettings,
        onDismiss = { onMenuVisibleChange(false) },
        gestureEnabled = menuGestureEnabled,
        sensorEnabled = sensorEnabled,
        onSensorEnabledChange = onSensorEnabledChange,
        autoClick = autoClick,
        autoClickDelaySeconds = autoClickDelaySeconds,
      )
    }
  }
}

/** 文本文件的三种状态. */
private sealed interface TextFileState {
  data object Loading : TextFileState
  data class Ready(val lines: List<String>) : TextFileState
  data class Failed(val message: String) : TextFileState
}

/** 一行超过这么多字符就切开, 免得一个超大单行 (压缩过的配置) 撑爆一次布局. */
private const val MAX_LINE_CHARS = 800

/** 把整份文本切成一行一条, 顺便把 Windows 的 \r 去掉. */
private fun splitTextLines(text: String): List<String> {
  if (text.isBlank()) return emptyList()
  return text.split('\n').flatMap { raw ->
    val line = raw.trimEnd('\r')
    if (line.length <= MAX_LINE_CHARS) listOf(line) else line.chunked(MAX_LINE_CHARS)
  }
}

/**
 * 打开 .txt / .xlr 时先问一句: 直接阅读, 还是交给插件.
 *
 * 「使用插件」只在调用方传了 [onUsePlugin] 时才能点 (文件列表传; 数据目录页没有插件入口,
 * 那一项保持置灰).
 */
@Composable
fun TextFileOpenDialog(
  fileName: String,
  onRead: () -> Unit,
  onDismiss: () -> Unit,
  onUsePlugin: (() -> Unit)? = null,
) {
  Dialog(onDismissRequest = onDismiss) {
    // 大小口径跟删除确认框完全一致: 底色取主题背景色, 上下边距用首尾 Spacer 取设置里的上下边距,
    // 左右不额外内缩; 内容比屏幕高时靠列表自己滚 (原来是 Column + 固定 12dp 左右与 24dp 上下).
    val prefs = LocalReaderPreferences.current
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
          text = fileName,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
          textAlign = TextAlign.Center,
          modifier = Modifier.fillMaxWidth(),
        )
      }
      item {
        Text(
          text = "选择打开方式",
          style = MaterialTheme.typography.bodyExtraSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier = Modifier.fillMaxWidth(),
        )
      }
      item {
        Button(
          onClick = onRead,
          modifier = Modifier.fillMaxWidth(),
          shape = RectangleShape,
          colors = readerButtonColors(),
          border = readerButtonBorder(),
        ) {
          Text("直接阅读", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
      }
      item {
        Button(
          onClick = { onUsePlugin?.invoke() },
          enabled = onUsePlugin != null,
          modifier = Modifier.fillMaxWidth(),
          shape = RectangleShape,
          colors = readerButtonColors(),
          border = readerButtonBorder(),
        ) {
          Text(
            text = "使用插件",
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

/** 能不能用这个只读阅读页打开: 只看扩展名 (.txt / .xlr). */
fun isPlainTextFile(name: String): Boolean =
  name.endsWith(".txt", ignoreCase = true) || name.endsWith(".xlr", ignoreCase = true)
