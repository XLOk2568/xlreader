package com.xialiangok.xlreader.presentation.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.xialiangok.xlreader.data.epub.EpubBook
import com.xialiangok.xlreader.presentation.BindGestureActions
import com.xialiangok.xlreader.presentation.scrollByDp
import com.xialiangok.xlreader.presentation.theme.LocalReaderPreferences
import com.xialiangok.xlreader.presentation.theme.ReaderSurface
import com.xialiangok.xlreader.presentation.theme.readerButtonBorder
import com.xialiangok.xlreader.presentation.theme.readerButtonColors
import kotlinx.coroutines.launch

/** 输入框最多收几位：本书的节数不会是天文数字，多出来的位数只会是误触。 */
private const val MAX_CHAPTER_DIGITS = 5

/**
 * 数字跳章页：目录页顶部「数字跳转章节」按钮打开的附页。
 *
 * 之所以单独一页而不是在目录里插一个输入框：手表屏幕就那么大，输入框一聚焦，
 * 系统键盘会把列表整个盖住；做成独立的一页，输入的时候不用管下面的章节列表。
 *
 * 页面从上到下三件事：
 * 1. 「是否返回」——给一个回目录的去处（直角、文字居中、撑满宽度）；
 * 2. 下滑之后是只能输数字的输入框与「跳转」（输入第几章就跳到第几章）；
 * 3. 底部再给一个「返回」，单击回目录。
 *
 * 「没有这一章」是按下「跳转」时才判断的：越界（或压根没输）就弹 404 并**取消这次操作**
 * （清掉输入，等用户重新输），不做任何跳转。
 *
 * @param book 当前这本书：校验章号范围、显示总节数都靠它。
 * @param onOpenChapter 跳转：打开第 N 章（从 0 开始）。
 * @param onBack 回目录页。
 */
@Composable
fun ChapterListScreenNumber(
    book: EpubBook,
    onOpenChapter: (Int) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    // 输入框里的内容：只允许数字（键盘给数字键盘，字符也再过滤一遍）。
    var input by remember { mutableStateOf("") }
    /** 非 null 就弹 404：内容是给用户看的说明，弹完清掉输入。 */
    var notFoundMessage by remember { mutableStateOf<String?>(null) }

    val chapterCount = book.chapterTitles.size
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    // 体感手势：这一页挂在目录页下面（根组件的 gesturePage 也把它算作目录页），
    // 所以「返回」照旧回目录、翻页照样按像素（dp）滚；单击不登记 —— 屏幕正中是输入框，没有「选中项」可点。
    BindGestureActions(
        onBack = onBack,
        onScrollBy = { delta -> scope.launch { scrollByDp(listState, delta, density) } },
    )

    /** 校验输入并跳转；无效就弹 404 并取消这次操作。 */
    fun jump() {
        val number = input.toIntOrNull()
        if (number == null || number !in 1..chapterCount) {
            notFoundMessage = if (number == null) {
                "请输入 1 - $chapterCount 之间的章号"
            } else {
                "没有第 $number 章（本书共 $chapterCount 节）"
            }
            // 输错的内容清掉
            input = ""
            return
        }
        onOpenChapter(number - 1)
    }

    WearListScreen(listState = listState) {
        item {
            ListHeader {
                Text(
                    text = "跳转章节",
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item {
            ListSubHeader {
                Text(
                    text = "共 $chapterCount 节 · 输入章节号",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item {
            // Wear M3 的 Card 只有「可点击」那一种重载，包成卡片会跟输入框抢点击，
            // 所以和手势改名一样，用一个同色的圆角容器当外壳。
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ReaderSurface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                BasicTextField(
                    value = input,
                    // 只收数字：键盘已经切成数字盘，这里再兜一层，粘贴进来的字母也进不去。
                    onValueChange = { raw -> input = raw.filter(Char::isDigit).take(MAX_CHAPTER_DIGITS) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = MaterialTheme.typography.titleSmall.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { innerTextField ->
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            if (input.isEmpty()) {
                                Text(
                                    text = "输入章节号",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            innerTextField()
                        }
                    },
                )
            }
        }

        item {
            Button(
                onClick = { jump() },
                modifier = Modifier.fillMaxWidth(),
                shape = RectangleShape,
                colors = readerButtonColors(),
                border = readerButtonBorder(),
            ) {
                Text("跳转", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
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

    // 没有这一章：弹 404，把这次操作作废。
    // 用 ui.window.Dialog 自己画，理由同数据管理页：Wear 的 AlertDialog 强制底部双图标按钮。
    // 底色取主题的背景色, 上下留白取设置里的上下边距 (原来是写死的 surfaceContainer + 32dp).
    // 与首页删除确认框同一套: 内容放进列表, 屏矮时靠列表自己滚, 不再用 padding + verticalScroll.
    val message = notFoundMessage
    if (message != null) {
        Dialog(onDismissRequest = { notFoundMessage = null }) {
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
                        text = "404",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    Button(
                        onClick = { notFoundMessage = null },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RectangleShape,
                        colors = readerButtonColors(),
                        border = readerButtonBorder(),
                    ) {
                        Text("确定", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    }
                }
                item { Spacer(Modifier.height(prefs.marginBottom.dp)) }
            }
        }
    }
}
