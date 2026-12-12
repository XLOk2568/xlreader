package com.xialiangok.xlreader.data.lan

import java.net.URLEncoder

/**
 * 局域网文件管理的两个页面模板.
 *
 * 深色主题, 纯静态 CSS, 不放任何外部资源: 手表这边只起一个本地服务, 手机浏览器不该为它
 * 再去连 CDN. 占位符都是纯文本替换, 模板里没有 Kotlin 会插值的字符.
 * 风格跟手表上一致: 全直角, 文字颜色用设置里的正文颜色.
 */
object LanFileManagerHtml {

    /** 登录页. [error] 为 true 时插一段密码错误提示. */
    fun loginPage(error: Boolean, textColor: String, mutedColor: String): String = LOGIN_HTML
        .replace("{{TEXT_COLOR}}", textColor)
        .replace("{{MUTED_COLOR}}", mutedColor)
        .replace(
            "{{ERROR_BLOCK}}",
            if (error) """<div class="error">密码错误, 请按手表上显示的 8 位数字密码重新输入</div>""" else "",
        )

    /**
     * 文件管理页.
     *
     * @param breadcrumb 已经是拼好的 HTML 面包屑.
     * @param items      已经是拼好的 `<li>` 列表内容.
     * @param path       当前目录的绝对路径, 上传表单要用.
     * @param textColor  正文字色, 跟设置里的正文颜色走.
     * @param mutedColor 次要字色, 跟设置里压暗一档的次要颜色走.
     * @param message    上一操作的结果 (移动 / 粘贴 / 删除后跳回来时带的一句), 空串就不显示.
     * @param switchLabel 顶部「内部存储 / 数据目录」切换链接的文字; 空串就不显示.
     * @param switchUrl  切换链接的目标地址.
     */
    fun filesPage(
        breadcrumb: String,
        items: String,
        path: String,
        textColor: String,
        mutedColor: String,
        message: String = "",
        switchLabel: String = "",
        switchUrl: String = "",
    ): String = FILES_HTML
        .replace("{{TEXT_COLOR}}", textColor)
        .replace("{{MUTED_COLOR}}", mutedColor)
        .replace("{{BREADCRUMB}}", breadcrumb)
        .replace("{{FILE_ITEMS}}", items)
        .replace("{{PATH}}", URLEncoder.encode(path, "UTF-8"))
        .replace("{{CURRENT_PATH}}", escape(path))
        .replace(
            "{{FLASH}}",
            if (message.isBlank()) "" else """<div class="flash">${escape(message)}</div>""",
        )
        .replace(
            "{{SWITCH}}",
            if (switchLabel.isBlank() || switchUrl.isBlank()) {
                ""
            } else {
                """<a class="switch" href="$switchUrl">${escape(switchLabel)}</a>"""
            },
        )

    /**
     * 单个列表项: 目录带斜杠、文件带大小, 都走下载 / 列表链接.
     *
     * 每项前面都有复选框: 勾中的文件可以批量下载, 而移动 / 复制 / 删除连目录一起选
     * (目录不参与批量下载, 脚本只收不带 data-dir 的项).
     * 文件行带上原始字节数 `data-size`: 网页要先拿到总大小, 再按已接收字节算进度.
     */
    fun fileItem(
        name: String,
        path: String,
        isDirectory: Boolean,
        sizeText: String = "",
        sizeBytes: Long = 0L,
    ): String {
        val href = if (isDirectory) {
            "/list?path=" + URLEncoder.encode(path, "UTF-8")
        } else {
            "/download?path=" + URLEncoder.encode(path, "UTF-8")
        }
        val icon = if (isDirectory) "\uD83D\uDCC1" else "\uD83D\uDCC4"
        val label = escape(name) + if (isDirectory) "/" else ""
        val size = if (isDirectory) "" else """<span class="size">${escape(sizeText)}</span>"""
        val pick = if (isDirectory) {
            """<input type="checkbox" class="pick" value="${escape(path)}" data-dir="1">"""
        } else {
            """<input type="checkbox" class="pick" value="${escape(path)}">"""
        }
        val sizeAttribute = if (isDirectory) "" else " data-size=\"$sizeBytes\""
        return "<li$sizeAttribute>$pick<span class=\"icon\">$icon</span>" +
            "<a class=\"name\" href=\"$href\">$label</a>$size</li>"
    }

