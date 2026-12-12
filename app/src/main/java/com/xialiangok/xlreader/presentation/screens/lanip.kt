package com.xialiangok.xlreader.presentation.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.xialiangok.xlreader.data.appendAppLog
import com.xialiangok.xlreader.data.lan.LANIP_KEY_LIKE
import com.xialiangok.xlreader.data.lan.LanIpConfig
import com.xialiangok.xlreader.data.lan.ensureLanIpFile
import com.xialiangok.xlreader.data.lan.lanIpFile
import com.xialiangok.xlreader.data.lan.readLanIpConfig
import com.xialiangok.xlreader.data.lan.writeLanIpConfig
import com.xialiangok.xlreader.presentation.BindGestureActions
import com.xialiangok.xlreader.presentation.scrollByDp
import com.xialiangok.xlreader.presentation.theme.ReaderSurface
import com.xialiangok.xlreader.presentation.theme.readerButtonBorder
import com.xialiangok.xlreader.presentation.theme.readerButtonColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 无线局域网设置页: 只改局域网文件管理的登录密码.
 *
 * 数据存在应用私有目录 `shared_prefs` 里的 `lanip.txt.xlr` (第一次进来时按默认内容创建).
 * 用户口径是「只留密码框、保存、返回」: 页面上不再放任何说明 / 状态文字,
 * 地址自动用本机局域网地址、端口固定 8888, 这些都不在这里展示.
 */
@Composable
fun LanIpScreen(dataDirPath: String, debug: Boolean, onBack: () -> Unit) {
  BackHandler(onBack = onBack)

  val listState = rememberLazyListState()
  val scope = rememberCoroutineScope()
  val density = LocalDensity.current

  BindGestureActions(
    onBack = onBack,
    onScrollBy = { delta -> scope.launch { scrollByDp(listState, delta, density) } },
  )

  val context = LocalContext.current
  // 密码输入框的初值取文件里读出来的值.
  var keyText by remember { mutableStateOf("") }
  // 保存失败的原因; 正常时是 null. 校验不通过也走这里, 否则点保存会毫无反应.
  var saveError by remember { mutableStateOf<String?>(null) }
  var saving by remember { mutableStateOf(false) }

  LaunchedEffect(dataDirPath) {
    val dir = File(dataDirPath)
    // 手表上连不了 adb, 打开调试日志时这一页的关键步骤都记进 data 目录的 log.txt.
    if (debug) appendAppLog(context, "打开无线局域网设置页: ${dir.absolutePath}")
    try {
      // 先确保配置文件存在: 不存在就按默认内容建一份.
      // 文件读写放 IO 线程; 结果回到主线程再写进 state.
      val raw = withContext(Dispatchers.IO) {
        ensureLanIpFile(dir)
        // 任何异常都退回默认配置, 这一页不能因为读配置闪退.
        runCatching { readLanIpConfig(dir) }.getOrElse { LanIpConfig() }
      }
      keyText = raw.key
      if (debug) {
        appendAppLog(context, "配置读取完成: 文件存在=${lanIpFile(dir).isFile}")
      }
    } catch (t: Throwable) {
      // 兜底: 读配置出了什么都写进 log.txt, 页面照常显示默认密码.
      if (debug) appendAppLog(context, "无线局域网设置页读配置异常", t)
    }
  }

  // 校验并保存: 密码只收 4~8 位数字, 通过就整份写回文件.
  val save: () -> Unit = {
    val dir = File(dataDirPath)
    val key = keyText.trim()
    if (!LANIP_KEY_LIKE.matches(key)) {
      saveError = "密码要 4 到 8 位数字"
    } else {
      saving = true
      saveError = null
      scope.launch {
        val config = LanIpConfig(key = key)
        val failure = withContext(Dispatchers.IO) { writeLanIpConfig(dir, config) }
        saving = false
        if (failure == null) {
          if (debug) appendAppLog(context, "保存无线局域网密码成功: ${config.key.length} 位")
          keyText = config.key
        } else {
          if (debug) appendAppLog(context, "保存无线局域网密码失败: $failure")
          saveError = "保存失败: $failure"
        }
      }
    }
  }

  WearListScreen(listState = listState) {
    item {
      ListHeader {
        Text(
          text = "无线局域网设置",
          modifier = Modifier.fillMaxWidth(),
          textAlign = TextAlign.Center,
        )
      }
    }

    // 手表上打字不方便, 但改密码本来就没法靠加减按钮.
    item {
      EditField(
        label = "密码",
        value = keyText,
        keyboardType = KeyboardType.NumberPassword,
        // 只留数字: 免得手滑敲进字母后保存被校验拦下.
        onValueChange = { raw -> keyText = raw.filter { it.isDigit() }.take(8) },
      )
    }

    val failure = saveError
    if (failure != null) {
      item {
        Text(
          text = failure,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
          textAlign = TextAlign.Center,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }

    item {
      Button(
        onClick = save,
        enabled = !saving,
        modifier = Modifier.fillMaxWidth(),
        shape = RectangleShape,
        colors = readerButtonColors(),
        border = readerButtonBorder(),
      ) {
        Text("保存", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
      }
    }

    item { ControlSpacer() }
    item {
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
}

/**
 * 一个「标签 + 输入框」的编辑项.
 *
 * 用 BasicTextField 套一层同色圆角底, 跟手势详情页的改名框保持一致:
 * Wear M3 的可点击 Card 会跟输入框抢点击, 所以不用 Card.
 */
@Composable
private fun EditField(
  label: String,
  value: String,
  keyboardType: KeyboardType,
  onValueChange: (String) -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
      modifier = Modifier.fillMaxWidth(),
    )
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .background(ReaderSurface)
        .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
      BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        textStyle = MaterialTheme.typography.titleSmall.copy(
          color = MaterialTheme.colorScheme.onSurface,
          textAlign = TextAlign.Center,
        ),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth(),
      )
    }
  }
}
