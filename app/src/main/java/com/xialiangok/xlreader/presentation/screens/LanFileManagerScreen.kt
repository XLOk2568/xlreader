package com.xialiangok.xlreader.presentation.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.xialiangok.xlreader.data.ReaderPreferences
import com.xialiangok.xlreader.data.appendAppLog
import com.xialiangok.xlreader.data.applyBrightness
import com.xialiangok.xlreader.data.file.appDataDir
import com.xialiangok.xlreader.data.file.defaultRootPath
import com.xialiangok.xlreader.data.lan.LanFileManagerServer
import com.xialiangok.xlreader.data.lan.LanIpConfig
import com.xialiangok.xlreader.data.lan.checkLanFileManagerWifi
import com.xialiangok.xlreader.data.lan.readLanIpConfig
import com.xialiangok.xlreader.presentation.BindGestureActions
import com.xialiangok.xlreader.presentation.scrollByDp
import com.xialiangok.xlreader.presentation.theme.LocalReaderPreferences
import com.xialiangok.xlreader.presentation.theme.readerButtonBorder
import com.xialiangok.xlreader.presentation.theme.readerButtonColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 网页字色的固定亮度: 只让 RGB 跟着设置走, 亮度与透明度不跟. */
private const val WEB_TEXT_BRIGHTNESS = 0.86f

/**
 * 局域网文件管理页: 显示访问地址和登录密码, 服务在这一页活着的期间一直开着.
 *
 * 密码来自 `shared_prefs/lanip.txt.xlr` (设置页的「无线局域网设置」里能改).
 * 一进这一页就起服务, 离开 (点关闭 / 系统返回) 立刻停掉 ——
 * 不会出现「界面关了服务还在后台跑」的情况.
 *
 * 地址自动用本机局域网地址, 端口固定 [LanFileManagerServer.DEFAULT_PORT];
 * 端口被占用才退到系统分配的端口, 并在界面红字说明.
 *
 * @param dirPath 登录后默认停在的目录: 就是进这一页时手表文件列表所在的目录.
 * @param debug 是否写排查日志: 只有设置里打开调试开关时才往 data 目录的 log.txt 记.
 * @param onClose 关闭服务并返回文件列表.
 */
@Composable
fun LanFileManagerScreen(dirPath: String, debug: Boolean, onClose: () -> Unit) {
    // 系统返回等于关掉这一页: 服务要跟着停, 不能留在后台继续跑.
    BackHandler(onBack = onClose)

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    // 体感手势: 「返回」等于关闭这一页(服务同时停掉), 上下翻页滚动这一页.
    BindGestureActions(
        onBack = onClose,
        onScrollBy = { delta -> scope.launch { scrollByDp(listState, delta, density) } },
    )

    val context = LocalContext.current
    // 网页的字色只跟设置里的正文 RGB 走: 亮度固定 86%, 一律不透明,
    // 在手表上把文字调暗 / 调透明都不会影响手机浏览器里的可读性.
    val prefs = LocalReaderPreferences.current
    val webTextColor = applyBrightness(prefs.textColor, WEB_TEXT_BRIGHTNESS)
    val webMutedTextColor = applyBrightness(
        prefs.textColor,
        WEB_TEXT_BRIGHTNESS * ReaderPreferences.SECONDARY_TEXT_FACTOR,
    )
    // 这一页要让用户边看密码边在手机上输, 手表熄屏太快, 所以强制常亮, 不跟阅读设置.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    var ipAddress by remember { mutableStateOf<String?>(null) }
    var port by remember { mutableIntStateOf(0) }
    var password by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    // 固定端口 8888 被占用、退到系统分配端口时的红字.
    var portHint by remember { mutableStateOf<String?>(null) }
    // 密码来自 lanip.txt.xlr, 要先读出来才能起服务.
    var lanIp by remember { mutableStateOf<LanIpConfig?>(null) }

    LaunchedEffect(dirPath) {
        if (debug) appendAppLog(context, "打开局域网文件管理页: 默认目录=$dirPath")
        val config = withContext(Dispatchers.IO) {
            runCatching { readLanIpConfig(appDataDir(context)) }.getOrElse { LanIpConfig() }
        }
        lanIp = config
        if (debug) {
            appendAppLog(context, "局域网配置读取完成: 密码 ${config.key.length} 位")
        }
    }

    DisposableEffect(lanIp, dirPath) {
        val config = lanIp ?: return@DisposableEffect onDispose { }
        val wifi = checkLanFileManagerWifi(context)
        var server: LanFileManagerServer? = null
        if (wifi.problem != null || wifi.ip == null) {
            error = wifi.problem ?: "拿不到局域网地址"
            if (debug) appendAppLog(context, "局域网文件管理服务未启动: $error")
        } else {
            val deviceIp = wifi.ip
            val started = runCatching {
                LanFileManagerServer.launch(
                    cacheDir = context.cacheDir,
                    rootPath = defaultRootPath(),
                    // 网页右上角能切到本应用的私有 data 目录, 在手机上也能看到设置 / 历史 / 缓存.
                    appDataPath = appDataDir(context).absolutePath,
                    defaultPath = dirPath,
                    textColor = webTextColor,
                    textColorAlpha = ReaderPreferences.MAX_COLOR_ALPHA,
                    mutedTextColor = webMutedTextColor,
                    // 地址不再可配: 绑所有网卡, 访问地址显示本机当前地址.
                    hostname = null,
                    port = LanFileManagerServer.DEFAULT_PORT,
                    password = config.key,
                )
            }
            started.onSuccess {
                server = it
                ipAddress = deviceIp
                port = it.listeningPort
                portHint = if (it.listeningPort != LanFileManagerServer.DEFAULT_PORT) {
                    "端口 ${LanFileManagerServer.DEFAULT_PORT} 被占用, 本次改用 ${it.listeningPort}"
                } else {
                    null
                }
                password = it.password
                if (debug) {
                    appendAppLog(
                        context,
                        "局域网文件管理服务已启动: http://$deviceIp:${it.listeningPort}, " +
                            "默认目录=$dirPath",
                    )
                    portHint?.let { hint -> appendAppLog(context, hint) }
                }
            }
            started.onFailure {
                error = it.message ?: "服务启动失败"
                if (debug) {
                    appendAppLog(context, "局域网文件管理服务启动失败: 本机=$deviceIp", it)
                }
            }
        }
        onDispose {
            if (debug) appendAppLog(context, "关闭局域网文件管理页, 停止服务")
            server?.stop()
            server = null
        }
    }

    WearListScreen(listState = listState) {
        item {
            ListHeader {
                Text("局域网管理文件", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }

        val currentError = error
        if (currentError != null) {
            item {
                Text(
                    text = currentError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else if (password == null) {
            item {
                Text(
                    text = "正在启动服务…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            item {
                Text(
                    text = "操控设备需在同一局域网",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Text(
                    text = "http://${ipAddress ?: ""}:$port",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (portHint != null) {
                item {
                    Text(
                        text = portHint ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item { ListSubHeader { Text("密码", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) } }
            item {
                Text(
                    text = password ?: "",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Text(
                    text = "网页可上传 / 下载 / 移动 / 复制 / 删除\n" +
                        "右上角切 data 目录 · 支持断点续传\n" +
                        "关闭即停服务",
                    style = MaterialTheme.typography.bodyExtraSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item {
            Button(
                onClick = onClose,
                modifier = Modifier.fillMaxWidth(),
                shape = RectangleShape,
                colors = readerButtonColors(),
                border = readerButtonBorder(),
            ) {
                Text("关闭", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