    /** 空目录提示. */
    fun emptyItem(): String = """<li class="empty">此文件夹为空</li>"""

    /** 转义成 HTML 文本, 文件名里的 & < > 引号不能原样吐进页面. */
    fun escape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private const val LOGIN_HTML = """
<!doctype html>
<html lang="zh-CN">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
  <meta name="color-scheme" content="dark">
  <meta http-equiv="Cache-Control" content="no-store">
  <title>XLreader · 登录</title>
  <style>
    :root{
      color-scheme: dark;
      --bg:#0d1117; --surface:#161b22; --surface-2:#1c2128;
      --border:#30363d; --text:{{TEXT_COLOR}}; --muted:{{MUTED_COLOR}};
      --link:#58a6ff; --green:#238636; --green-hover:#2ea043;
      --purple:#bc8cff; --purple-hover:#d2a8ff; --danger:#f85149;
    }
    *{box-sizing:border-box}
    html{-webkit-text-size-adjust:100%}
    .sr-only{position:absolute;width:1px;height:1px;padding:0;margin:-1px;
      overflow:hidden;clip:rect(0 0 0 0);white-space:nowrap;border:0}
    body{
      margin:0; min-height:100vh;
      display:flex; flex-direction:column;
      align-items:center; justify-content:center;
      gap:2rem; padding:1.5rem;
      background:radial-gradient(1200px 600px at 50% -10%, #1b2130 0%, var(--bg) 55%);
      color:var(--text);
      font-family:-apple-system,BlinkMacSystemFont,"Segoe UI","Noto Sans SC",
                  "PingFang SC","Microsoft YaHei",sans-serif;
      -webkit-tap-highlight-color:transparent;
    }
    .card{
      width:100%; max-width:380px;
      background:var(--surface); border:1px solid var(--border);
      border-radius:0; padding:2rem 1.75rem;
      box-shadow:0 20px 60px -30px rgba(0,0,0,.9);
    }
    .logo{
      width:56px; height:56px; display:grid; place-items:center;
      font-size:1.8rem; border-radius:0; margin-bottom:1.1rem;
      background:linear-gradient(135deg,#2a2140,#1c2128);
      border:1px solid var(--border);
    }
    h1{font-size:1.25rem;margin:0 0 .4rem;font-weight:600;letter-spacing:-.01em}
    .hint{color:var(--muted);font-size:.9rem;margin:0 0 1.5rem;line-height:1.5}
    label.field{display:block}
    input[type=password]{
      width:100%; padding:.9rem 1rem;
      font-size:1.1rem; letter-spacing:.35em; text-align:center;
      color:var(--text); background:var(--bg);
      border:1px solid var(--border); border-radius:0;
      outline:none; transition:border-color .15s, box-shadow .15s;
    }
    input[type=password]::placeholder{
      letter-spacing:normal; color:var(--muted); font-size:.95rem;
    }
    input[type=password]:focus{
      border-color:var(--purple);
      box-shadow:0 0 0 3px rgba(188,140,255,.18);
    }
    .btn-primary{
      width:100%; margin-top:1rem; padding:.85rem 1rem;
      font-size:1rem; font-weight:600; color:#fff;
      background:var(--green); border:none; border-radius:0;
      cursor:pointer; transition:background .15s;
    }
    .btn-primary:hover{background:var(--green-hover)}
    .btn-primary:active{transform:translateY(1px)}
    .error{
      display:flex; align-items:center; gap:.5rem;
      margin:0 0 1rem; padding:.7rem .9rem; font-size:.9rem;
      color:var(--danger);
      background:rgba(248,81,73,.08);
      border:1px solid rgba(248,81,73,.25);
      border-radius:0;
    }
    footer{text-align:center;font-size:.9rem}
    footer .brand{
      color:var(--purple); font-weight:600;
      text-decoration:none; letter-spacing:.02em;
      transition:color .15s;
    }
    footer .brand:hover{color:var(--purple-hover);text-decoration:underline}
    footer .sub{display:block;margin-top:.35rem;color:var(--muted);font-size:.78rem}
  </style>
</head>
<body>
  <main class="card">
    <div class="logo">📚</div>
    <h1>XLreader 文件管理</h1>
    <p class="hint">请输入手表屏幕上显示的 8 位数字密码</p>

    {{ERROR_BLOCK}}

    <form method="post" action="/login" autocomplete="off">
      <label class="field">
        <span class="sr-only">密码</span>
        <input type="password" name="password" placeholder="8 位数字密码"
               maxlength="8" inputmode="numeric" pattern="[0-9]*" autofocus required>
      </label>
      <button type="submit" class="btn-primary">进入</button>
    </form>
  </main>

  <footer>
    <a class="brand" href="https://github.com/XLOk2568/xlreader"
       target="_blank" rel="noopener noreferrer">XLreader</a>
    <span class="sub">局域网文件管理 · 数据不出内网</span>
  </footer>
</body>
</html>
"""

