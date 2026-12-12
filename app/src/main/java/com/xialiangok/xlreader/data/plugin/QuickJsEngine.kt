package com.xialiangok.xlreader.data.plugin

import android.util.Log
import app.cash.quickjs.QuickJs
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

private const val TAG = "XlReaderPlugin"

/**
 * 插件脚本用的 JavaScript 引擎.
 *
 * QuickJS 的运行时与内存都不算小, 而打开 app / 浏览文件时根本用不到插件:
 * 所以这里只做懒启动, 第一次执行脚本才创建 QuickJs 实例并加载 native 库,
 * 平时连引擎对象都不存在.
 *
 * QuickJS 运行时不能并发访问, 所有调用都排队在同一个单线程上;
 * 线程本身也是第一次执行脚本时才建, 不占 app 启动时间.
 */
object QuickJsEngine {
  private val dispatcher by lazy {
    Executors.newSingleThreadExecutor { runnable ->
      Thread(runnable, "xlreader-quickjs").apply { isDaemon = true }
    }.asCoroutineDispatcher()
  }

  private val lock = Mutex()

  /** null = 还没启动; [close] 之后回到 null. */
  private var engine: QuickJs? = null

  /** 执行一段插件脚本, 返回最后一个表达式的值; 脚本出错抛 QuickJsException. */
  suspend fun eval(code: String, fileName: String = "plugin.js"): Any? =
    withContext(dispatcher) {
      lock.withLock {
        val js = engine ?: QuickJs.create().also {
          engine = it
          Log.i(TAG, "QuickJS 已启动")
        }
        js.evaluate(code, fileName)
      }
    }

  /** 执行一个插件文件. */
  suspend fun evalFile(pluginFile: File): Any? =
    eval(pluginFile.readText(), pluginFile.name)

  /**
   * 跑一个插件: 先把宿主接口挂到脚本全局, 再执行入口脚本.
   *
   * 每次执行都重新 `set`: 这样上一个插件留下的 `xlreader` 不会带着旧的目录 / 文件继续用.
   */
  suspend fun runPluginFile(pluginFile: File, api: PluginApi): Any? =
    withContext(dispatcher) {
      lock.withLock {
        val js = engine ?: QuickJs.create().also {
          engine = it
          Log.i(TAG, "QuickJS 已启动")
        }
        js.set(PLUGIN_API_GLOBAL, PluginApi::class.java, api)
        js.set(PLUGIN_CONSOLE_GLOBAL, PluginConsole::class.java, EngineConsole(pluginFile.name))
        js.evaluate(pluginFile.readText(), pluginFile.name)
      }
    }

  /** 关掉引擎并释放 native 内存; 下次执行会重新启动. */
  suspend fun close() = withContext(dispatcher) {
    lock.withLock {
      engine?.let {
        it.close()
        engine = null
        Log.i(TAG, "QuickJS 已关闭")
      }
    }
  }
}

/** 脚本里的 `console.log` / `console.error`: 只写日志, 不弹 Toast (免得刷屏). */
class EngineConsole(private val fileName: String) : PluginConsole {
  override fun log(message: String) {
    Log.i(TAG, "[$fileName] $message")
  }

  override fun error(message: String) {
    Log.e(TAG, "[$fileName] $message")
  }
}
