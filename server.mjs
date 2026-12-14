import { execFileSync } from 'node:child_process';
import crypto from 'node:crypto';
import fs from 'node:fs';
import http from 'node:http';
import os from 'node:os';
import path from 'node:path';

const PORT = Number(process.env.DEFAULT_APP_PORT || 3000);
const HOST = '0.0.0.0';
const ROOT = process.cwd();
const DATA_FILE = path.join(ROOT, '.tubemute-data.json');
const GITHUB_ZIP_PATH = path.join(os.tmpdir(), 'tubemute-github-2.4.6.zip');
const WP_PLUGIN_ZIP_PATH = path.join(os.tmpdir(), 'tubemute-wp-plugin.zip');
const GITHUB_REPO_FILES = [
  '.gitignore',
  '.github/workflows/build.yml',
  'README.md',
  'build.gradle',
  'settings.gradle',
  'gradle.properties',
  'app/build.gradle',
  'app/src/main/AndroidManifest.xml',
  'app/src/main/java/com/custom/reklamoid/MainActivity.kt',
  'app/src/main/java/com/custom/reklamoid/OfflineVideoDownloader.kt',
  'app/src/main/res/drawable/ic_launcher.png',
  'app/src/main/res/drawable/tv_banner.png',
  'app/src/main/res/values/strings.xml',
  'app/src/main/res/values-uk/strings.xml',
  'app/src/main/res/values-ru/strings.xml',
  'server/tubemute-access-api.php',
];
const DAY_SECONDS = 86400;

function ensureGitHubZip() {
  const existing = GITHUB_REPO_FILES.filter((rel) => fs.existsSync(path.join(ROOT, rel)));
  if (existing.length === 0) return null;
  try {
    if (fs.existsSync(GITHUB_ZIP_PATH)) {
      fs.unlinkSync(GITHUB_ZIP_PATH);
    }
    execFileSync('zip', ['-q', GITHUB_ZIP_PATH, ...existing], { cwd: ROOT });
    return GITHUB_ZIP_PATH;
  } catch {
    return null;
  }
}

function ensureWpPluginZip() {
  const srcPhp = path.join(ROOT, 'server', 'tubemute-access-api.php');
  if (!fs.existsSync(srcPhp)) return null;
  const stageDir = fs.mkdtempSync(path.join(os.tmpdir(), 'tm-wp-stage-'));
  try {
    const pluginDir = path.join(stageDir, 'tubemute-access-api');
    fs.mkdirSync(pluginDir, { recursive: true });
    fs.copyFileSync(srcPhp, path.join(pluginDir, 'tubemute-access-api.php'));
    if (fs.existsSync(WP_PLUGIN_ZIP_PATH)) {
      fs.unlinkSync(WP_PLUGIN_ZIP_PATH);
    }
    execFileSync('zip', ['-q', '-r', WP_PLUGIN_ZIP_PATH, 'tubemute-access-api'], { cwd: stageDir });
    return WP_PLUGIN_ZIP_PATH;
  } catch {
    return null;
  } finally {
    try {
      fs.rmSync(stageDir, { recursive: true, force: true });
    } catch {
      // ignore
    }
  }
}

function nowSql() {
  return new Date().toISOString().slice(0, 19).replace('T', ' ');
}

function fmtSql(ts) {
  return new Date(ts * 1000).toISOString().slice(0, 19).replace('T', ' ');
}

function parseSql(str) {
  if (!str) return 0;
  const ms = Date.parse(str.replace(' ', 'T') + 'Z');
  return Number.isNaN(ms) ? 0 : Math.floor(ms / 1000);
}

function loadState() {
  try {
    if (fs.existsSync(DATA_FILE)) {
      return JSON.parse(fs.readFileSync(DATA_FILE, 'utf8'));
    }
  } catch {
    // ignore
  }
  return {
    nextId: 1,
    settings: {
      trial_days: 7,
      reminder_days: 3,
      payment_url: 'https://uaserver.pp.ua/tubemute-pro',
    },
    users: [],
    devices: [],
  };
}

const state = loadState();

function saveState() {
  try {
    fs.writeFileSync(DATA_FILE, JSON.stringify(state, null, 2), 'utf8');
  } catch {
    // ignore ephemeral fs errors
  }
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    let raw = '';
    req.on('data', (chunk) => {
      raw += chunk;
      if (raw.length > 1024 * 1024) {
        reject(new Error('Payload too large'));
      }
    });
    req.on('end', () => {
      if (!raw) return resolve({});
      try {
        resolve(JSON.parse(raw));
      } catch {
        reject(new Error('Invalid JSON'));
      }
    });
    req.on('error', reject);
  });
}

