package com.xialiangok.xlreader.presentation.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.xialiangok.xlreader.data.TimeDisplay
import com.xialiangok.xlreader.data.epub.EpubBook
import com.xialiangok.xlreader.data.epub.ReadHistory
import com.xialiangok.xlreader.data.epub.ReadingPosition
import com.xialiangok.xlreader.presentation.BindGestureActions
import com.xialiangok.xlreader.presentation.centeredItemKey
import com.xialiangok.xlreader.presentation.scrollByDp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.xialiangok.xlreader.presentation.theme.LocalReaderPreferences
import com.xialiangok.xlreader.presentation.theme.readerButtonBorder
import com.xialiangok.xlreader.presentation.theme.readerButtonColors
import com.xialiangok.xlreader.presentation.theme.readerCardBorder
import com.xialiangok.xlreader.presentation.theme.readerCardColors
import com.xialiangok.xlreader.presentation.theme.rgbColor
import java.io.File

/** 列表项的 key：靠它把「屏幕上正中央的那一项」反查回具体章节。 */
private const val CHAPTER_KEY_PREFIX = "chapter:"
private const val RESUME_KEY = "resume"

/** 紫条的高度：一条窄带子，钉在顶上也不太占地方。 */
private val MenuBarHeight = 28.dp

/** 紫条文字与边框之间的横向留白：0 的话「菜单 ▾」的箭头会压到边框上。 */
private val MenuBarHorizontalPadding = 10.dp

/**
 * 章节目录页。
 *
 * 打开一本书时只解析到这一层：书名、作者、章节名。正文一个字都还没读，
 * 点进某一章才会去读那一章。
 *
 * 如果 `bookinfo.xlr` 里有上次读到的位置，列表顶部会出现「继续阅读」。
 *
 * 顶上是这一页的开关 (不跟内容一起滚)。2026-11-14 起手机样式的时间行「▽ 时间 ▽」直接
 * 兼任开关: 单击在「目录」和「三个按钮」之间切换, 切到按钮时两个三角都变成 △; 时间是 none 时
 * 只显示那个三角。WearUI 的弧形时间塞不进三角, 那种模式下仍保留原来那根紫色长条:
 * - 目录模式（默认）：下面就是可滚动的书名与章节列表;
 * - 单击开关：目录整个藏起来，换成按钮——「数字跳转章节」（打开
 *   [ChapterListScreenNumber]，输入第几节就跳到第几节）、「定位当前章节」（滚回正在读的那一章）、
 *   「返回」（关掉目录、回到进来时那一章）、「返回文件目录」（离开这本书、回文件列表）;
 * - 再单击开关：菜单收起，目录回来，并回到开菜单前滑到的位置。
 *
 * 这一页是正文页「打开目录」打开的：所以**返回 = 关掉目录、回到进来时那一章**，
 * 不会一路退出这本书、落到文件列表上；要回文件列表用「返回文件目录」。
 *
 * @param onOpenChapter 打开第 N 章。
 * @param onBack 关掉目录，回到进来时那一章。
 * @param onBackToFileList 返回文件列表（明确要离开这本书时才走这里）。
 * @param onOpenNumber 打开数字跳章页（「数字跳转章节」按钮）。
 * @param cacheDir 解压目录（根组件从 DirInfo.xlr 认出来的），[EpubBook.dir] 为空时用它读进度。
 */
