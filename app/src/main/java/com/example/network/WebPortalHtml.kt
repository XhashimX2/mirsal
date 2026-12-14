package com.example.network

object WebPortalHtml {
    fun render(deviceName: String, port: Int): String = """
<!DOCTYPE html>
<html lang="ar" dir="rtl">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>مرسال • $deviceName</title>
<style>
  :root {
    --bg: #eef3f0;
    --panel: #ffffff;
    --header: #064e3b;
    --accent: #10b981;
    --accent-dark: #059669;
    --out: #d9fdd3;
    --in: #ffffff;
    --text: #111b21;
    --muted: #54656f;
    --border: #d5e0da;
  }
  * { box-sizing: border-box; font-family: system-ui, -apple-system, 'Segoe UI', Tahoma, sans-serif; }
  body { margin: 0; background: var(--bg); color: var(--text); height: 100vh; display: flex; flex-direction: column; }
  header {
    background: var(--header); color: #fff; padding: 12px 20px;
    display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap;
    box-shadow: 0 2px 10px rgba(0,0,0,.15);
  }
  .brand { display: flex; align-items: center; gap: 12px; }
  .dot { width: 11px; height: 11px; border-radius: 50%; background: #34d399; box-shadow: 0 0 8px #34d399; }
  .title { font-size: 18px; font-weight: 700; }
  .sub { font-size: 12px; opacity: .85; }
  .apk-btn {
    background: #10b981; color: #fff; text-decoration: none; padding: 8px 14px;
    border-radius: 10px; font-size: 13px; font-weight: 600; display: inline-flex; align-items: center; gap: 6px;
  }
  .apk-btn:hover { background: #059669; }
  main { flex: 1; max-width: 960px; width: 100%; margin: 0 auto; display: flex; flex-direction: column; overflow: hidden; padding: 12px; gap: 10px; }
  .dropzone {
    flex: 1; background: #e5ddd5; border-radius: 16px; border: 1px solid var(--border);
    overflow-y: auto; padding: 16px; display: flex; flex-direction: column; gap: 10px; position: relative;
  }
  .dropzone.dragover { outline: 3px dashed var(--accent); background: #d1fae5; }
  .msg {
    max-width: 78%; padding: 10px 14px; border-radius: 14px; box-shadow: 0 1px 2px rgba(0,0,0,.08);
    line-height: 1.5; word-break: break-word; position: relative;
  }
  .msg.pc { align-self: flex-start; background: var(--out); border-top-right-radius: 4px; }
  .msg.phone { align-self: flex-end; background: var(--in); border-top-left-radius: 4px; }
  .sender { font-size: 11px; font-weight: 700; color: var(--accent-dark); margin-bottom: 4px; }
  .meta { font-size: 11px; color: var(--muted); margin-top: 6px; display: flex; gap: 8px; justify-content: flex-end; }
  .img-preview { max-width: 280px; max-height: 260px; border-radius: 10px; display: block; margin-top: 4px; cursor: pointer; }
  .file-card {
    display: flex; align-items: center; justify-content: space-between; gap: 12px;
    background: rgba(0,0,0,.04); padding: 10px 12px; border-radius: 10px; margin-top: 4px;
  }
  .dl-link {
    background: var(--header); color: #fff; text-decoration: none; padding: 6px 12px;
    border-radius: 8px; font-size: 12px; font-weight: 600; white-space: nowrap;
  }
  .composer {
    background: var(--panel); border-radius: 16px; padding: 10px 12px; border: 1px solid var(--border);
    display: flex; align-items: center; gap: 8px; flex-wrap: wrap;
  }
  textarea {
    flex: 1; min-width: 180px; border: 1px solid var(--border); border-radius: 12px;
    padding: 10px 12px; font-size: 14px; resize: none; height: 44px; outline: none;
  }
  textarea:focus { border-color: var(--accent); }
  button, .file-btn {
    background: var(--accent); color: #fff; border: none; border-radius: 12px;
    padding: 10px 16px; font-size: 14px; font-weight: 600; cursor: pointer;
  }
  .file-btn { background: #0f766e; }
  button:hover { background: var(--accent-dark); }
  #progressWrap { display: none; width: 100%; font-size: 12px; color: var(--header); }
  progress { width: 100%; height: 8px; accent-color: var(--accent); }
  .empty { text-align: center; color: var(--muted); margin: auto; padding: 24px; background: rgba(255,255,255,.75); border-radius: 14px; }
</style>
</head>
<body>
<header>
  <div class="brand">
    <span class="dot"></span>
    <div>
      <div class="title">مرسال المحلي • $deviceName</div>
      <div class="sub">متصل محلياً عبر المنفذ $port • يدعم سحب وإفلات الملفات أو لصق الصور Ctrl+V</div>
    </div>
  </div>
  <div style="display:flex;gap:8px;flex-wrap:wrap">
    <a class="apk-btn" style="background:#0ea5e9" href="/download/Mirsal-VPN-Bypass.bat">⚡ أداة تخطي VPN (Windows)</a>
    <a class="apk-btn" href="/download/mirsal.apk">⬇ تنزيل تطبيق الأندرويد (APK)</a>
  </div>
</header>
<main>
  <div id="chat" class="dropzone">
    <div id="emptyState" class="empty">أهلاً بك في بوابة مرسال!<br>اكتب رسالة أو اسحب أي ملف أو صورة هنا لنقلها فوراً إلى هاتفك.</div>
  </div>
  <div id="progressWrap">
    <div id="progressText">جاري الرفع...</div>
    <progress id="progressBar" value="0" max="100"></progress>
  </div>
  <div class="composer">
    <label class="file-btn">
      📎 إرفاق ملف / صورة
      <input id="fileInput" type="file" multiple hidden>
    </label>
    <textarea id="msgInput" placeholder="اكتب رسالة إلى الهاتف... (Enter للإرسال)"></textarea>
    <button id="sendBtn" type="button">إرسال</button>
  </div>
</main>
<script>
  const SESSION_ID = 'pc_portal';
  const chatEl = document.getElementById('chat');
  const emptyEl = document.getElementById('emptyState');
  const msgInput = document.getElementById('msgInput');
  const sendBtn = document.getElementById('sendBtn');
  const fileInput = document.getElementById('fileInput');
  const progressWrap = document.getElementById('progressWrap');
  const progressBar = document.getElementById('progressBar');
  const progressText = document.getElementById('progressText');
  let lastId = 0;

  function fmtSize(b) {
    if (!b) return '';
    if (b < 1024) return b + ' B';
    if (b < 1048576) return (b / 1024).toFixed(1) + ' KB';
    return (b / 1048576).toFixed(2) + ' MB';
  }
  function fmtTime(ts) {
    return new Date(ts).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
  }
  function escapeHtml(s) {
    return s.replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  }
  function appendMessage(m) {
    if (emptyEl) emptyEl.style.display = 'none';
    if (document.getElementById('msg-' + m.id)) return;
    const div = document.createElement('div');
    div.id = 'msg-' + m.id;
    const fromPhone = m.sender === 'ME';
    div.className = 'msg ' + (fromPhone ? 'phone' : 'pc');
    let html = '<div class="sender">' + escapeHtml(fromPhone ? '$deviceName (الهاتف)' : (m.senderName || 'الكمبيوتر')) + '</div>';
    if (m.type === 'IMAGE') {
      html += '<a href="/api/files/' + m.id + '" target="_blank"><img class="img-preview" src="/api/files/' + m.id + '" loading="lazy"></a>';
      if (m.fileName) html += '<div style="font-size:12px;margin-top:4px">' + escapeHtml(m.fileName) + ' (' + fmtSize(m.fileSizeBytes) + ')</div>';
    } else if (m.type === 'FILE' || m.type === 'APK') {
      html += '<div class="file-card"><div><strong>' + escapeHtml(m.fileName || 'ملف') + '</strong><div style="font-size:12px;color:#54656f">' + fmtSize(m.fileSizeBytes) + '</div></div>'
           + '<a class="dl-link" href="/api/files/' + m.id + '" download>تحميل</a></div>';
    }
    if (m.textContent) {
      html += '<div style="margin-top:4px;white-space:pre-wrap">' + escapeHtml(m.textContent) + '</div>';
    }
    html += '<div class="meta">' + (m.speedLabel ? '<span>⚡ ' + escapeHtml(m.speedLabel) + '</span>' : '') + '<span>' + fmtTime(m.timestamp) + '</span></div>';
    div.innerHTML = html;
    chatEl.appendChild(div);
    chatEl.scrollTop = chatEl.scrollHeight;
  }
  async function poll() {
    try {
      const res = await fetch('/api/messages?sessionId=' + SESSION_ID + '&since=' + lastId);
      if (!res.ok) return;
      const items = await res.json();
      items.forEach(m => {
        appendMessage(m);
        if (m.id > lastId) lastId = m.id;
      });
    } catch (e) {}
  }
  async function sendText() {
    const text = msgInput.value.trim();
    if (!text) return;
    msgInput.value = '';
    await fetch('/api/messages', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ sessionId: SESSION_ID, text: text, senderName: 'متصفح الكمبيوتر' })
    });
    poll();
  }
  function uploadFile(file) {
    return new Promise((resolve) => {
      const xhr = new XMLHttpRequest();
      xhr.open('POST', '/api/upload', true);
      xhr.setRequestHeader('X-File-Name', encodeURIComponent(file.name));
      xhr.setRequestHeader('X-Mime-Type', file.type || 'application/octet-stream');
      xhr.setRequestHeader('X-Session-Id', SESSION_ID);
      xhr.setRequestHeader('X-Sender-Name', encodeURIComponent('متصفح الكمبيوتر'));
      progressWrap.style.display = 'block';
      xhr.upload.onprogress = (e) => {
        if (e.lengthComputable) {
          const pct = Math.round((e.loaded / e.total) * 100);
          progressBar.value = pct;
          progressText.textContent = 'جاري رفع ' + file.name + ' (' + pct + '%)';
        }
      };
      xhr.onload = () => { progressWrap.style.display = 'none'; poll(); resolve(); };
      xhr.onerror = () => { progressWrap.style.display = 'none'; resolve(); };
      xhr.send(file);
    });
  }
  async function uploadList(files) {
    for (const f of files) { await uploadFile(f); }
  }
  sendBtn.onclick = sendText;
  msgInput.addEventListener('keydown', (e) => {
    if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); sendText(); }
  });
  fileInput.onchange = () => { if (fileInput.files.length) uploadList(fileInput.files); fileInput.value = ''; };
  chatEl.addEventListener('dragover', (e) => { e.preventDefault(); chatEl.classList.add('dragover'); });
  chatEl.addEventListener('dragleave', () => chatEl.classList.remove('dragover'));
  chatEl.addEventListener('drop', (e) => {
    e.preventDefault(); chatEl.classList.remove('dragover');
    if (e.dataTransfer.files.length) uploadList(e.dataTransfer.files);
  });
  document.addEventListener('paste', (e) => {
    const items = e.clipboardData && e.clipboardData.items;
    if (!items) return;
    const files = [];
    for (const it of items) { if (it.kind === 'file') { const f = it.getAsFile(); if (f) files.push(f); } }
    if (files.length) uploadList(files);
  });
  poll();
  setInterval(poll, 900);
</script>
</body>
</html>
""".trimIndent()
}
