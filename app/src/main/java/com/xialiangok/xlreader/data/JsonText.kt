package com.xialiangok.xlreader.data

/**
 * 极简 JSON 读写, 只服务于设置文件 (设置 / 主题 / 局域网地址).
 *
 * 为什么不用 org.json: 设置文件的读写在本地 JVM 单元测试里也要跑, 而 org.json 是 Android
 * 平台类, 本地测试里只有空壳 (调用会抛 "not mocked"). 这里的格式很简单, 自己解析几十行就够,
 * 也省掉一个第三方依赖.
 *
 * 支持对象 / 数组 / 字符串 / 数字 / 布尔 / null; 读取宽松 (多余空白随便写),
 * 写出去的是带缩进的 JSON, 用户可以直接手改.
 */
internal object JsonText {

  /** 解析一段 JSON; 格式不对时抛 [IllegalArgumentException], 由调用方决定退回默认值. */
  fun parse(text: String): Any? {
    val parser = Parser(text)
    val value = parser.readValue()
    parser.skipWhitespace()
    require(parser.pos >= text.length) { "JSON 后面还有多余内容" }
    return value
  }

  /** 把 Map / List / 基本类型写成 JSON 文本. */
  fun stringify(value: Any?, pretty: Boolean = true): String {
    val out = StringBuilder()
    write(value, if (pretty) 0 else -1, out)
    return out.toString()
  }

  private fun write(value: Any?, level: Int, out: StringBuilder) {
    when (value) {
      null -> out.append("null")
      is String -> appendString(value, out)
      is Boolean -> out.append(value)
      is Int, is Long, is Short, is Byte -> out.append(value.toString())
      is Float -> out.append(numberText(value.toDouble()))
      is Double -> out.append(numberText(value))
      is Map<*, *> -> writeObject(value, level, out)
      is Iterable<*> -> writeArray(value, level, out)
      else -> appendString(value.toString(), out)
    }
  }

  private fun writeObject(value: Map<*, *>, level: Int, out: StringBuilder) {
    if (value.isEmpty()) {
      out.append("{}")
      return
    }
    out.append('{')
    value.entries.forEachIndexed { index, entry ->
      if (index > 0) out.append(',')
      newLine(level + 1, out)
      appendString(entry.key.toString(), out)
      out.append(if (level >= 0) ": " else ":")
      write(entry.value, level + 1, out)
    }
    newLine(level, out)
    out.append('}')
  }

  private fun writeArray(value: Iterable<*>, level: Int, out: StringBuilder) {
    val items = value.toList()
    if (items.isEmpty()) {
      out.append("[]")
      return
    }
    out.append('[')
    items.forEachIndexed { index, item ->
      if (index > 0) out.append(',')
      newLine(level + 1, out)
      write(item, level + 1, out)
    }
    newLine(level, out)
    out.append(']')
  }

  private fun newLine(level: Int, out: StringBuilder) {
    if (level < 0) return
    out.append('\n')
    repeat(level) { out.append("  ") }
  }

  private fun numberText(value: Double): String =
    if (value.isNaN() || value.isInfinite()) "0" else value.toString()

  private fun appendString(value: String, out: StringBuilder) {
    out.append('"')
    for (char in value) {
      when (char) {
        '"' -> out.append("\\\"")
        '\\' -> out.append("\\\\")
        '\n' -> out.append("\\n")
        '\r' -> out.append("\\r")
        '\t' -> out.append("\\t")
        else -> if (char < ' ') out.append("\\u").append(char.code.toString(16).padStart(4, '0')) else out.append(char)
      }
    }
    out.append('"')
  }

  private class Parser(private val text: String) {
    var pos = 0

    fun skipWhitespace() {
      while (pos < text.length && text[pos].isWhitespace()) pos++
    }

    fun readValue(): Any? {
      skipWhitespace()
      require(pos < text.length) { "JSON 意外结束" }
      return when (text[pos]) {
        '{' -> readObject()
        '[' -> readArray()
        '"' -> readString()
        't' -> { expect("true"); true }
        'f' -> { expect("false"); false }
        'n' -> { expect("null"); null }
        else -> readNumber()
      }
    }

    private fun readObject(): Map<String, Any?> {
      check('{')
      val result = LinkedHashMap<String, Any?>()
      skipWhitespace()
      if (peek() == '}') {
        pos++
        return result
      }
      while (true) {
        skipWhitespace()
        val key = readString()
        skipWhitespace()
        check(':')
        result[key] = readValue()
        skipWhitespace()
        when (next()) {
          ',' -> continue
          '}' -> return result
          else -> throw IllegalArgumentException("JSON 对象缺少逗号或右括号")
        }
      }
    }