@Composable
fun ChapterListScreen(
    book: EpubBook,
    cacheDir: File?,
    onOpenChapter: (Int) -> Unit,
    onBack: () -> Unit,
    onBackToFileList: () -> Unit,
    onOpenNumber: () -> Unit,
) {
    BackHandler(onBack = onBack)

    // 当前章颜色与顶上紫条颜色都跟着设置走, 页面本身不再写死色值.
    val prefs = LocalReaderPreferences.current
    val currentChapterColor = rgbColor(prefs.effectiveCurrentChapterColor)
    // PhoneUI / None 用顶部「▽ 时间 ▽」这一行切换目录与按钮菜单; WearUI 是库画的弧形时间,
    // 塞不进三角, 保留原来的紫条.
    val timeToggle = prefs.timeDisplay != TimeDisplay.Wear

    var saved by remember(book) { mutableStateOf<ReadingPosition?>(null) }
    LaunchedEffect(book, cacheDir) {
        saved = (book.dir ?: cacheDir)?.let { readDir ->
            withContext(Dispatchers.IO) { ReadHistory.load(readDir) }
        }
    }

    // 章节名列表是稳定的，避免每次重组都重建。
    val titles = remember(book) { book.chapterTitles }
    // 章号可能因为换了版本而对不上，越界就当没有进度。
    val resume = saved?.takeIf { it.chapter in titles.indices }
    val currentChapter = resume?.chapter

    // 列表前两项是书名与副标题；有「继续阅读」卡片时整体再往后挪一位。
    // 有紫条时列表第一项是上边距 Spacer, 再 +1; 用时间行时上下边距由骨架的 contentPadding 处理, 不算这一项。
    // 这样打开目录时会**自动停在正在读的那一章**，不用用户自己翻。
    val headerItems = 2 + (if (resume != null) 1 else 0)
    val topItems = if (timeToggle) 0 else 1
    val chapterTarget = currentChapter?.let { topItems + headerItems + it } ?: 0

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    // 菜单开着没有：默认关着（页面显示目录），点时间行 / 紫条开、再点一次关。
    var menuOpen by remember(book) { mutableStateOf(false) }
    // 开菜单前目录停在哪儿：关菜单时回到这里 (用户口径: 保存刚刚滑动的位置, 不复位到当前章).
    var catalogIndex by remember(book) { mutableIntStateOf(0) }
    // 要滚到哪一项 / 什么时候滚一次: tick 变化就触发一次滚动.
    var targetIndex by remember(book) { mutableIntStateOf(0) }
    var scrollTick by remember(book) { mutableIntStateOf(0) }

    // 刚打开目录 / 进度从文件里读出来后, 自动停在正在读的那一章; 之后用户自己滑到哪儿就是哪儿.
    LaunchedEffect(currentChapter) {
        if (!menuOpen) {
            targetIndex = chapterTarget
            scrollTick += 1
        }
    }

    /** 目录 / 按钮菜单来回切; 关菜单时回到开菜单前滑到的位置. */
    fun toggleMenu() {
        if (menuOpen) {
            targetIndex = catalogIndex
            menuOpen = false
        } else {
            catalogIndex = listState.firstVisibleItemIndex
            targetIndex = 0
            menuOpen = true
        }
        scrollTick += 1
    }

    /** 菜单里的「定位当前章节」: 收起菜单并滚到正在读的那一章. */
    fun locateCurrentChapter() {
        targetIndex = chapterTarget
        menuOpen = false
        scrollTick += 1
    }

    // 体感手势：单击 = 打开屏幕上正中央的那一项（含「继续阅读」卡片），
    // 返回 = 关掉目录、回到进来时那一章（和系统返回手势同一条路），翻页 = 按像素（dp）滚动。
    BindGestureActions(
        onTap = {
            val key = centeredItemKey(listState) as? String ?: return@BindGestureActions
            val index = when {
                key == RESUME_KEY -> resume?.chapter
                key.startsWith(CHAPTER_KEY_PREFIX) ->
                    key.removePrefix(CHAPTER_KEY_PREFIX).toIntOrNull()

                else -> null
            }
            index?.let(onOpenChapter)
        },
        onBack = onBack,
        onScrollBy = { delta -> scope.launch { scrollByDp(listState, delta, density) } },
    )

    WearListScreen(
        // 用时间行时它是这一页的开关; WearUI 下目录页照旧不显示系统时间 (正文页同样是 timeText = {}).
        timeText = if (timeToggle) {
            { ReaderTimeToggle(expanded = menuOpen, onClick = { toggleMenu() }) }
        } else {
            {}
        },
        // 滚动由 scrollTick / targetIndex 自己管: 切换菜单时保留目录位置, 定位当前章时才复位.
        resetKey = scrollTick,
        startIndex = targetIndex,
        listState = listState,
        // WearUI 下顶上那根紫条: 钉住不动，单击在「目录」和「三个按钮」之间切换。
        header = if (timeToggle) null else {
            { MenuBar(menuOpen) { toggleMenu() } }
        },
    ) {
        // 有紫条时上边距用列表首项 Spacer 充当, 这样紫条能贴着屏幕顶部, 留白只加在列表内容上;
        // 用时间行时上下边距交给骨架处理, 不再额外加 Spacer.
        if (!timeToggle) item { Spacer(Modifier.height(prefs.marginTop.dp)) }

        if (menuOpen) {
            item {
                Button(
                    onClick = onOpenNumber,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RectangleShape,
                    colors = readerButtonColors(),
                    border = readerButtonBorder(),
                ) {
                    Text("数字跳转章节", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
            // 关菜单会回到开菜单前的滑动位置, 所以「跳回正在读的那一章」单独给一个按钮.
            item {
                Button(
                    onClick = { locateCurrentChapter() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RectangleShape,
                    colors = readerButtonColors(),
                    border = readerButtonBorder(),
                ) {
                    Text("定位当前章节", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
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
            item {
                Button(
                    onClick = onBackToFileList,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RectangleShape,
                    colors = readerButtonColors(),
                    border = readerButtonBorder(),
                ) {
                    Text("返回文件目录", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        } else {
            item {
                ListHeader {
                    Text(
                        text = book.title,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item {
                ListSubHeader {
                    Text(
                        text = "${book.author} · 共 ${titles.size} 节",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (resume != null) {
                item(key = RESUME_KEY) {
                    Card(
                        onClick = { onOpenChapter(resume.chapter) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RectangleShape,
                        colors = readerCardColors(),
                        border = readerCardBorder(),
                    ) {
                        Text(
                            text = "继续阅读",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = titles[resume.chapter],
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = "第 ${resume.chapter + 1} / ${titles.size} 节",
                            style = MaterialTheme.typography.bodyExtraSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            itemsIndexed(
                titles,
                key = { index, _ -> "$CHAPTER_KEY_PREFIX$index" },
                contentType = { _, _ -> "chapter" },
            ) { index, title ->
                Card(
                    onClick = { onOpenChapter(index) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RectangleShape,
                    colors = readerCardColors(),
                    border = readerCardBorder(),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        // 只有「正在读」这一章的章节名染成当前章颜色，其余名字保持默认色，
                        // 滚到位之后一眼就能认出自己在哪一章。
                        color = if (index == currentChapter) {
                            currentChapterColor
                        } else {
                            Color.Unspecified
                        },
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = if (index == currentChapter) {
                            "正在读 · 第 ${index + 1} / ${titles.size} 节"
                        } else {
                            "第 ${index + 1} / ${titles.size} 节"
                        },
                        style = MaterialTheme.typography.bodyExtraSmall,
                        // 当前章用强调色标出来，滚到位之后一眼能看到自己在哪。
                        color = if (index == currentChapter) {
                            currentChapterColor
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // 下边距同理, 有紫条时用列表末尾 Spacer 充当 (目录和按钮两个列表都有); 用时间行时交给骨架.
        if (!timeToggle) item { Spacer(Modifier.height(prefs.marginBottom.dp)) }
    }
}

/**
 * 顶上那根紫条：既是这一页的开关，也报当前状态。
 *
 * 高度只有 [MenuBarHeight]（标准 Wear 按钮是 52dp），纵向内容边距压到 0，
 * 这样文字还塞得下、一条窄带子也不占地方；默认的 minHeight 是 52dp，
 * 但库只在「上层给的最小高度是 0」时才用它（`defaultMinSize` 的规矩），
 * 所以这里显式写死高度是压得下去的。
 *
 * 横向不能也写 0：Button 的 contentPadding 是**一整块**，只传 vertical = 0 会把
 * horizontal 一起清零，框就贴着字（「菜单 ▾」的箭头会压到右边框上）。
 * 2026-11-01 起固定留 [MenuBarHorizontalPadding]，字和边框之间才有呼吸。
 *
 * 宽度只包住文字（不撑满），外层 Box 负责居中；配色直接用按钮色 + 正文色，
 * 和页面里其他按钮保持一致。
 */
@Composable
private fun MenuBar(menuOpen: Boolean, onToggle: () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Button(
            onClick = onToggle,
            modifier = Modifier.height(MenuBarHeight),
            shape = RectangleShape,
            colors = readerButtonColors(),
            border = readerButtonBorder(),
            contentPadding = PaddingValues(horizontal = MenuBarHorizontalPadding, vertical = 0.dp),
        ) {
            Text(
                // 目录模式提示「点我能开菜单」，菜单模式提示「点我能收起来」。
                text = if (menuOpen) "✕" else "菜单 ▾",
                textAlign = TextAlign.Center,
            )
        }
    }
}
