package com.xialiangok.xlreader.presentation.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.xialiangok.xlreader.data.file.FileEntry
import com.xialiangok.xlreader.data.file.defaultRootPath
import com.xialiangok.xlreader.data.file.exportSettings
import com.xialiangok.xlreader.data.file.formatSize
import com.xialiangok.xlreader.data.file.importSettings
import com.xialiangok.xlreader.data.file.listDataDirectory
import com.xialiangok.xlreader.presentation.theme.LocalReaderPreferences
import com.xialiangok.xlreader.presentation.theme.readerButtonBorder
import com.xialiangok.xlreader.presentation.theme.readerButtonColors
import com.xialiangok.xlreader.presentation.theme.readerCardBorder
import com.xialiangok.xlreader.presentation.theme.readerCardColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * data 目录管理页。
 *
 * 展示的是本应用自己的私有数据目录（`/data/user/0/<包名>`）——设置就存在它的
 * `shared_prefs` 下。列表里单击：文件夹进去、文件选中；下面对选中的那项做删除 / 复制，
 * 「粘贴」把复制过的那份放回当前目录（同名覆盖）。
 *
 * 底部是导入 / 导出：导出把整个数据目录打包进用户主文件目录，导入从那里挑一个 zip 还原回来。
 */
@Composable
fun SettingsDataAdminScreen(
    dataDirPath: String,
    onOpenImport: () -> Unit,
    onOpenTextFile: (String) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var dirPath by remember { mutableStateOf(dataDirPath) }
    var entries by remember { mutableStateOf<List<FileEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var selected by remember { mutableStateOf<String?>(null) }
    // 复制过的那一项（绝对路径）；粘贴就是把它拷进当前目录。
    var clipboard by remember { mutableStateOf<String?>(null) }
    // 正在问「复制到哪儿」的那一项（绝对路径）；非 null 就弹询问框。
    var choosingDestination by remember { mutableStateOf<String?>(null) }
    // 删除 / 粘贴之后 +1，让列表重新读一遍磁盘。
    var revision by remember { mutableIntStateOf(0) }
    var exporting by remember { mutableStateOf(false) }
    /** 点了 .txt / .xlr 之后弹出「直接阅读 / 使用插件」选择框的那个文件. */
    var choosingTextFile by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(dirPath, revision) {
        loading = true
        entries = withContext(Dispatchers.IO) { listDataDirectory(File(dirPath)) }
        loading = false
    }

    val currentDir = remember(dirPath) { File(dirPath) }
    val rootDir = remember(dataDirPath) { File(dataDirPath) }
    // 内部存储根目录。它会成为第二个可浏览的根：「复制到 internal storage」就是跳到这儿。
    val storageRoot = remember { File(defaultRootPath()) }
    // 两个根互相连通：数据目录根部没有上一级，内部存储根部再往上就回到数据目录 ——
    // 否则跳进内部存储之后就没有回数据目录的入口了。
    val parent = remember(dirPath, rootDir, storageRoot) {
        when (currentDir.absolutePath) {
            rootDir.absolutePath -> null
            storageRoot.absolutePath -> rootDir
            else -> currentDir.parentFile
        }
    }
    val selectedFile = selected?.let(::File)

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    WearListScreen(resetKey = dirPath) {
        item { ListHeader { Text("数据目录", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) } }
        item {
            ListSubHeader {
                Text(
                    text = dirPath,
                    style = MaterialTheme.typography.bodyExtraSmall,
                )
            }
        }
        item {
            ListSubHeader {
                Text(
                    text = if (loading) {
                        "正在读取…"
                    } else {
                        "${entries.count { it.isDirectory }} 个文件夹 · " +
                            "${entries.count { !it.isDirectory }} 个文件"
                    },
                    style = MaterialTheme.typography.bodyExtraSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (parent != null) {
            item {
                Button(
                    onClick = {
                        selected = null
                        dirPath = parent.absolutePath
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RectangleShape,
                    colors = readerButtonColors(),
                    border = readerButtonBorder(),
                ) {
                    Text("上一级", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }

        if (!loading && entries.isEmpty()) {
            item {
                Text(
                    text = "空目录",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        items(entries, key = { it.path }) { entry ->
            val isSelected = entry.path == selected
            Card(
                onClick = {
                    if (entry.isDirectory) {
                        selected = null
                        dirPath = entry.path
                    } else {
                        // 再点一下取消选中，免得误删。
                        selected = if (isSelected) null else entry.path
                        // 文本文件顺带问一句要不要直接看: 选中状态保留, 关掉选择框照样能删 / 复制.
                        if (!isSelected && isPlainTextFile(entry.name)) choosingTextFile = entry.path
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RectangleShape,
                colors = readerCardColors(),
                border = readerCardBorder(),
            ) {
                Text(
                    text = if (isSelected) "✓ ${entry.name}" else entry.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = if (entry.isDirectory) "文件夹" else formatSize(entry.sizeBytes),
                    style = MaterialTheme.typography.bodyExtraSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item { ListSubHeader { Text("文件操作", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) } }
        item {
            Text(
                text = if (selectedFile != null) {
                    "已选中：${selectedFile.name}"
                } else {
                    "单击文件选中"
                },
                style = MaterialTheme.typography.bodyExtraSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Button(
                onClick = {
                    val file = selectedFile ?: return@Button toast("先选中一个文件")
                    if (file.isDirectory) return@Button toast("文件夹不能复制")
                    // 先问放哪儿，选完目的地才真的记进剪贴板。
                    choosingDestination = file.absolutePath
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RectangleShape,
                colors = readerButtonColors(),
                border = readerButtonBorder(),
            ) {
                Text("复制", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
        item {
            Button(
                onClick = {
                    val source = clipboard?.let(::File) ?: return@Button toast("还没有复制任何文件")
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching {
                                source.copyTo(File(dirPath, source.name), overwrite = true)
                            }.isSuccess
                        }
                        toast(if (ok) "已粘贴 ${source.name}" else "粘贴失败")
                        if (ok) revision += 1
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RectangleShape,
                colors = readerButtonColors(),
                border = readerButtonBorder(),
            ) {
                Text(if (clipboard == null) "粘贴" else "粘贴 ${File(clipboard!!).name}", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
        item {
            Button(
                onClick = {
                    val file = selectedFile ?: return@Button toast("先选中一个文件")
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { file.deleteRecursively() }
                        toast(if (ok) "已删除 ${file.name}" else "删除失败")
                        selected = null
                        revision += 1
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RectangleShape,
                colors = readerButtonColors(),
                border = readerButtonBorder(),
            ) {
                Text("删除", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }

        item { ListSubHeader { Text("设置备份", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) } }
        item {
            // 导出整个数据目录到用户主文件目录（内部存储根），导入页在同一层就能看到这个 zip。
            Button(
                onClick = {
                    if (exporting) return@Button
                    exporting = true
                    scope.launch {
                        val file = withContext(Dispatchers.IO) {
                            runCatching { exportSettings(context, File(defaultRootPath())) }.getOrNull()
                        }
                        exporting = false
                        toast(if (file != null) "已导出 ${file.name}至内部存储目录" else "导出失败")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RectangleShape,
                colors = readerButtonColors(),
                border = readerButtonBorder(),
            ) {
                Text("导出设置", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
        item {
            Button(
                onClick = onOpenImport,
                modifier = Modifier.fillMaxWidth(),
                shape = RectangleShape,
                colors = readerButtonColors(),
                border = readerButtonBorder(),
            ) {
                Text("导入设置", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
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

    // 「复制到哪儿」的询问框：点「复制」后弹出来，几行从上到下铺开
    // （问题文字 + 两个目的地），按钮撑满宽度、文字居中。
    // 底色取主题的背景色, 上下留白取设置里的上下边距 (原来是写死的 surfaceContainer + 32dp),
    // 内容比屏幕高时靠 verticalScroll 自己滚, 不许被裁掉.
    val copySource = choosingDestination
    if (copySource != null) {
        Dialog(onDismissRequest = { choosingDestination = null }) {
            val prefs = LocalReaderPreferences.current
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(top = prefs.marginTop.dp, bottom = prefs.marginBottom.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Where do you want to copy it ",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        // app storage：目录保持当前、不做别的处理，粘贴时落在当前目录。
                        clipboard = copySource
                        choosingDestination = null
                        toast("已复制 ${File(copySource).name}")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RectangleShape,
                    colors = readerButtonColors(),
                    border = readerButtonBorder(),
                ) {
                    Text("app storage", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
                Button(
                    onClick = {
                        // internal storage：跳到内部存储目录，接着就在那儿粘贴。
                        clipboard = copySource
                        choosingDestination = null
                        selected = null
                        dirPath = storageRoot.absolutePath
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RectangleShape,
                    colors = readerButtonColors(),
                    border = readerButtonBorder(),
                ) {
                    Text("internal storage", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }

    // .txt / .xlr: 选中之后顺带问一句「直接阅读 / 使用插件」; 数据目录页没有插件入口,
    // 不传 onUsePlugin, 那一项保持置灰.
    val textFile = choosingTextFile
    if (textFile != null) {
        TextFileOpenDialog(
            fileName = File(textFile).name,
            onRead = {
                choosingTextFile = null
                onOpenTextFile(textFile)
            },
            onDismiss = { choosingTextFile = null },
        )
    }
}

/**
 * 导入设置：在用户主文件目录里列出 .zip，单击一个就解压并覆盖当前 data。
 *
 * @param sourceDirPath 用户主文件目录（内部存储根）。
 * @param onImported    导入完成后回调：根组件要重新读一遍设置，界面才会立刻用上新值。
 */
@Composable
fun SettingsImportScreen(
    sourceDirPath: String,
    onImported: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var entries by remember(sourceDirPath) { mutableStateOf<List<FileEntry>>(emptyList()) }
    var loading by remember(sourceDirPath) { mutableStateOf(true) }
    var importing by remember { mutableStateOf(false) }

    LaunchedEffect(sourceDirPath) {
        loading = true
        entries = withContext(Dispatchers.IO) {
            listDataDirectory(File(sourceDirPath))
                .filter { !it.isDirectory && it.name.endsWith(".zip", ignoreCase = true) }
        }
        loading = false
    }

    WearListScreen(resetKey = sourceDirPath) {
        item { ListHeader { Text("导入设置", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) } }
        item {
            ListSubHeader {
                Text(
                    text = sourceDirPath,
                    style = MaterialTheme.typography.bodyExtraSmall,
                )
            }
        }
        item {
            Text(
                // 说清楚后果：导入是覆盖，不合并。
                text = "单击 zip 还原, 同名文件直接覆盖",
                style = MaterialTheme.typography.bodyExtraSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (!loading && entries.isEmpty()) {
            item {
                Text(
                    text = "这里没有 .zip, 先用「导出设置」",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        items(entries, key = { it.path }) { entry ->
            Card(
                onClick = {
                    if (importing) return@Card
                    importing = true
                    scope.launch {
                        val count = withContext(Dispatchers.IO) {
                            runCatching { importSettings(context, File(entry.path)) }.getOrNull()
                        }
                        importing = false
                        Toast.makeText(
                            context,
                            if (count == null) "导入失败：文件读不出来" else "已导入 $count 个文件",
                            Toast.LENGTH_SHORT,
                        ).show()
                        if (count != null) onImported()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RectangleShape,
                colors = readerCardColors(),
                border = readerCardBorder(),
            ) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = formatSize(entry.sizeBytes),
                    style = MaterialTheme.typography.bodyExtraSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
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