function sendJson(res, status, data) {
  res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8' });
  res.end(JSON.stringify(data));
}

function computeStatus(user) {
  const now = Math.floor(Date.now() / 1000);
  if (user.status === 'blocked') return 'blocked';
  if (user.lifetime) return 'licensed';
  if (user.access_until && parseSql(user.access_until) > now) return 'licensed';
  if (parseSql(user.trial_until) > now) return 'trial';
  return 'expired';
}

const HTML_PAGE = `<!doctype html>
<html lang="uk">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>TubeMute v2.4.6 — APK, WordPress плагін &amp; Налаштування</title>
  <style>
    :root { color-scheme: light; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; }
    body { margin: 0; background: #f8fafc; color: #0f172a; }
    header { background: #ffffff; border-bottom: 1px solid #e2e8f0; padding: 14px 24px; display: flex; align-items: center; justify-content: space-between; gap: 16px; flex-wrap: wrap; }
    .brand { font-weight: 700; font-size: 18px; letter-spacing: -0.02em; }
    .nav { display: flex; gap: 8px; }
    .nav button { background: #f1f5f9; color: #334155; border: 0; border-radius: 8px; padding: 7px 14px; font-size: 13px; font-weight: 600; cursor: pointer; }
    .nav button.active { background: #0f172a; color: #ffffff; }
    .meta { font-size: 12px; color: #475569; }
    main { max-width: 960px; margin: 24px auto; padding: 0 20px; }
    .card { background: #ffffff; border: 1px solid #e2e8f0; border-radius: 12px; padding: 20px; margin-bottom: 20px; }
    h2 { margin: 0 0 10px; font-size: 16px; font-weight: 600; }
    p { margin: 0 0 12px; font-size: 14px; color: #475569; line-height: 1.5; }
    label { display: block; font-size: 12px; font-weight: 600; color: #334155; margin-bottom: 6px; }
    input { width: 100%; box-sizing: border-box; padding: 9px 12px; border: 1px solid #cbd5e1; border-radius: 8px; font-size: 14px; margin-bottom: 12px; }
    button.primary { background: #dc2626; color: #fff; border: 0; border-radius: 8px; padding: 9px 16px; font-size: 13px; font-weight: 600; cursor: pointer; }
    button.secondary { background: #0f172a; color: #fff; border: 0; border-radius: 8px; padding: 9px 16px; font-size: 13px; font-weight: 600; cursor: pointer; }
    button.accent { background: #2563eb; color: #fff; border: 0; border-radius: 8px; padding: 9px 16px; font-size: 13px; font-weight: 600; cursor: pointer; }
    button.outline { background: #fff; color: #0f172a; border: 1px solid #cbd5e1; border-radius: 6px; padding: 5px 10px; font-size: 12px; font-weight: 600; cursor: pointer; }
    .row { display: flex; gap: 8px; flex-wrap: wrap; align-items: center; }
    pre { background: #0f172a; color: #e2e8f0; padding: 12px; border-radius: 8px; font-size: 12px; overflow-x: auto; margin: 12px 0 0; }
    table { width: 100%; border-collapse: collapse; font-size: 13px; margin-top: 12px; }
    th, td { text-align: left; padding: 8px 6px; border-bottom: 1px solid #f1f5f9; }
    th { color: #64748b; font-weight: 600; font-size: 12px; }
    .mono { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 12px; }
    .hidden { display: none; }
  </style>
</head>
<body>
  <header>
    <div class="brand">TubeMute</div>
    <div class="nav">
      <button id="tabOverview" class="active" type="button" onclick="showTab('overview')">Збірка v2.4.6</button>
      <button id="tabSettings" type="button" onclick="showTab('settings')">Налаштування та Тест</button>
    </div>
    <div class="meta">com.custom.reklamoid &middot; v2.4.6 (code 39) &middot; plugin 2.4.6</div>
  </header>

  <main>
    <div id="viewOverview">
      <section class="card">
        <h2>Збірка TubeMute v2.4.6 (Android / Android TV + WordPress плагін)</h2>
        <p>Додано простий вхід у YouTube на телевізорі: панель-помічник на сторінці Google (автозаповнення email, зручне введення пароля без блокування клавіатурою та кнопка «Далі» для пульта) і швидка підказка для входу з телефону через QR-код (<code>youtube.com/activate</code>).</p>
        <div class="row" id="apkStatus">Перевірка файлів...</div>
      </section>
    </div>

    <div id="viewSettings" class="hidden">
      <section class="card">
        <h2>Тест доступу (/wp-json/tubemute/v1/check)</h2>
        <p>Перевірка логіки активації, тестового періоду та PRO-доступу.</p>
        <form id="checkForm">
          <label for="emailInput">Email користувача</label>
          <input id="emailInput" type="email" required placeholder="user@gmail.com" />
          <label for="deviceInput">Device UUID (мінімум 8 символів)</label>
          <input id="deviceInput" type="text" required value="tm-android-tv-demo-01" />
          <button type="submit" class="primary">Тест запиту /check</button>
        </form>
        <pre id="checkOutput">{ "status": "ready" }</pre>
      </section>

      <section class="card">
        <h2>Користувачі (локальний симулятор)</h2>
        <table>
          <thead>
            <tr><th>Email</th><th>Статус</th><th>Дії</th></tr>
          </thead>
          <tbody id="usersBody">
            <tr><td colspan="3">Поки немає користувачів.</td></tr>
          </tbody>
        </table>
      </section>
    </div>
  </main>

  <script>
    function showTab(name) {
      document.getElementById('viewOverview').classList.toggle('hidden', name !== 'overview');
      document.getElementById('viewSettings').classList.toggle('hidden', name !== 'settings');
      document.getElementById('tabOverview').classList.toggle('active', name === 'overview');
      document.getElementById('tabSettings').classList.toggle('active', name === 'settings');
    }

    async function refreshState() {
      const res = await fetch('/api/status');
      const data = await res.json();
      const apkBox = document.getElementById('apkStatus');
      const items = [];
      if (data.wpZipExists) {
        items.push('<a href="/tubemute-wp-plugin.zip" style="text-decoration:none;"><button type="button" class="accent">Завантажити tubemute-wp-plugin.zip v2.4.6 (' + data.wpZipSizeKb + ' KB)</button></a>');
      }
      if (data.zipExists) {
        items.push('<a href="/tubemute-github-2.4.6.zip" style="text-decoration:none;"><button type="button" class="primary">Завантажити tubemute-github-2.4.6.zip (' + data.zipSizeKb + ' KB)</button></a>');
      }
      if (data.apkExists) {
        items.push('<a href="/tubemute-2.4.6-debug.apk" style="text-decoration:none;"><button type="button" class="secondary">Завантажити tubemute-2.4.6-debug.apk (' + data.apkSizeKb + ' KB)</button></a>');
      }
      if (items.length) {
        apkBox.innerHTML = items.join('');
      } else {
        apkBox.textContent = 'Файли ще готуються.';
      }
      const tbody = document.getElementById('usersBody');
      if (!data.users.length) {
        tbody.innerHTML = '<tr><td colspan="3">Поки немає користувачів.</td></tr>';
        return;
      }
      tbody.innerHTML = data.users.map(u => {
        return '<tr>' +
          '<td class="mono">' + u.email + '</td>' +
          '<td>' + u.computed + '</td>' +
          '<td class="row">' +
            '<button type="button" class="outline" onclick="userAction(' + u.id + ', \\'lifetime\\')">PRO</button>' +
            '<button type="button" class="outline" onclick="userAction(' + u.id + ', \\'expire\\')">Завершити</button>' +
            '<button type="button" class="outline" onclick="userAction(' + u.id + ', \\'block\\')">Блок</button>' +
          '</td>' +
        '</tr>';
      }).join('');
    }

    async function userAction(id, action) {
      await fetch('/api/user-action', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ id, action })
      });
      refreshState();
    }

    document.getElementById('checkForm').addEventListener('submit', async (e) => {
      e.preventDefault();
      const email = document.getElementById('emailInput').value.trim();
      const device_id = document.getElementById('deviceInput').value.trim();
      const res = await fetch('/wp-json/tubemute/v1/check', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email, device_id })
      });
      const json = await res.json();
      document.getElementById('checkOutput').textContent = JSON.stringify(json, null, 2);
      refreshState();
    });

    refreshState();
  </script>
</body>
</html>`;

