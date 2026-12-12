package com.xialiangok.xlreader.data.lan

import com.xialiangok.xlreader.data.ReaderPreferences
import com.xialiangok.xlreader.data.blueOf
import com.xialiangok.xlreader.data.file.defaultRootPath
import com.xialiangok.xlreader.data.file.formatSize
import com.xialiangok.xlreader.data.file.transferEntry
import com.xialiangok.xlreader.data.greenOf
import com.xialiangok.xlreader.data.redOf
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Method
import fi.iki.elonen.NanoHTTPD.Response
import fi.iki.elonen.NanoHTTPD.ResponseException
import fi.iki.elonen.NanoHTTPD.TempFile
import fi.iki.elonen.NanoHTTPD.TempFileManager
import fi.iki.elonen.NanoHTTPD.TempFileManagerFactory
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.URLEncoder
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 局域网文件管理服务.
 *
 * 手表现在很多机器能直连 Wi-Fi, 但往里面传书还是得插线或找第三方助手. 这里在手表上开一个
 * 只监听局域网的 HTTP 服务: 手机浏览器打开页面, 输密码, 就能上传 / 下载文件.
 *
 * 几个刻意的取舍:
 * 1. 监听地址不对外提供配置: 绑本机所有网卡 (调用方传 hostname 时只绑那个地址, 绑不上
 *    直接报错); 端口固定 [DEFAULT_PORT], 被占用时才退到系统分配的端口, 界面会写明.
 * 2. 服务只在内网可达, 也没有任何外网请求; 密码来自 lanip.txt.xlr, 默认 88888888,
 *    关掉页面后服务立即停止.
 * 3. 下载走 HTTP Range, 浏览器断线 / 暂停后能接着传 (断点续传), 大书不用从头再来;
 *    勾选多个文件时打成一个 zip 一起下.
 * 4. 所有路径都先 canonical 再确认落在存储根目录里, 访问不到应用私有数据和 /proc 之类的地方.
 * 5. 勾选条目后能移动 / 复制 / 粘贴 / 删除, 与手表上的选择模式同一套语义:
 *    移动 / 复制只是把路径放进剪贴板, 进目标目录点粘贴才真的动文件 (移动完剪贴板自动清空).
 * 6. 除了内部存储根目录, 还能切到本应用的私有 data 目录 (设置 / 历史 / 缓存都在那儿),
 *    两个根都做 canonical 限制, 不许跳到别处.
 * 7. 上传时勾了网页上的「更新文件」, 传上来的文件还会覆盖到快速分类清单
 *    (`shared_prefs/xlreader_lanfastflie.txt.xlr`, 见 [updateQuickClassifyFiles]) 里
 *    各文件夹下的同名文件; 不勾就是普通上传.
 *
 * @param hostname      只绑这个本机地址; null = 绑所有网卡 (0.0.0.0).
 * @param port          监听端口, 0 表示让系统分配.
 * @param cacheDir      上传时的临时文件目录 (Android 的 java.io.tmpdir 不可靠, 必须自己指定).
 * @param rootPath      能浏览的根: 内部存储根目录.
 * @param appDataPath   应用私有 data 目录; 传 null / 空串就不开放这个入口.
 * @param defaultPath   登录后默认停在哪个目录: 进这个页面时手表文件列表所在的目录.
 * @param password      访问密码, 取自 lanip.txt.xlr 的 key (默认 88888888).
 * @param textColor     网页正文颜色, 跟设置里的正文颜色走 (已含亮度).
 * @param textColorAlpha 文字透明度 0..255.
 * @param mutedTextColor 次要文字颜色, 跟设置里压暗一档的次要颜色走.
 */
