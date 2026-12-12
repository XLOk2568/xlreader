package com.xialiangok.xlreader.data.plugin

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.xialiangok.xlreader.data.JsonText
import com.xialiangok.xlreader.data.file.readTextLeniently
import java.io.File
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** 插件脚本里的全局名: `xlreader` 是宿主接口, `console` 是日志. */
const val PLUGIN_API_GLOBAL = "xlreader"
const val PLUGIN_CONSOLE_GLOBAL = "console"

private const val TAG = "XlReaderPlugin"

/**
 * 插件能调用的宿主接口.
 *
 * 参数 / 返回值只用 JS 能直接传的基本类型 (String / boolean):
 * 二进制走 base64, 列表走 JSON 字符串, 这样不用碰 QuickJS 桥对字节数组和对象数组的限制.
 *
 * 所有方法都是同步的, 在 QuickJS 线程上执行; 只有 [confirm] 会卡住等用户点按钮.
 */
interface PluginApi {
  /** 固定是 "Android". */
  fun getPlatform(): String

  /** app 的 versionName. */
  fun getAppVersion(): String

  /** 当前活动的目录 (文件列表正在看的那个目录) 的绝对路径. */
  fun getCurrentDir(): String

  /** 当前选中的文件, 绝对路径的 JSON 数组, 用 JSON.parse 转成数组. */
  fun getSelectedFilesJson(): String

  /** 插件自己所在的目录. */
  fun getPluginDir(): String

  fun exists(path: String): Boolean

  fun mkdirs(path: String): Boolean

  fun delete(path: String): Boolean

  /** 列目录, JSON 数组: [{name, path, isDirectory, size}]. */
  fun listDirJson(path: String): String

  /** 按 UTF-8 / GB18030 宽松解码读文本. */
  fun readText(path: String): String

  /** 读二进制, 返回 base64. */
  fun readBase64(path: String): String

  fun writeText(path: String, text: String): Boolean

  /** 写二进制, [base64] 是 base64 编码的字节. */
  fun writeBase64(path: String, base64: String): Boolean

  fun toast(message: String)

  /** 弹一个「继续 / 取消」框, 用户点完才返回; 插件线程会一直等. */
  fun confirm(message: String): Boolean

  fun log(message: String)
}

/** 脚本里的 `console`. */
interface PluginConsole {
  fun log(message: String)
  fun error(message: String)
}

/**
 * 插件要求确认时弹出来的那一句.
 *
 * 由插件线程发起, 界面画框, [answer] 由界面调用; 只认第一次点击.
 */
class PluginConfirm internal constructor(
  val message: String,
  private val onAnswer: (Boolean) -> Unit,
) {
  private var answered = false

  fun answer(ok: Boolean) {
    if (answered) return
    answered = true
    onAnswer(ok)
  }
}

/**
 * 确认框的桥: 插件线程会阻塞在 [ask] 上, 等界面把结果交回来.
 *
 * 超时 (5 分钟) 就当作取消, 免得用户离开页面后插件线程永远挂着.
 */
class PluginConfirmController {
  private val main = Handler(Looper.getMainLooper())

  /** 当前要画的确认框; null 表示没有. */
  var pending by mutableStateOf<PluginConfirm?>(null)
    private set

  fun ask(message: String): Boolean {
    val latch = CountDownLatch(1)
    val answer = booleanArrayOf(false)
    main.post {
      pending = PluginConfirm(message) { ok ->
        answer[0] = ok
        pending = null
        latch.countDown()
      }
    }
    val answered = latch.await(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    // 超时后把还挂着的框收掉, 别让用户点一个已经失效的按钮.
    if (!answered) main.post { pending = null }
    return answer[0]
  }

  /** 用户点了按钮 (或关掉框). */
  fun answer(ok: Boolean) {
    pending?.answer(ok)
  }

  private companion object {
    const val CONFIRM_TIMEOUT_SECONDS = 300L
  }
}

/**
 * 一次插件执行的宿主环境: 拿到的是「哪个目录 / 哪个文件」, 以及这次执行专属的确认框桥.
 *
 * 文件路径不额外限制: 用户装的本地脚本, 和文件列表本身一样按「所有文件访问」权限读写.
 */
class PluginSession(
  context: Context,
  private val pluginHome: File,
  private val startDir: File,
  private val pickedFiles: List<File>,
  private val confirms: PluginConfirmController,
) : PluginApi {
  private val appContext = context.applicationContext
  private val main = Handler(Looper.getMainLooper())

  override fun getPlatform(): String = "Android"

  override fun getAppVersion(): String = appVersionName(appContext)

  override fun getCurrentDir(): String = startDir.absolutePath

  override fun getSelectedFilesJson(): String =
    JsonText.stringify(pickedFiles.map { it.absolutePath })

  override fun getPluginDir(): String = pluginHome.absolutePath

  override fun exists(path: String): Boolean = File(path).exists()

  override fun mkdirs(path: String): Boolean = File(path).let { it.isDirectory || it.mkdirs() }

  override fun delete(path: String): Boolean = File(path).let { !it.exists() || it.deleteRecursively() }

  override fun listDirJson(path: String): String {
    val entries = File(path).listFiles()
      ?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
      ?.map {
        mapOf(
          "name" to it.name,
          "path" to it.absolutePath,
          "isDirectory" to it.isDirectory,
          "size" to it.length(),
        )
      }
      .orEmpty()
    return JsonText.stringify(entries)
  }

  override fun readText(path: String): String = readTextLeniently(File(path))

  override fun readBase64(path: String): String =
    Base64.getEncoder().encodeToString(File(path).readBytes())

  override fun writeText(path: String, text: String): Boolean =
    writeFile(File(path)) { it.writeText(text) }

  override fun writeBase64(path: String, base64: String): Boolean =
    writeFile(File(path)) { it.writeBytes(Base64.getDecoder().decode(base64)) }

  override fun toast(message: String) {
    main.post { Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show() }
  }

  override fun confirm(message: String): Boolean = confirms.ask(message)

  override fun log(message: String) {
    Log.i(TAG, "[${pluginHome.name}] $message")
  }

  private fun writeFile(file: File, block: (File) -> Unit): Boolean = runCatching {
    file.parentFile?.mkdirs()
    block(file)
  }.isSuccess
}