    private const val FILES_HTML = """
<!doctype html>
<html lang="zh-CN">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
  <meta name="color-scheme" content="dark">
  <meta http-equiv="Cache-Control" content="no-store">
  <title>XLreader · 文件</title>
  <style>
    :root{
      color-scheme: dark;
      --bg:#0d1117; --surface:#161b22; --surface-2:#1c2128;
      --border:#30363d; --text:{{TEXT_COLOR}}; --muted:{{MUTED_COLOR}};
      --link:#58a6ff; --green:#238636; --green-hover:#2ea043;
      --purple:#bc8cff; --purple-hover:#d2a8ff; --danger:#f85149;
    }
    *{box-sizing:border-box}
    html{-webkit-text-size-adjust:100%}
    body{
      margin:0; min-height:100vh;
      background:radial-gradient(1200px 600px at 50% -10%, #1b2130 0%, var(--bg) 55%);
      color:var(--text);
      font-family:-apple-system,BlinkMacSystemFont,"Segoe UI","Noto Sans SC",
                  "PingFang SC","Microsoft YaHei",sans-serif;
      -webkit-tap-highlight-color:transparent;
    }
    .wrap{width:100%;max-width:760px;margin:0 auto;padding:1.25rem 1rem 3rem}

    .topbar{
      display:flex; align-items:center; justify-content:space-between;
      gap:1rem; padding:.25rem .25rem 1rem;
    }
    .breadcrumb{
      display:flex; align-items:center; gap:.35rem;
      font-size:.9rem; flex-wrap:wrap; min-width:0;
    }
    .breadcrumb a{color:var(--link);text-decoration:none;padding:.1rem}
    .breadcrumb a:hover{text-decoration:underline}
    .breadcrumb .sep{color:var(--muted)}
    .breadcrumb .current{color:var(--text);font-weight:600}
    .logout{
      color:var(--muted); text-decoration:none; font-size:.9rem;
      white-space:nowrap; flex:none;
    }
    .logout:hover{color:var(--danger)}
    /* 顶部右侧: 内部存储 / 数据目录 切换 + 退出, 窄屏也不换行. */
    .toplinks{display:flex;align-items:center;gap:.9rem;flex:none}
    .switch{
      color:var(--purple); text-decoration:none; font-size:.9rem;
      white-space:nowrap; flex:none;
    }
    .switch:hover{color:var(--purple-hover);text-decoration:underline}

    .selectbar{
      display:flex; align-items:center; justify-content:space-between;
      gap:1rem; padding:0 .25rem .6rem; font-size:.9rem;
    }
    .selectbar label{
      display:flex; align-items:center; gap:.5rem;
      color:var(--muted); cursor:pointer; user-select:none;
    }
    .selectbar .pickinfo{color:var(--muted);font-size:.82rem}

    /* 文件操作条: 下载 / 移动 / 复制 / 粘贴 / 删除, 窄屏自动折行. */
    .actions{
      display:flex; flex-wrap:wrap; gap:.5rem;
      padding:0 .25rem .9rem;
    }
    .btn{
      flex:1 1 auto; padding:.55rem .9rem; font-size:.88rem;
      color:var(--text); background:var(--surface);
      border:1px solid var(--border); border-radius:0;
      cursor:pointer; white-space:nowrap; transition:border-color .15s, color .15s;
    }
    .btn:hover:not(:disabled){border-color:var(--purple);color:var(--purple-hover)}
    .btn.danger:hover:not(:disabled){border-color:var(--danger);color:var(--danger)}
    .btn:disabled{opacity:.4;cursor:not-allowed}

    /* 操作结果 (移动 / 粘贴 / 删除之后跳回来时显示一次). */
    .flash{
      margin:0 .25rem 1rem; padding:.6rem .9rem; font-size:.85rem;
      color:var(--text); background:rgba(188,140,255,.08);
      border:1px solid rgba(188,140,255,.3);
    }
    .flash[hidden]{display:none}

    /* 传输进度: 上传 / 下载都显示已传字节和百分比, 直角风格. */
    .progress{
      margin:0 .25rem 1rem; padding:.7rem .9rem;
      background:var(--surface); border:1px solid var(--border);
    }
    .progress[hidden]{display:none}
    .progress .row{
      display:flex; align-items:center; justify-content:space-between;
      gap:1rem; margin-bottom:.5rem; font-size:.82rem; color:var(--muted);
    }
    .progress .row .pct{font-variant-numeric:tabular-nums; flex:none}
    .progress .track{height:6px; background:var(--bg); border:1px solid var(--border); overflow:hidden}
    .progress .fill{height:100%; width:0; background:var(--green)}
    .progress.failed .fill{background:var(--danger)}

    input[type=checkbox]{
      width:1.15rem; height:1.15rem; flex:none;
      accent-color:var(--purple); cursor:pointer;
    }

    .card{
      background:var(--surface); border:1px solid var(--border);
      border-radius:0; overflow:hidden;
      box-shadow:0 20px 60px -30px rgba(0,0,0,.9);
    }

    .filelist{list-style:none;margin:0;padding:0}
    .filelist li{
      display:flex; align-items:center; gap:.7rem;
      padding:.75rem 1.1rem; min-height:3rem;
      border-bottom:1px solid var(--border);
    }
    .filelist li:last-child{border-bottom:none}
    .filelist .icon{width:1.4em;text-align:center;font-size:1.05rem;flex:none}
    .filelist .name{
      flex:1; min-width:0; color:var(--text); text-decoration:none;
      overflow:hidden; text-overflow:ellipsis; white-space:nowrap;
    }
    .filelist a.name:hover{color:var(--link)}
    .filelist .size{
      color:var(--muted); font-size:.82rem; flex:none;
      white-space:nowrap; font-variant-numeric:tabular-nums;
    }
    .filelist li.empty{
      justify-content:center; color:var(--muted); font-size:.9rem;
    }

    .upload{
      display:flex; gap:.6rem; align-items:center; flex-wrap:wrap;
      padding:1rem 1.1rem; border-top:1px solid var(--border);
      background:var(--surface-2);
    }
    input[type=file]{
      flex:1 1 200px; min-width:0;
      padding:.55rem .6rem; font-size:.9rem;
      color:var(--text); background:var(--bg);
      border:1px solid var(--border); border-radius:0;
    }
    input[type=file]::file-selector-button{
      margin-right:.7rem; padding:.4rem .85rem;
      color:var(--text); background:var(--surface);
      border:1px solid var(--border); border-radius:0;
      cursor:pointer; font:inherit;
    }
    input[type=file]::file-selector-button:hover{border-color:var(--purple)}
    /* 「更新文件」: 勾上才按快速分类清单覆盖同名文件, 不勾就是普通上传. */
    .upload label{
      display:flex; align-items:center; gap:.45rem;
      color:var(--muted); font-size:.88rem; white-space:nowrap;
      cursor:pointer; user-select:none;
    }
    .btn-primary{
      padding:.6rem 1.15rem; font-weight:600; color:#fff;
      background:var(--green); border:none; border-radius:0;
      cursor:pointer; white-space:nowrap; transition:background .15s;
    }
    .btn-primary:hover{background:var(--green-hover)}
    .btn-primary:disabled{opacity:.5;cursor:not-allowed}

    footer{text-align:center;margin-top:2rem;font-size:.9rem}
    footer .brand{
      color:var(--purple); font-weight:600;
      text-decoration:none; letter-spacing:.02em;
      transition:color .15s;
    }
    footer .brand:hover{color:var(--purple-hover);text-decoration:underline}
    footer .sub{display:block;margin-top:.35rem;color:var(--muted);font-size:.78rem}

    @media (max-width:480px){
      .wrap{padding:.75rem .6rem 2rem}
      .filelist li{padding:.7rem .85rem}
      .upload{padding:.85rem}
    }
  </style>
</head>
<body>
  <div class="wrap">
    <input type="hidden" id="currentPath" value="{{CURRENT_PATH}}">
    <header class="topbar">
      <nav class="breadcrumb" aria-label="路径">
        {{BREADCRUMB}}
      </nav>
      <div class="toplinks">
        {{SWITCH}}
        <a class="logout" href="/logout">退出</a>
      </div>
    </header>

    <div class="selectbar">
      <label><input type="checkbox" id="selectAll"> 全选</label>
      <span class="pickinfo" id="pickinfo"></span>
    </div>

    <div class="actions">
      <button type="button" class="btn" id="downloadBtn" disabled>下载</button>
      <button type="button" class="btn" id="moveBtn" disabled>移动</button>
      <button type="button" class="btn" id="copyBtn" disabled>复制</button>
      <button type="button" class="btn" id="pasteBtn">粘贴</button>
      <button type="button" class="btn danger" id="deleteBtn" disabled>删除</button>
    </div>

    {{FLASH}}

    <div class="progress" id="progress" hidden>
      <div class="row">
        <span id="progressText">准备中…</span>
        <span class="pct" id="progressPercent"></span>
      </div>
      <div class="track"><div class="fill" id="progressFill"></div></div>
    </div>

    <main class="card">
      <ul class="filelist">
        {{FILE_ITEMS}}
      </ul>

      <form class="upload" method="post"
            action="/upload?path={{PATH}}"
            enctype="multipart/form-data">
        <input type="file" name="file" multiple required>
        <label title="快速分类文件夹里有同名文件时, 用这次上传的文件覆盖它们">
          <input type="checkbox" name="update" value="1"> 更新文件
        </label>
        <button type="submit" class="btn-primary">上传</button>
      </form>
    </main>

    <footer>
      <a class="brand" href="https://github.com/XLOk2568/xlreader"
         target="_blank" rel="noopener noreferrer">XLreader</a>
      <span class="sub">局域网文件管理 · 数据仅在局域网环境内 · 下载支持断点续传</span>
    </footer>
  </div>

  <script>
  (function () {
    var form = document.querySelector('.upload');
    var input = form ? form.querySelector('input[type=file]') : null;
    var uploadButton = form ? form.querySelector('button') : null;

    // 传输进度条: 上传和下载都显示已传字节 + 百分比.
    var progress = document.getElementById('progress');
    var progressText = document.getElementById('progressText');
    var progressPercent = document.getElementById('progressPercent');
    var progressFill = document.getElementById('progressFill');

    function fmt(n) {
      if (n < 1024) return n + ' B';
      if (n < 1048576) return (n / 1024).toFixed(1) + ' KB';
      if (n < 1073741824) return (n / 1048576).toFixed(1) + ' MB';
      return (n / 1073741824).toFixed(2) + ' GB';
    }

    var ticker = null;
    var state = { label: '传输中', loaded: 0, total: 0 };

    function stopTicker() {
      if (ticker) {
        clearInterval(ticker);
        ticker = null;
      }
    }

    // 每 1.2 秒刷新一次显示, 不在每个 progress 事件里重排页面.
    function paint() {
      progress.hidden = false;
      progress.classList.remove('failed');
      var ratio = state.total > 0 ? Math.min(state.loaded / state.total, 1) : 0;
      progressText.textContent = state.total > 0
        ? (state.label + ' ' + fmt(state.loaded) + ' / ' + fmt(state.total))
        : (state.label + ' ' + fmt(state.loaded));
      progressPercent.textContent = state.total > 0 ? (Math.round(ratio * 100) + '%') : '';
      progressFill.style.width = (state.total > 0 ? (ratio * 100) : 0) + '%';
    }

    // 传输开始前先拿到总大小, 从 0 开始显示.
    function startProgress(label, total) {
      stopTicker();
      state.label = label || '传输中';
      state.loaded = 0;
      state.total = total > 0 ? total : 0;
      paint();
      ticker = setInterval(paint, 1200);
    }

    // 传完不等下一次刷新, 直接显示已完成.
    function finishProgress() {
      stopTicker();
      progress.hidden = false;
      progress.classList.remove('failed');
      progressText.textContent = '已完成';
      progressPercent.textContent = '100%';
      progressFill.style.width = '100%';
    }

    function resetProgress() {
      stopTicker();
      progress.hidden = true;
      progress.classList.remove('failed');
      progressFill.style.width = '0';
      progressText.textContent = '准备中…';
      progressPercent.textContent = '';
    }

    function fail(message) {
      stopTicker();
      progress.hidden = false;
      progress.classList.add('failed');
      progressFill.style.width = '100%';
      progressText.textContent = message;
      progressPercent.textContent = '';
    }

    // 同一个域, 能读 Content-Disposition 里的文件名.
    function dispositionName(xhr, fallback) {
      var header = xhr.getResponseHeader('Content-Disposition') || '';
      var match = /filename\*=UTF-8''([^;]+)/i.exec(header);
      if (match) {
        try { return decodeURIComponent(match[1]); } catch (e) {}
      }
      match = /filename="([^"]+)"/i.exec(header);
      return match ? match[1] : fallback;
    }

    function saveBlob(blob, name) {
      var url = URL.createObjectURL(blob);
      var a = document.createElement('a');
      a.href = url;
      a.download = name || 'download';
      a.style.display = 'none';
      document.body.appendChild(a);
      a.click();
      setTimeout(function () { a.remove(); URL.revokeObjectURL(url); }, 60000);
    }

    // 列表行上的原始字节数, 用来先算总大小.
    function rowSize(element) {
      var li = element && element.closest ? element.closest('li') : null;
      if (!li) return 0;
      return parseInt(li.getAttribute('data-size'), 10) || 0;
    }

    function rowTotal(items) {
      var sum = 0;
      items.forEach(function (item) { sum += rowSize(item); });
      return sum;
    }

    /**
     * XHR 传输: 总大小由调用方先算好; progress 事件只记对应端已接收的字节,
     * 由 1.2 秒的定时器刷到界面, 传完立刻切到已完成.
     */
    function transfer(opts) {
      startProgress(opts.label, opts.total || 0);
      var xhr = new XMLHttpRequest();
      xhr.open(opts.method, opts.url, true);
      xhr.responseType = 'blob';
      if (opts.contentType) xhr.setRequestHeader('Content-Type', opts.contentType);
      if (xhr.upload) {
        // 上传: 对端 (手表) 已收到的字节.
        xhr.upload.onprogress = function (e) {
          if (e.lengthComputable) {
            state.loaded = e.loaded;
            if (!state.total) state.total = e.total;
          }
        };
      }
      if (opts.mode === 'download') {
        // 下载: 本机 (手机) 已收到的字节.
        xhr.onprogress = function (e) {
          state.loaded = e.loaded;
          if (e.lengthComputable && !state.total) state.total = e.total;
        };
      }
      xhr.onload = function () {
        if (xhr.status >= 200 && xhr.status < 400) {
          finishProgress();
          opts.onDone(xhr);
        } else {
          fail('传输失败 (HTTP ' + xhr.status + ')');
          if (opts.onFail) opts.onFail();
        }
      };
      xhr.onerror = function () {
        fail('网络错误, 请确认手机和手表在同一个 Wi-Fi');
        if (opts.onFail) opts.onFail();
      };
      xhr.send(opts.body || null);
    }

    // 上传: 显示选了几个 / 多大, 传输时走 XHR 进度, 完成后刷新列表.
    if (form && input) {
      function showChosen() {
        var files = input.files || [];
        if (!files.length) {
          uploadButton.textContent = '上传';
          return;
        }
        var total = 0;
        for (var i = 0; i < files.length; i++) total += files[i].size;
        uploadButton.textContent = files.length > 1
          ? ('上传 ' + files.length + ' 个 · ' + fmt(total))
          : ('上传 ' + fmt(total));
      }
      input.addEventListener('change', showChosen);

      form.addEventListener('submit', function (e) {
        e.preventDefault();
        if (!input.files || !input.files.length) return;
        // 先算总大小: 多文件时就是所有文件字节之和.
        var totalSize = 0;
        for (var i = 0; i < input.files.length; i++) totalSize += input.files[i].size;
        uploadButton.disabled = true;
        uploadButton.textContent = '上传中…';
        transfer({
          mode: 'upload',
          label: '手表已接收',
          total: totalSize,
          method: 'POST',
          url: form.getAttribute('action'),
          body: new FormData(form),
          // 已完成先停在页面上, 过一会儿再刷新列表.
          onDone: function () {
            setTimeout(function () { window.location.reload(); }, 1200);
          },
          onFail: function () {
            uploadButton.disabled = false;
            showChosen();
          }
        });
      });
    }

    // 勾选 / 操作条: 下载只收文件, 移动 / 复制 / 删除连文件夹一起选.
    var picks = Array.prototype.slice.call(document.querySelectorAll('.pick'));
    var selectAll = document.getElementById('selectAll');
    var downloadBtn = document.getElementById('downloadBtn');
    var moveBtn = document.getElementById('moveBtn');
    var copyBtn = document.getElementById('copyBtn');
    var pasteBtn = document.getElementById('pasteBtn');
    var deleteBtn = document.getElementById('deleteBtn');
    var pickinfo = document.getElementById('pickinfo');
    var currentPath = document.getElementById('currentPath');
    var path = currentPath ? currentPath.value : '';
    if (!downloadBtn) return;

    function chosen() {
      return picks.filter(function (c) { return c.checked; });
    }
    // 文件夹不能打包进 zip, 批量下载只算文件.
    function chosenFiles() {
      return chosen().filter(function (c) { return !c.hasAttribute('data-dir'); });
    }
    function refresh() {
      var n = chosen().length;
      var files = chosenFiles().length;
      downloadBtn.textContent = files ? ('下载 (' + files + ')') : '下载';
      downloadBtn.disabled = files === 0;
      moveBtn.disabled = n === 0;
      copyBtn.disabled = n === 0;
      deleteBtn.disabled = n === 0;
      if (pickinfo) pickinfo.textContent = n ? ('已选 ' + n + ' 项') : '';
      if (selectAll) selectAll.checked = picks.length > 0 && n === picks.length;
    }
    picks.forEach(function (c) { c.addEventListener('change', refresh); });
    if (selectAll) {
      selectAll.addEventListener('change', function () {
        picks.forEach(function (c) { c.checked = selectAll.checked; });
        refresh();
      });
    }

    /**
     * 把勾选的条目交回服务端: 造一个隐藏表单 POST 过去, 服务端 303 回当前目录,
     * 结果文案跟在 msg 里显示一行. 这样和普通链接一样能整页刷新, 不用自己处理跳转.
     */
    function submitAction(action, withPicks) {
      var form = document.createElement('form');
      form.method = 'post';
      form.action = action;
      form.style.display = 'none';
      var dir = document.createElement('input');
      dir.type = 'hidden';
      dir.name = 'dir';
      dir.value = path;
      form.appendChild(dir);
      if (withPicks) {
        chosen().forEach(function (c) {
          var input = document.createElement('input');
          input.type = 'hidden';
          input.name = 'path';
          input.value = c.value;
          form.appendChild(input);
        });
      }
      document.body.appendChild(form);
      form.submit();
    }

    // 移动 / 复制: 先记进服务端的剪贴板, 用户翻到目标文件夹后再点粘贴.
    moveBtn.addEventListener('click', function () {
      if (chosen().length) submitAction('/move', true);
    });
    copyBtn.addEventListener('click', function () {
      if (chosen().length) submitAction('/copy', true);
    });
    pasteBtn.addEventListener('click', function () {
      submitAction('/paste', false);
    });
    deleteBtn.addEventListener('click', function () {
      var n = chosen().length;
      if (!n) return;
      if (!window.confirm('确定删除选中的 ' + n + ' 项?\n文件夹会连同里面所有内容一起删除, 无法恢复.')) return;
      submitAction('/delete', true);
    });

    downloadBtn.addEventListener('click', function () {
      var items = chosenFiles();
      var list = items.map(function (c) { return c.value; });
      if (!list.length) return;
      transfer({
        mode: 'download',
        label: '手机已接收',
        // zip 的实际大小要到打完才知道, 先用各文件原始大小之和当总大小.
        total: rowTotal(items),
        method: 'POST',
        url: '/download',
        body: 'batch=' + encodeURIComponent(list.join('\n')),
        contentType: 'application/x-www-form-urlencoded',
        onDone: function (xhr) {
          saveBlob(xhr.response, dispositionName(xhr, 'XLreader_files.zip'));
          setTimeout(resetProgress, 6000);
        }
      });
    });
    refresh();

    // 单个文件点名字直接下载: 也走 XHR, 带进度.
    Array.prototype.forEach.call(document.querySelectorAll('a.name'), function (link) {
      var href = link.getAttribute('href') || '';
      if (href.indexOf('/download?') !== 0) return;
      link.addEventListener('click', function (e) {
        e.preventDefault();
        var fallback = (link.textContent || '').trim() || 'download';
        transfer({
          mode: 'download',
          label: '手机已接收',
          total: rowSize(link),
          method: 'GET',
          url: href,
          onDone: function (xhr) {
            saveBlob(xhr.response, dispositionName(xhr, fallback));
            setTimeout(resetProgress, 6000);
          }
        });
      });
    });
  })();
  </script>
</body>
</html>
"""
}