    private fun readArray(): List<Any?> {
      check('[')
      val result = mutableListOf<Any?>()
      skipWhitespace()
      if (peek() == ']') {
        pos++
        return result
      }
      while (true) {
        result.add(readValue())
        skipWhitespace()
        when (next()) {
          ',' -> continue
          ']' -> return result
          else -> throw IllegalArgumentException("JSON 数组缺少逗号或右括号")
        }
      }
    }

    private fun readString(): String {
      skipWhitespace()
      check('"')
      val result = StringBuilder()
      while (pos < text.length) {
        when (val char = text[pos++]) {
          '"' -> return result.toString()
          '\\' -> {
            require(pos < text.length) { "JSON 转义不完整" }
            when (val escaped = text[pos++]) {
              '"' -> result.append('"')
              '\\' -> result.append('\\')
              '/' -> result.append('/')
              'b' -> result.append('\b')
              'f' -> result.append('\u000C')
              'n' -> result.append('\n')
              'r' -> result.append('\r')
              't' -> result.append('\t')
              'u' -> {
                require(pos + 4 <= text.length) { "JSON 的 \\u 转义不完整" }
                result.append(text.substring(pos, pos + 4).toInt(16).toChar())
                pos += 4
              }
              else -> throw IllegalArgumentException("未知的 JSON 转义: $escaped")
            }
          }
          else -> result.append(char)
        }
      }
      throw IllegalArgumentException("JSON 字符串没有结束")
    }

    private fun readNumber(): Number {
      val start = pos
      if (peek() == '-') pos++
      while (pos < text.length && (text[pos].isDigit() || text[pos] in ".eE+-")) pos++
      val token = text.substring(start, pos)
      require(token.isNotEmpty()) { "JSON 里出现无法识别的值" }
      return if (token.any { it == '.' || it == 'e' || it == 'E' }) {
        token.toDoubleOrNull() ?: throw IllegalArgumentException("JSON 数字格式不对: $token")
      } else {
        token.toLongOrNull() ?: throw IllegalArgumentException("JSON 数字格式不对: $token")
      }
    }

    private fun expect(word: String) {
      require(text.startsWith(word, pos)) { "JSON 里期望 $word" }
      pos += word.length
    }

    private fun peek(): Char = if (pos < text.length) text[pos] else '\u0000'

    private fun next(): Char {
      require(pos < text.length) { "JSON 意外结束" }
      return text[pos++]
    }

    private fun check(char: Char) {
      skipWhitespace()
      require(pos < text.length && text[pos] == char) { "JSON 里期望 $char" }
      pos++
    }
  }
}

/** 把任意 JSON 值当成对象读; 不是对象就是空表 (坏文件按默认值处理). */
internal fun Any?.jsonObject(): Map<String, Any?> =
  (this as? Map<*, *>)?.entries?.associate { it.key.toString() to it.value }.orEmpty()

/** 从对象里取子对象. */
internal fun Map<String, Any?>.jsonObject(key: String): Map<String, Any?> = this[key].jsonObject()

/** 把任意 JSON 值当成数组读. */
internal fun Any?.jsonArray(): List<Any?> = this as? List<*> ?: emptyList()

/** 字符串; 数字也接受 (用户手改时可能忘了引号). */
internal fun Any?.jsonString(): String? = when (this) {
  is String -> this
  is Number -> this.toString()
  else -> null
}

/** 整数; 小数会被截断 (颜色通道 / 字号这类字段不需要小数). */
internal fun Any?.jsonInt(): Int? = when (this) {
  is Number -> this.toInt()
  is String -> this.trim().toIntOrNull()
  else -> null
}

/** 数值; 亮度 / 屏幕亮度这类字段要保留小数. */
internal fun Any?.jsonNumber(): Double? = when (this) {
  is Number -> this.toDouble()
  is String -> this.trim().toDoubleOrNull()
  else -> null
}

/** 布尔; 也接受 "true" / "1" / 1 这种手写形态. */
internal fun Any?.jsonBool(): Boolean? = when (this) {
  is Boolean -> this
  is Number -> this.toInt() != 0
  is String -> when (trim().lowercase()) {
    "true", "1", "on", "yes" -> true
    "false", "0", "off", "no" -> false
    else -> null
  }
  else -> null
}
