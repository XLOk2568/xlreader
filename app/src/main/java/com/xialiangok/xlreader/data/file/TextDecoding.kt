package com.xialiangok.xlreader.data.file

import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * 宽松地读文本: 先看 BOM, 再按 UTF-8 严格解一次, 解不了就按 GB18030 (老 txt 常见).
 *
 * 严格解很重要: 默认的 UTF-8 解码遇到坏字节会悄悄换成 `�`, 那样就判不出该退到 GB18030 了.
 *
 * 阅读页和插件 (xlreader.readText) 共用这一份, 免得同一个 txt 在两个地方解出不一样的内容.
 */
fun readTextLeniently(file: File): String {
  val bytes = file.readBytes()
  if (bytes.isEmpty()) return ""
  val (charset, offset) = when {
    bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
      Charset.forName("UTF-8") to 3
    bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
      Charset.forName("UTF-16LE") to 2
    bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
      Charset.forName("UTF-16BE") to 2
    else -> null to 0
  }
  val body = if (offset == 0) bytes else bytes.copyOfRange(offset, bytes.size)
  if (charset != null) return decodeStrictly(body, charset) ?: String(body, charset)
  return decodeStrictly(body, Charsets.UTF_8) ?: String(body, Charset.forName("GB18030"))
}

/** 严格解码; 有坏字节就返回 null, 由调用方换一种编码再试. */
private fun decodeStrictly(bytes: ByteArray, charset: Charset): String? = try {
  charset.newDecoder()
    .onMalformedInput(CodingErrorAction.REPORT)
    .onUnmappableCharacter(CodingErrorAction.REPORT)
    .decode(ByteBuffer.wrap(bytes))
    .toString()
} catch (e: CharacterCodingException) {
  null
}