class LanFileManagerServer(
    hostname: String? = null,
    port: Int,
    private val cacheDir: File,
    rootPath: String,
    appDataPath: String? = null,
    defaultPath: String,
    val password: String,
    textColor: Int = ReaderPreferences.DEFAULT_TEXT_COLOR,
    textColorAlpha: Int = ReaderPreferences.DEFAULT_COLOR_ALPHA,
    mutedTextColor: Int = ReaderPreferences.DEFAULT_TEXT_COLOR,
) : NanoHTTPD(hostname, port) {

    /** 网页里的正文色 / 次要色, 直接拼成 CSS 颜色. */
    private val textCss: String = cssColor(textColor, textColorAlpha)
    private val mutedCss: String = cssColor(mutedTextColor, textColorAlpha)

    /** 存储根目录, 所有路径不能跳出去. */
    private val root: File = File(rootPath).canonicalFile

    /** 应用私有 data 目录: 网页右上角的「数据目录」就是跳到这里; null = 不开放. */
    private val appDataRoot: File? = appDataPath?.takeIf { it.isNotBlank() }
        ?.let { runCatching { File(it).canonicalFile }.getOrNull() }
        ?.takeIf { it.isDirectory }

    /** 登录后第一次进列表停的目录 (路径可能已经被删, 那就退回根目录). */
    private val startDir: File = File(defaultPath).canonicalFile
        .takeIf { it.isDirectory && isInsideRootOf(it, root) }
        ?: root

    /** 已登录的 cookie token; 服务一停全部失效. */
    private val tokens: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** 剪贴板: 复制 / 移动过的条目路径, 等用户进到目标目录再粘贴. */
    private class Clipboard(val paths: List<String>, val move: Boolean)

    /** 每个登录会话各有一份剪贴板, 退出登录时一起丢掉, 互相不串. */
    private val clipboards = ConcurrentHashMap<String, Clipboard>()

    init {
        // 上次异常退出可能留下没删掉的批量下载 zip, 起服务时先清一遍.
        cacheDir.listFiles { file -> file.name.startsWith(ZIP_PREFIX) }?.forEach { it.delete() }

        // 上传的临时文件放应用缓存目录. NanoHTTPD 默认用 java.io.tmpdir, 在 Android 上
        // 那个目录未必可写, 上传会直接报错.
        setTempFileManagerFactory(object : TempFileManagerFactory {
            override fun create(): TempFileManager = object : TempFileManager {
                private val created = mutableListOf<File>()

                override fun clear() {
                    created.forEach { it.delete() }
                    created.clear()
                }

                override fun createTempFile(filenameHint: String?): TempFile {
                    val file = File.createTempFile("xlr-lan-", ".tmp", cacheDir)
                    created += file
                    return object : TempFile {
                        override fun delete() {
                            file.delete()
                        }

                        override fun getName(): String = file.absolutePath

                        override fun open(): OutputStream = FileOutputStream(file)
                    }
                }
            }
        })
    }

    // NanoHTTPD 默认会对 text/* 做 gzip, 那会和 Range 的 Content-Range / Content-Length 打架.
    override fun useGzipWhenAccepted(response: Response): Boolean = false

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri
        val method = session.method

        // POST 的表单字段 / 上传文件都在 body 里, 必须先解析再读 parms.
        // LinkedHashMap: 多文件上传时按用户选择顺序落盘.
        val postedFiles = LinkedHashMap<String, String>()
        if (method == Method.POST) {
            forceUtf8Multipart(session)
            try {
                session.parseBody(postedFiles)
            } catch (e: IOException) {
                return textResponse(Response.Status.INTERNAL_ERROR, "读取上传内容失败")
            } catch (e: ResponseException) {
                return textResponse(Response.Status.BAD_REQUEST, "请求格式不对")
            }
        }

        return try {
            when {
                uri == "/login" -> if (method == Method.POST) {
                    handleLogin(session)
                } else {
                    htmlResponse(
                        LanFileManagerHtml.loginPage(
                            error = false,
                            textColor = textCss,
                            mutedColor = mutedCss,
                        ),
                    )
                }

                uri == "/logout" -> {
                    tokenOf(session)?.let {
                        tokens.remove(it)
                        clipboards.remove(it)
                    }
                    redirect("/login")
                }

                // 除了登录页 / 退出, 其余一律要登录.
                !isAuthorized(session) -> redirect("/login")

                uri == "/" || uri == "/list" -> listPage(session)
                uri == "/download" -> download(session)
                uri == "/upload" -> if (method == Method.POST) {
                    upload(session, postedFiles)
                } else {
                    redirect("/list")
                }

                // 文件操作全是 POST + 跳回当前目录, 结果用 msg 带回去显示一行.
                uri == "/move" -> if (method == Method.POST) {
                    takeSelection(session, move = true)
                } else {
                    redirect("/list")
                }

                uri == "/copy" -> if (method == Method.POST) {
                    takeSelection(session, move = false)
                } else {
                    redirect("/list")
                }

                uri == "/paste" -> if (method == Method.POST) {
                    pasteSelection(session)
                } else {
                    redirect("/list")
                }

                uri == "/delete" -> if (method == Method.POST) {
                    deleteSelection(session)
                } else {
                    redirect("/list")
                }

                uri == "/favicon.ico" -> textResponse(Response.Status.NOT_FOUND, "")
                else -> textResponse(Response.Status.NOT_FOUND, "页面不存在")
            }
        } catch (e: Exception) {
            textResponse(Response.Status.INTERNAL_ERROR, e.message ?: "服务出错")
        }
    }

    /** 登录: 密码对上就发一个会话 cookie, 并跳到默认目录. */
    private fun handleLogin(session: IHTTPSession): Response {
        val given = session.parms["password"].orEmpty().trim()
        if (given != password) {
            return htmlResponse(
                LanFileManagerHtml.loginPage(
                    error = true,
                    textColor = textCss,
                    mutedColor = mutedCss,
                ),
            )
        }
        val token = UUID.randomUUID().toString()
        tokens += token
        return redirect(listUrl(startDir)).apply {
            addHeader("Set-Cookie", "xlr_lan=$token; Path=/; HttpOnly; SameSite=Lax")
        }
    }

    /** 列目录: 面包屑 + 每项一行, 底部是上传表单. */
    private fun listPage(session: IHTTPSession): Response {
        val dir = resolveDir(session.parms["path"])
        val children = dir.listFiles()
            ?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
            ?: emptyList()
        val items = buildString {
            if (children.isEmpty()) {
                append(LanFileManagerHtml.emptyItem())
            } else {
                children.forEach { child ->
                    append(
                        LanFileManagerHtml.fileItem(
                            name = child.name,
                            path = child.absolutePath,
                            isDirectory = child.isDirectory,
                            sizeText = if (child.isDirectory) "" else formatSize(child.length()),
                            sizeBytes = if (child.isDirectory) 0L else child.length(),
                        ),
                    )
                }
            }
        }
        // 两个根之间一键切换: 在内部存储里就提供「数据目录」, 在 data 目录里就提供「内部存储」.
        val switch = appDataRoot?.let { appData ->
            if (isInsideRootOf(dir, appData)) "内部存储" to listUrl(root)
            else "数据目录" to listUrl(appData)
        }
        val html = LanFileManagerHtml.filesPage(
            breadcrumb = breadcrumbOf(dir),
            items = items,
            path = dir.absolutePath,
            textColor = textCss,
            mutedColor = mutedCss,
            message = session.parms["msg"].orEmpty().take(160),
            switchLabel = switch?.first.orEmpty(),
            switchUrl = switch?.second.orEmpty(),
        )
        return htmlResponse(html)
    }

    /**
     * 下载入口.
     *
     * GET 带一个 path = 单文件 (支持 Range 断点续传);
     * POST 带 batch = 勾选多个文件, 单文件还是直接给, 多个打成一个 zip.
     */
    private fun download(session: IHTTPSession): Response {
        val batch = session.parms["batch"]
        if (!batch.isNullOrBlank()) return downloadBatch(batch)

        val file = resolveFile(session.parms["path"]) ?: return textResponse(
            Response.Status.NOT_FOUND,
            "文件不存在或不在允许的目录里",
        )
        if (file.isDirectory) return redirect(listUrl(file))
        // 路径合法但文件不在了: 给 404, 别让 FileInputStream 抛出去变成 500.
        if (!file.isFile) return textResponse(Response.Status.NOT_FOUND, "文件不存在")
        return serveFile(file, session.headers["range"])
    }

    /** 单个文件响应: 按 Range 头给 200 或 206. */
    private fun serveFile(file: File, rangeHeader: String?): Response {
        val total = file.length()
        val range = parseRange(rangeHeader, total)
        if (range is ByteRange.Invalid) {
            return NanoHTTPD.newFixedLengthResponse(
                Response.Status.RANGE_NOT_SATISFIABLE,
                MIME_PLAINTEXT,
                "",
            ).apply { addHeader("Content-Range", "bytes */$total") }
        }

        val start = (range as? ByteRange.Ok)?.start ?: 0L
        val end = (range as? ByteRange.Ok)?.end ?: (total - 1)
        val length = if (total == 0L) 0L else end - start + 1
        val input = FileInputStream(file)
        input.channel.position(start)
        val status = if (range is ByteRange.Ok) Response.Status.PARTIAL_CONTENT else Response.Status.OK
        return NanoHTTPD.newFixedLengthResponse(status, mimeOf(file.name), input, length).apply {
            addHeader("Accept-Ranges", "bytes")
            addHeader("Content-Disposition", contentDisposition(file.name))
            if (range is ByteRange.Ok) addHeader("Content-Range", "bytes $start-$end/$total")
        }
    }

    /**
     * 批量下载: 把勾选的文件打成一个 zip.
     *
     * 只勾了一个文件时不打包, 直接按单文件给 —— 这样那个文件仍然能断点续传.
     * zip 先写到 cacheDir, 响应发完由流自己的 close 删掉, 不在手表上留垃圾.
     */
    private fun downloadBatch(raw: String): Response {
        val files = raw.split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { resolveFile(it) }
            .filter { it.isFile }
        if (files.isEmpty()) return textResponse(Response.Status.NOT_FOUND, "没有可下载的文件")
        if (files.size == 1) return serveFile(files.first(), null)

        val zipFile = try {
            File.createTempFile(ZIP_PREFIX, ".zip", cacheDir)
        } catch (e: IOException) {
            return textResponse(Response.Status.INTERNAL_ERROR, "打包失败")
        }
        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zip ->
                val used = mutableSetOf<String>()
                files.forEach { file ->
                    zip.putNextEntry(ZipEntry(uniqueEntryName(file.name, used)))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        } catch (e: Exception) {
            zipFile.delete()
            return textResponse(Response.Status.INTERNAL_ERROR, "打包失败")
        }

        val zipName = "XLreader_files_" +
            SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date()) + ".zip"
        val input = object : FilterInputStream(FileInputStream(zipFile)) {
            override fun close() {
                super.close()
                zipFile.delete()
            }
        }
        return NanoHTTPD.newFixedLengthResponse(
            Response.Status.OK,
            "application/zip",
            input,
            zipFile.length(),
        ).apply { addHeader("Content-Disposition", contentDisposition(zipName)) }
    }

    /** zip 里重名时加 (2) (3), 免得覆盖掉同名文件. */
    private fun uniqueEntryName(name: String, used: MutableSet<String>): String {
        if (used.add(name)) return name
        val base = name.substringBeforeLast('.', name)
        val extension = name.substringAfterLast('.', "")
        var index = 2
        while (true) {
            val candidate = if (extension.isEmpty()) "$base ($index)" else "$base ($index).$extension"
            if (used.add(candidate)) return candidate
            index++
        }
    }

    /**
     * 上传: 表单可以一次选多个文件.
     *
     * NanoHTTPD 解析 multipart 时把原始文件名放在 parms 里 (多文件时键名会被改成
     * file / file1 / file2), 内容落在临时文件里; 这里按 field 把每个临时文件
     * 拷到当前目录, 同名直接覆盖.
     *
     * 表单上勾了「更新文件」时, 每个上传好的文件再按快速分类清单 (shared_prefs 里的
     * xlreader_lanfastflie.txt.xlr) 覆盖到各分类文件夹里的同名文件 —— 分类文件夹里
     * 存的往往是同一份文件的旧版本, 传一份新的上去就等于把那几处一起更新.
     */
    private fun upload(session: IHTTPSession, postedFiles: Map<String, String>): Response {
        val dir = resolveDir(session.parms["path"])
        // 勾选框只有勾上才会进表单, 没有这个键就是不更新.
        // 读 parameters (多值) 而不是已废弃的 parms: multipart 的普通字段也在这里.
        val updateQuickClassify = session.parameters["update"]?.isNotEmpty() == true
        var uploaded = 0
        var updated = 0
        postedFiles.forEach { (field, tempPath) ->
            val safeName = session.parms[field]
                ?.replace('\\', '/')
                ?.substringAfterLast('/')
                ?.takeIf { it.isNotBlank() && it != "." && it != ".." }
                ?: return@forEach
            val target = File(dir, safeName)
            if (!isInsideAllowed(target)) return@forEach
            val copied = runCatching { File(tempPath).copyTo(target, overwrite = true) }.isSuccess
            if (!copied) return@forEach
            uploaded++
            // 分类清单在应用私有的 data 目录里; 没开放 data 目录时就没有这份清单.
            if (updateQuickClassify) {
                updated += appDataRoot?.let { updateQuickClassifyFiles(it, target) } ?: 0
            }
        }
        return redirect(listUrl(dir, uploadSummary(uploaded, updated)))
    }

    /** 上传结果: 传了几个; 勾了「更新文件」时再说一句覆盖了几个分类文件. */
    private fun uploadSummary(uploaded: Int, updated: Int): String = when {
        uploaded == 0 -> "上传失败"
        updated == 0 -> "已上传 $uploaded 个文件"
        else -> "已上传 $uploaded 个文件, 并更新了 $updated 个快速分类文件"
    }

    /**
     * 移动 / 复制: 只把勾选的条目放进剪贴板, 真正的文件操作等粘贴时在目标目录做.
     *
     * 勾选里可能是目录, 和手表上的选择模式同一套语义: 整项搬 (目录连同里面内容一起).
     */
    private fun takeSelection(session: IHTTPSession, move: Boolean): Response {
        val dir = resolveDir(session.parameters["dir"]?.firstOrNull())
        val token = tokenOf(session) ?: return redirect("/login")
        val picked = selectedPaths(session)
        if (picked.isEmpty()) {
            return redirect(listUrl(dir, if (move) "先勾选要移动的条目" else "先勾选要复制的条目"))
        }
        clipboards[token] = Clipboard(picked, move)
        return redirect(
            listUrl(dir, "已${if (move) "剪切" else "复制"} ${picked.size} 项, 进目标文件夹后点粘贴"),
        )
    }

    /** 把剪贴板里的条目放进当前目录; 移动完剪贴板清空(原件没了), 复制保留, 方便贴到多个目录. */
    private fun pasteSelection(session: IHTTPSession): Response {
        val dir = resolveDir(session.parameters["dir"]?.firstOrNull())
        val token = tokenOf(session) ?: return redirect("/login")
        val clipboard = clipboards[token]
            ?: return redirect(listUrl(dir, "还没有复制或移动任何条目"))
        var done = 0
        var firstError: String? = null
        clipboard.paths.forEach { raw ->
            val source = resolveFile(raw)
            if (source == null) {
                if (firstError == null) firstError = "有 1 项不在允许的目录里"
                return@forEach
            }
            val failure = transferEntry(source, dir, clipboard.move)
            if (failure == null) done++ else if (firstError == null) firstError = failure
        }
        if (clipboard.move && done > 0) clipboards.remove(token)
        val verb = if (clipboard.move) "移动" else "粘贴"
        return redirect(listUrl(dir, summary(verb, done, clipboard.paths.size, firstError)))
    }

    /** 删除勾选的条目: 目录连里面内容一起删 (手表上的删除也是 deleteRecursively). */
    private fun deleteSelection(session: IHTTPSession): Response {
        val dir = resolveDir(session.parameters["dir"]?.firstOrNull())
        val picked = selectedPaths(session)
        if (picked.isEmpty()) return redirect(listUrl(dir, "先勾选要删除的条目"))
        var done = 0
        var firstError: String? = null
        picked.forEach { raw ->
            val file = resolveFile(raw)
            // 两个根目录本身永远不删: 整块存储 / 应用数据清空就再也回不来了.
            if (file == null ||
                file.absolutePath == root.absolutePath ||
                file.absolutePath == appDataRoot?.absolutePath
            ) {
                if (firstError == null) firstError = "有 1 项不能删除"
                return@forEach
            }
            if (file.deleteRecursively()) {
                done++
            } else if (firstError == null) {
                firstError = "${file.name} 删除失败"
            }
        }
        return redirect(listUrl(dir, summary("删除", done, picked.size, firstError)))
    }

    /** 操作结果的统一文案: 全成功只报数量, 有失败补一句原因. */
    private fun summary(verb: String, done: Int, total: Int, firstError: String?): String = when {
        done == 0 -> firstError ?: "$verb 失败"
        firstError == null -> "已$verb $done 项"
        else -> "已$verb $done 项, ${total - done} 项失败: $firstError"
    }

    /**
     * 勾选的条目. 必须读 parameters: 老的 getParms 一个键只给第一个值, 多选会丢.
     *
     * 两个根本身 (内部存储 / data 目录) 不是可搬、可删的条目, 直接剔掉:
     * 万一有人手工构造请求把它们塞进来, 也不至于把整棵树搬走.
     */
    private fun selectedPaths(session: IHTTPSession): List<String> =
        session.parameters["path"].orEmpty()
            .mapNotNull { resolveFile(it)?.absolutePath }
            .filter { it != root.absolutePath && it != appDataRoot?.absolutePath }
            .distinct()

    /**
     * 给 multipart 请求补上 charset=UTF-8.
     *
     * 手机浏览器发 multipart/form-data 时不带 charset, NanoHTTPD 就按 US-ASCII 解
     * Content-Disposition, 中文文件名每个字节都变成替换字符后再落盘, 名字里只剩 ? 且无法还原.
     * 解析前把请求头改成 UTF-8, multipart 的头部和普通字段就都按 UTF-8 解了.
     */
    private fun forceUtf8Multipart(session: IHTTPSession) {
        val headers = session.headers
        val contentType = headers["content-type"] ?: return
        if (!contentType.startsWith("multipart/form-data", ignoreCase = true)) return
        if (contentType.contains("charset=", ignoreCase = true)) return
        headers["content-type"] = "$contentType; charset=UTF-8"
    }

    // ---------- 路径 / URL 小工具 ----------

    private fun isInsideRootOf(file: File, base: File): Boolean {
        val path = file.absolutePath
        val basePath = base.absolutePath
        return path == basePath || path.startsWith(basePath + File.separator)
    }

    /** 允许浏览的根: 内部存储根目录, 以及可选的 App 数据目录. */
    private fun isInsideAllowed(file: File): Boolean =
        isInsideRootOf(file, root) || (appDataRoot?.let { isInsideRootOf(file, it) } == true)

    /** 把请求里的 path 变成真实目录; 越界 / 不存在一律退回默认目录或根目录. */
    private fun resolveDir(raw: String?): File {
        val candidate = raw?.takeIf { it.isNotBlank() }?.let { File(it) } ?: startDir
        val canonical = runCatching { candidate.canonicalFile }.getOrNull() ?: return root
        return when {
            canonical.isDirectory && isInsideAllowed(canonical) -> canonical
            canonical.isFile && isInsideAllowed(canonical) -> canonical.parentFile ?: root
            else -> startDir
        }
    }

    /** 下载 / 文件操作用: 必须是允许的根下的条目, 否则返回 null. */
    private fun resolveFile(raw: String?): File? {
        val canonical = raw?.takeIf { it.isNotBlank() }
            ?.let { runCatching { File(it).canonicalFile }.getOrNull() }
            ?: return null
        return canonical.takeIf { isInsideAllowed(it) }
    }

    /** 列表地址; 带上 [message] 时页面顶部会显示一行操作结果 (跳转后一次性显示, 不落盘). */
    private fun listUrl(dir: File, message: String? = null): String {
        val url = "/list?path=" + URLEncoder.encode(dir.absolutePath, "UTF-8")
        if (message.isNullOrBlank()) return url
        return url + "&msg=" + URLEncoder.encode(message, "UTF-8")
    }

    /**
     * 面包屑: 当前所在那棵树的根 + 从根到当前目录的每一级, 最后一级是当前页.
     *
     * 内部存储和 App 数据目录是两棵树, 根的显示名跟着换.
     */
    private fun breadcrumbOf(dir: File): String {
        val treeRoot = appDataRoot?.takeIf { isInsideRootOf(dir, it) } ?: root
        val rootLabel = if (treeRoot == appDataRoot) "数据目录" else "内部存储"
        val builder = StringBuilder()
        builder.append("<a href=\"")
        builder.append(listUrl(treeRoot))
        builder.append("\">")
        builder.append(rootLabel)
        builder.append("</a>")
        val relative = runCatching { dir.relativeTo(treeRoot).path }.getOrDefault("")
        val parts = relative.split(File.separator).filter { it.isNotEmpty() }
        var accumulated = treeRoot
        parts.forEachIndexed { index, part ->
            accumulated = File(accumulated, part)
            builder.append("<span class=\"sep\">/</span>")
            if (index == parts.lastIndex) {
                builder.append("<span class=\"current\">")
                builder.append(LanFileManagerHtml.escape(part))
                builder.append("</span>")
            } else {
                builder.append("<a href=\"")
                builder.append(listUrl(accumulated))
                builder.append("\">")
                builder.append(LanFileManagerHtml.escape(part))
                builder.append("</a>")
            }
        }
        return builder.toString()
    }

    private fun tokenOf(session: IHTTPSession): String? =
        session.headers["cookie"]
            ?.split(';')
            ?.map { it.trim() }
            ?.firstOrNull { it.startsWith(COOKIE_NAME + "=") }
            ?.substringAfter('=')

    private fun isAuthorized(session: IHTTPSession): Boolean =
        tokenOf(session)?.let { it in tokens } == true

    private fun redirect(location: String): Response =
        NanoHTTPD.newFixedLengthResponse(Response.Status.REDIRECT_SEE_OTHER, MIME_HTML, "").apply {
            addHeader("Location", location)
        }

    private fun htmlResponse(html: String): Response =
        NanoHTTPD.newFixedLengthResponse(Response.Status.OK, MIME_HTML, html)

    private fun textResponse(status: Response.IStatus, message: String): Response =
        NanoHTTPD.newFixedLengthResponse(status, MIME_PLAINTEXT, message)

    private fun contentDisposition(name: String): String {
        val encoded = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
        return "attachment; filename=\"download\"; filename*=UTF-8''$encoded"
    }

    /** 只认单段 Range: bytes=start-end / start- / -suffix. 其余当没有 Range. */
    private fun parseRange(header: String?, total: Long): ByteRange {
        if (header == null || total <= 0L) return ByteRange.None
        val value = header.trim()
        if (!value.startsWith("bytes=")) return ByteRange.None
        val spec = value.removePrefix("bytes=").substringBefore(',')
        val dash = spec.indexOf('-')
        if (dash < 0) return ByteRange.None
        val startText = spec.substring(0, dash).trim()
        val endText = spec.substring(dash + 1).trim()
        return try {
            when {
                startText.isEmpty() -> {
                    // -N: 最后 N 个字节.
                    val suffix = endText.toLong()
                    if (suffix <= 0L) return ByteRange.Invalid
                    val length = suffix.coerceAtMost(total)
                    ByteRange.Ok(total - length, total - 1)
                }

                else -> {
                    val start = startText.toLong()
                    if (start >= total) return ByteRange.Invalid
                    val end = if (endText.isEmpty()) total - 1 else endText.toLong()
                    if (end < start) return ByteRange.Invalid
                    ByteRange.Ok(start, end.coerceAtMost(total - 1))
                }
            }
        } catch (e: NumberFormatException) {
            ByteRange.None
        }
    }

    private sealed interface ByteRange {
        data object None : ByteRange
        data object Invalid : ByteRange
        data class Ok(val start: Long, val end: Long) : ByteRange
    }

    companion object {
        /** 默认端口, 与 lanip.txt.xlr 的默认配置一致; 被占用时改用系统分配的端口. */
        const val DEFAULT_PORT = 8888

        private const val COOKIE_NAME = "xlr_lan"
        private const val MIME_HTML = "text/html; charset=utf-8"
        private const val MIME_PLAINTEXT = "text/plain; charset=utf-8"

        /** 批量下载 zip 的临时文件前缀. */
        private const val ZIP_PREFIX = "xlr-lan-zip-"

        /** 密码固定 8 位数字. */
        private const val PASSWORD_LENGTH = 8

        /** 8 位随机数字密码: 只作 launch 的兜底默认值, 正常路径用 lanip.txt.xlr 里的 key. */
        fun newPassword(): String {
            val random = SecureRandom()
            return buildString(PASSWORD_LENGTH) {
                repeat(PASSWORD_LENGTH) { append(random.nextInt(10)) }
            }
        }

        /** `0xRRGGBB` + 透明度拼成 CSS 颜色 (8 位十六进制, 所有现代浏览器都认). */
        fun cssColor(rgb: Int, alpha: Int): String = String.format(
            Locale.US,
            // CSS 的 8 位十六进制是 #RRGGBBAA (不是 Android 的 ARGB), 两位透明度放最后.
            "#%02X%02X%02X%02X",
            redOf(rgb),
            greenOf(rgb),
            blueOf(rgb),
            alpha.coerceIn(0, 255),
        )

        /**
         * 起服务: 按给的地址 (默认所有网卡) + 端口绑, 端口被占用再退到系统分配端口.
         *
         * 地址不退让: 传了 hostname 就只绑这个地址, 绑不上直接抛 IOException, 由界面报错.
         *
         * 端口和地址在构造时定死, 所以每次失败都得新建一个实例再绑; start() 绑定失败会抛 IOException.
         * 退让顺序:
         * 1. 设定地址 + 设定端口 (理想情况, 完全按设置);
         * 2. 设定地址 + 系统分配端口 (端口被占用).
         */
        fun launch(
            cacheDir: File,
            rootPath: String = defaultRootPath(),
            appDataPath: String? = null,
            defaultPath: String,
            textColor: Int = ReaderPreferences.DEFAULT_TEXT_COLOR,
            textColorAlpha: Int = ReaderPreferences.DEFAULT_COLOR_ALPHA,
            mutedTextColor: Int = ReaderPreferences.DEFAULT_TEXT_COLOR,
            hostname: String? = null,
            port: Int = DEFAULT_PORT,
            password: String = newPassword(),
        ): LanFileManagerServer {
            fun create(bindHost: String?, bindPort: Int) = LanFileManagerServer(
                hostname = bindHost,
                port = bindPort,
                cacheDir = cacheDir,
                rootPath = rootPath,
                appDataPath = appDataPath,
                defaultPath = defaultPath,
                password = password,
                textColor = textColor,
                textColorAlpha = textColorAlpha,
                mutedTextColor = mutedTextColor,
            )

            var lastError: IOException? = null
            for ((bindHost, bindPort) in launchAttempts(hostname, port)) {
                val candidate = create(bindHost, bindPort)
                try {
                    candidate.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true)
                    return candidate
                } catch (e: IOException) {
                    lastError = e
                    runCatching { candidate.stop() }
                }
            }
            throw lastError ?: IOException("端口绑定失败")
        }

        /** [launch] 的退让顺序, 去重后逐次尝试; 地址只按传进来的那个, 不退到所有网卡. */
        private fun launchAttempts(hostname: String?, port: Int): List<Pair<String?, Int>> =
            listOf(
                hostname to port,
                hostname to 0,
            ).distinct()

        /** 常见扩展名的 Content-Type; 不认识的当二进制下载. */
        private fun mimeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
            "html", "htm" -> "text/html; charset=utf-8"
            "css" -> "text/css; charset=utf-8"
            "js" -> "application/javascript; charset=utf-8"
            "json" -> "application/json; charset=utf-8"
            "txt", "log", "md" -> "text/plain; charset=utf-8"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "svg" -> "image/svg+xml"
            "pdf" -> "application/pdf"
            "epub" -> "application/epub+zip"
            "zip" -> "application/zip"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "mp4" -> "video/mp4"
            "apk" -> "application/vnd.android.package-archive"
            else -> "application/octet-stream"
        }
    }
}