const server = http.createServer(async (req, res) => {
  const urlPath = (req.url || '/').split('?')[0];

  if ((req.method === 'GET' || req.method === 'HEAD') && urlPath === '/') {
    res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
    if (req.method === 'HEAD') {
      res.end();
      return;
    }
    res.end(HTML_PAGE);
    return;
  }

  if (
    (req.method === 'GET' || req.method === 'HEAD') &&
    (urlPath === '/tubemute-2.4.6-debug.apk' ||
      urlPath === '/tubemute-2.4.5-debug.apk' ||
      urlPath === '/tubemute-2.4.4-debug.apk' ||
      urlPath === '/tubemute-2.4.3-debug.apk' ||
      urlPath === '/tubemute-2.4.2-debug.apk' ||
      urlPath === '/tubemute-2.4.1-debug.apk' ||
      urlPath === '/tubemute-2.4.0-debug.apk' ||
      urlPath === '/tubemute-2.3.6-debug.apk' ||
      urlPath === '/tubemute-2.3.5-debug.apk' ||
      urlPath === '/tubemute-2.3.4-debug.apk' ||
      urlPath === '/tubemute-2.3.3-debug.apk' ||
      urlPath === '/tubemute-2.3.2-debug.apk' ||
      urlPath === '/tubemute-2.3.1-debug.apk' ||
      urlPath === '/tubemute-2.3.0-debug.apk' ||
      urlPath === '/tubemute-2.2.0-debug.apk' ||
      urlPath === '/tubemute-2.1.2-debug.apk' ||
      urlPath === '/tubemute-2.1.1-debug.apk' ||
      urlPath === '/app-debug.apk')
  ) {
    const candidates = [
      path.join(ROOT, '.build-outputs', 'app-debug.apk'),
      path.join(ROOT, 'app', 'build', 'outputs', 'apk', 'debug', 'app-debug.apk'),
    ];
    const found = candidates.find((p) => fs.existsSync(p));
    if (!found) {
      res.writeHead(404);
      res.end('APK not found');
      return;
    }
    const stat = fs.statSync(found);
    res.writeHead(200, {
      'Content-Type': 'application/vnd.android.package-archive',
      'Content-Disposition': 'attachment; filename="tubemute-2.4.6-debug.apk"',
      'Content-Length': String(stat.size),
    });
    if (req.method === 'HEAD') {
      res.end();
      return;
    }
    fs.createReadStream(found).pipe(res);
    return;
  }

  if (
    (req.method === 'GET' || req.method === 'HEAD') &&
    (urlPath === '/tubemute-github-2.4.6.zip' ||
      urlPath === '/tubemute-github-2.4.5.zip' ||
      urlPath === '/tubemute-github-2.4.4.zip' ||
      urlPath === '/tubemute-github-2.4.3.zip' ||
      urlPath === '/tubemute-github-2.4.2.zip' ||
      urlPath === '/tubemute-github-2.4.1.zip' ||
      urlPath === '/tubemute-github-2.4.0.zip' ||
      urlPath === '/tubemute-github-2.3.6.zip' ||
      urlPath === '/tubemute-github-2.3.5.zip' ||
      urlPath === '/tubemute-github-2.3.4.zip' ||
      urlPath === '/tubemute-github-2.3.3.zip' ||
      urlPath === '/tubemute-github-2.3.2.zip' ||
      urlPath === '/tubemute-github-2.3.1.zip' ||
      urlPath === '/tubemute-github-2.3.0.zip' ||
      urlPath === '/tubemute-github-2.2.0.zip' ||
      urlPath === '/tubemute-github-2.1.2.zip' ||
      urlPath === '/tubemute-github-2.1.1.zip' ||
      urlPath === '/tubemute-github-2.1.0.zip')
  ) {
    const zipFile = ensureGitHubZip();
    if (!zipFile || !fs.existsSync(zipFile)) {
      res.writeHead(500);
      res.end('Failed to build ZIP');
      return;
    }
    const stat = fs.statSync(zipFile);
    res.writeHead(200, {
      'Content-Type': 'application/zip',
      'Content-Disposition': 'attachment; filename="tubemute-github-2.4.6.zip"',
      'Content-Length': String(stat.size),
    });
    if (req.method === 'HEAD') {
      res.end();
      return;
    }
    fs.createReadStream(zipFile).pipe(res);
    return;
  }

  if ((req.method === 'GET' || req.method === 'HEAD') && urlPath === '/tubemute-wp-plugin.zip') {
    const wpZip = ensureWpPluginZip();
    if (!wpZip || !fs.existsSync(wpZip)) {
      res.writeHead(500);
      res.end('Failed to build WordPress plugin ZIP');
      return;
    }
    const stat = fs.statSync(wpZip);
    res.writeHead(200, {
      'Content-Type': 'application/zip',
      'Content-Disposition': 'attachment; filename="tubemute-wp-plugin.zip"',
      'Content-Length': String(stat.size),
    });
    if (req.method === 'HEAD') {
      res.end();
      return;
    }
    fs.createReadStream(wpZip).pipe(res);
    return;
  }

  if (req.method === 'GET' && urlPath === '/api/status') {
    const candidates = [
      path.join(ROOT, '.build-outputs', 'app-debug.apk'),
      path.join(ROOT, 'app', 'build', 'outputs', 'apk', 'debug', 'app-debug.apk'),
    ];
    const found = candidates.find((p) => fs.existsSync(p));
    const sizeKb = found ? Math.round(fs.statSync(found).size / 1024) : 0;
    const zipFile = ensureGitHubZip();
    const zipSizeKb = zipFile && fs.existsSync(zipFile) ? Math.round(fs.statSync(zipFile).size / 1024) : 0;
    const wpZip = ensureWpPluginZip();
    const wpZipSizeKb = wpZip && fs.existsSync(wpZip) ? Math.round(fs.statSync(wpZip).size / 1024) : 0;
    sendJson(res, 200, {
      apkExists: Boolean(found),
      apkSizeKb: sizeKb,
      zipExists: Boolean(zipFile),
      zipSizeKb,
      wpZipExists: Boolean(wpZip),
      wpZipSizeKb,
      users: state.users.map((u) => ({
        id: u.id,
        email: u.email,
        computed: computeStatus(u),
      })),
    });
    return;
  }

  if (req.method === 'POST' && urlPath === '/api/user-action') {
    try {
      const body = await readJsonBody(req);
      const user = state.users.find((u) => u.id === Number(body.id));
      if (!user) return sendJson(res, 404, { message: 'User not found' });
      const now = Math.floor(Date.now() / 1000);
      if (body.action === 'lifetime') {
        user.lifetime = true;
        user.status = 'active';
      } else if (body.action === 'expire') {
        user.lifetime = false;
        user.access_until = null;
        user.trial_until = fmtSql(now - 60);
        user.status = 'active';
      } else if (body.action === 'block') {
        user.status = user.status === 'blocked' ? 'active' : 'blocked';
      }
      saveState();
      sendJson(res, 200, { ok: true });
    } catch (e) {
      sendJson(res, 400, { message: e.message });
    }
    return;
  }

  if (req.method === 'POST' && (urlPath === '/wp-json/tubemute/v1/check' || urlPath === '/api/tubemute/v1/check')) {
    try {
      const body = await readJsonBody(req);
      const email = String(body.email || '').trim().toLowerCase();
      const device = String(body.device_id || '').trim();
      if (!/^[a-z0-9._%+-]+@[a-z0-9.-]+\.[a-z]{2,}$/i.test(email) || device.length < 8 || device.length > 200) {
        return sendJson(res, 400, { message: 'Enter a valid email and device identifier.' });
      }
      const now = Math.floor(Date.now() / 1000);
      let user = state.users.find((u) => u.email === email);
      if (!user) {
        user = {
          id: state.nextId++,
          email,
          created_at: nowSql(),
          trial_until: fmtSql(now + state.settings.trial_days * DAY_SECONDS),
          access_until: null,
          lifetime: false,
          status: 'active',
        };
        state.users.unshift(user);
      }
      const deviceHash = crypto.createHash('sha256').update(device).digest('hex');
      if (!state.devices.find((d) => d.user_id === user.id && d.device_hash === deviceHash)) {
        state.devices.push({ user_id: user.id, device_hash: deviceHash, first_seen: nowSql() });
      }
      saveState();

      if (user.status === 'blocked') {
        return sendJson(res, 200, { status: 'blocked', payment_url: state.settings.payment_url });
      }
      if (user.lifetime) {
        return sendJson(res, 200, { status: 'licensed', until: 'LIFETIME', payment_url: state.settings.payment_url });
      }
      const trialTs = parseSql(user.trial_until);
      const rem = trialTs - now;
      if (rem > 0) {
        const days = Math.ceil(rem / DAY_SECONDS);
        return sendJson(res, 200, {
          status: 'trial',
          days_left: days,
          trial_until: user.trial_until.slice(0, 10),
          show_reminder: days <= state.settings.reminder_days,
          payment_url: state.settings.payment_url,
        });
      }
      return sendJson(res, 200, { status: 'expired', payment_url: state.settings.payment_url });
    } catch (e) {
      sendJson(res, 400, { message: e.message });
    }
    return;
  }

  res.writeHead(404, { 'Content-Type': 'application/json' });
  res.end(JSON.stringify({ error: 'Not found' }));
});

server.listen(PORT, HOST, () => {
  console.log(`TubeMute dev server v2.4.6 listening on http://${HOST}:${PORT}`);
});
