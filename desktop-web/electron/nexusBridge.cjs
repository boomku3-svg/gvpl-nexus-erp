const { spawn, execFile } = require('child_process');
const os = require('os');
const fs = require('fs');
const path = require('path');
const net = require('net');
const dgram = require('dgram');

const DEFAULT_WORKSPACE = path.join(os.homedir(), 'gvpl-nexus-workspace');
const approvedWorkspaces = new Set([path.resolve(DEFAULT_WORKSPACE)]);
const activeChildren = new Map();

const OUI_VENDOR_MAP = {
  '00:1A:79': 'Samsung TV / Electronics',
  '14:32:D1': 'Samsung Smart Device',
  'F4:7B:5E': 'Samsung Smart TV',
  '3C:BD:D8': 'LG Electronics TV',
  '64:99:5D': 'LG Smart TV',
  'A8:23:FE': 'LG Electronics',
  'AC:9B:0A': 'Sony Bravia / Audio',
  '04:5D:4B': 'Sony Electronics',
  'F0:D5:BF': 'Google / Android TV / Cast',
  '54:60:09': 'Google Chromecast / TV',
  'D4:F5:47': 'Google Nest / Cast',
  'DC:A6:32': 'Raspberry Pi',
  'B8:27:EB': 'Raspberry Pi',
  '28:6C:07': 'Xiaomi / Mi TV',
  '64:B4:73': 'Xiaomi / Redmi',
  '00:50:56': 'VMware Virtual NIC',
  '00:15:5D': 'Hyper-V Virtual NIC',
  'D8:0D:17': 'TP-Link Router / AP',
  '50:C7:BF': 'TP-Link Smart Device',
  'B0:BE:76': 'TP-Link Networking',
  'C0:25:E9': 'TP-Link Networking',
  '1C:AF:F7': 'D-Link Router',
  '2C:AB:25': 'Apple Device',
  'A4:83:E7': 'Apple Mac / iPhone',
  '38:F9:D3': 'Apple Device',
  '04:D4:C4': 'ASUS Router / PC',
  '24:4B:FE': 'ASUS Network',
  '9C:B6:D0': 'Intel / Killer Wi-Fi',
  '00:E0:4C': 'Realtek Ethernet / Wi-Fi',
  '7C:DF:A1': 'Espressif IoT',
};

function ensureDefaultWorkspace() {
  if (!fs.existsSync(DEFAULT_WORKSPACE)) {
    fs.mkdirSync(DEFAULT_WORKSPACE, { recursive: true });
  }
  approvedWorkspaces.add(path.resolve(DEFAULT_WORKSPACE));
  return path.resolve(DEFAULT_WORKSPACE);
}

function isInsideApprovedWorkspace(candidatePath) {
  ensureDefaultWorkspace();
  const resolved = path.resolve(candidatePath);
  for (const root of approvedWorkspaces) {
    const normalizedRoot = path.resolve(root);
    if (resolved === normalizedRoot || resolved.startsWith(normalizedRoot + path.sep)) {
      return true;
    }
  }
  return false;
}

function resolveWorkspaceTarget(targetPath, baseCwd) {
  const defaultRoot = ensureDefaultWorkspace();
  let base = defaultRoot;
  if (baseCwd && String(baseCwd).trim()) {
    const rawBase = String(baseCwd).trim();
    const candidateBase = path.isAbsolute(rawBase)
      ? path.resolve(rawBase)
      : path.resolve(defaultRoot, rawBase);
    if (isInsideApprovedWorkspace(candidateBase)) {
      base = candidateBase;
    }
  }
  const resolved = path.isAbsolute(targetPath || '')
    ? path.resolve(targetPath)
    : path.resolve(base, targetPath || '');
  if (!isInsideApprovedWorkspace(resolved)) {
    throw new Error(`Access blocked outside approved workspace folders: ${resolved}`);
  }
  return resolved;
}

function isBlockedCommand(command) {
  const raw = String(command || '').trim();
  if (!raw) return 'Empty command is not allowed.';
  const blockedPatterns = [
    /\brm\s+-[a-zA-Z]*r[a-zA-Z]*f?\s+\/(?:\s|$|\*)/i,
    /\bmkfs\.[a-z0-9]+/i,
    /\bformat\s+[a-z]:/i,
    /\bdd\s+if=.*of=\/dev\/(?:sd|nvme|mmcblk|hd)/i,
    /:\(\)\s*\{\s*:\|:\s*&\s*\}\s*;\s*:/,
    /\bshutdown\s+(?:-h|-r|\/s|\/r)\b/i,
  ];
  for (const rx of blockedPatterns) {
    if (rx.test(raw)) {
      return 'Destructive OS-level command blocked for safety.';
    }
  }
  return null;
}

function scrubSecrets(text, secrets = []) {
  let out = String(text || '');
  for (const s of secrets) {
    if (typeof s === 'string' && s.trim().length >= 6) {
      out = out.split(s.trim()).join('[REDACTED_SECRET]');
    }
  }
  return out
    .replace(/(ghp_[A-Za-z0-9_]{10,}|github_pat_[A-Za-z0-9_]{10,}|nvapi-[A-Za-z0-9_-]{10,}|sk-or-v1-[A-Za-z0-9_-]{10,}|sk-or-[A-Za-z0-9_-]{8,}|sk-[A-Za-z0-9_-]{16,}|AIza[0-9A-Za-z_-]{15,})/g, '[REDACTED_TOKEN]')
    .replace(/(Bearer\s+)[A-Za-z0-9._\-]{12,}/gi, '$1[REDACTED_TOKEN]');
}

const SAFE_CHILD_ENV_KEYS = [
  'PATH',
  'HOME',
  'USERPROFILE',
  'HOMEDRIVE',
  'HOMEPATH',
  'APPDATA',
  'LOCALAPPDATA',
  'TEMP',
  'TMP',
  'TMPDIR',
  'SystemRoot',
  'ComSpec',
  'PATHEXT',
  'WINDIR',
  'ProgramFiles',
  'ProgramFiles(x86)',
  'CommonProgramFiles',
  'OS',
  'PROCESSOR_ARCHITECTURE',
  'SHELL',
  'TERM',
  'LANG',
  'LC_ALL',
];

function buildSanitizedChildEnv(sourceEnv = process.env) {
  const env = { FORCE_COLOR: '0', CI: '1' };
  const src = sourceEnv && typeof sourceEnv === 'object' ? sourceEnv : {};
  for (const k of SAFE_CHILD_ENV_KEYS) {
    if (typeof src[k] === 'string' && src[k].length > 0) {
      env[k] = src[k];
    }
  }
  return env;
}

function execBinary(cmd, args, timeoutMs = 4500) {
  return new Promise((resolve) => {
    execFile(cmd, args, { timeout: timeoutMs, windowsHide: true, env: buildSanitizedChildEnv() }, (err, stdout, stderr) => {
      resolve({
        ok: !err,
        stdout: String(stdout || ''),
        stderr: String(stderr || ''),
        code: err && typeof err.code === 'number' ? err.code : err ? 1 : 0,
      });
    });
  });
}

async function probeCommandVersion(cmd, args = ['--version']) {
  const res = await execBinary(cmd, args, 2500);
  if (!res.ok && !res.stdout) return { available: false, version: '' };
  const firstLine = (res.stdout || res.stderr || '').split(/\r?\n/).find((l) => l.trim().length > 0) || 'installed';
  return { available: true, version: firstLine.trim().slice(0, 80) };
}

function getLocalNetworkInterfaces() {
  const nets = os.networkInterfaces();
  const list = [];
  for (const [name, entries] of Object.entries(nets)) {
    for (const info of entries || []) {
      if (info && info.family === 'IPv4' && !info.internal && info.address) {
        const parts = info.address.split('.');
        const subnetPrefix = parts.length === 4 ? `${parts[0]}.${parts[1]}.${parts[2]}` : '';
        list.push({
          name,
          address: info.address,
          netmask: info.netmask || '255.255.255.0',
          mac: info.mac || '',
          subnetPrefix,
        });
      }
    }
  }
  return list;
}

function lookupOuiVendor(mac) {
  if (!mac) return '';
  const clean = mac.trim().toUpperCase().replace(/-/g, ':');
  const prefix = clean.split(':').slice(0, 3).join(':');
  return OUI_VENDOR_MAP[prefix] || '';
}

function probeTcpPort(host, port, timeoutMs = 450) {
  return new Promise((resolve) => {
    const socket = new net.Socket();
    let settled = false;
    const finish = (open) => {
      if (settled) return;
      settled = true;
      try {
        socket.destroy();
      } catch {
        // ignore
      }
      resolve(open);
    };
    socket.setTimeout(timeoutMs);
    socket.once('connect', () => finish(true));
    socket.once('timeout', () => finish(false));
    socket.once('error', () => finish(false));
    socket.connect(port, host);
  });
}

async function detectDefaultGateway() {
  const platform = process.platform;
  if (platform === 'linux') {
    const res = await execBinary('ip', ['route', 'show', 'default'], 2500);
    const m = res.stdout.match(/default via (\d+\.\d+\.\d+\.\d+)/);
    if (m) return m[1];
  } else if (platform === 'win32') {
    const res = await execBinary('route', ['print', '0.0.0.0'], 2500);
    const m = res.stdout.match(/0\.0\.0\.0\s+0\.0\.0\.0\s+(\d+\.\d+\.\d+\.\d+)/);
    if (m) return m[1];
  } else if (platform === 'darwin') {
    const res = await execBinary('route', ['-n', 'get', 'default'], 2500);
    const m = res.stdout.match(/gateway:\s*(\d+\.\d+\.\d+\.\d+)/);
    if (m) return m[1];
  }
  const nets = getLocalNetworkInterfaces();
  return nets[0]?.subnetPrefix ? `${nets[0].subnetPrefix}.1` : '';
}

async function readArpTable() {
  const entries = new Map();
  if (process.platform === 'linux') {
    const ipRes = await execBinary('ip', ['neigh', 'show'], 3000);
    for (const line of ipRes.stdout.split(/\r?\n/)) {
      const m = line.match(/^(\d+\.\d+\.\d+\.\d+)\s+.*lladdr\s+([0-9a-fA-F:]{17})\s+(\S+)/);
      if (m) {
        entries.set(m[1], { ip: m[1], mac: m[2].toUpperCase(), state: m[3] });
      }
    }
  }
  if (entries.size === 0) {
    const arpRes = await execBinary('arp', ['-a'], 3000);
    for (const line of arpRes.stdout.split(/\r?\n/)) {
      const mWin = line.match(/^\s*(\d+\.\d+\.\d+\.\d+)\s+([0-9a-fA-F:-]{17})\s+(\S+)/);
      const mUnix = line.match(/\((\d+\.\d+\.\d+\.\d+)\)\s+at\s+([0-9a-fA-F:]{11,17})/);
      if (mWin) {
        const mac = mWin[2].replace(/-/g, ':').toUpperCase();
        if (mac !== 'FF:FF:FF:FF:FF:FF') {
          entries.set(mWin[1], { ip: mWin[1], mac, state: mWin[3] });
        }
      } else if (mUnix && mUnix[2] !== '(incomplete)') {
        entries.set(mUnix[1], { ip: mUnix[1], mac: mUnix[2].toUpperCase(), state: 'REACHABLE' });
      }
    }
  }
  return entries;
}

async function pingSweepSubnet(subnetPrefix) {
  if (!subnetPrefix) return;
  const targets = [];
  for (let i = 1; i <= 254; i++) {
    targets.push(`${subnetPrefix}.${i}`);
  }
  const concurrency = 40;
  let idx = 0;
  const worker = async () => {
    while (idx < targets.length) {
      const ip = targets[idx++];
      if (process.platform === 'win32') {
        await execBinary('ping', ['-n', '1', '-w', '250', ip], 450);
      } else if (process.platform === 'darwin') {
        await execBinary('ping', ['-c', '1', '-W', '250', ip], 450);
      } else {
        await execBinary('ping', ['-c', '1', '-W', '1', ip], 450);
      }
    }
  };
  await Promise.all(Array.from({ length: concurrency }, () => worker()));
}

async function runLanScan({ activeSweep = true } = {}) {
  const ifaces = getLocalNetworkInterfaces();
  const primary = ifaces[0] || null;
  const gatewayIp = await detectDefaultGateway();
  if (activeSweep && primary?.subnetPrefix) {
    await pingSweepSubnet(primary.subnetPrefix);
  }
  const arpMap = await readArpTable();
  const devices = [];
  const candidateIps = Array.from(arpMap.keys()).slice(0, 80);

  await Promise.all(
    candidateIps.map(async (ip) => {
      const arp = arpMap.get(ip);
      const [p8008, p8009, p8080, p5555, p8001, p80] = await Promise.all([
        probeTcpPort(ip, 8008, 280),
        probeTcpPort(ip, 8009, 280),
        probeTcpPort(ip, 8080, 280),
        probeTcpPort(ip, 5555, 280),
        probeTcpPort(ip, 8001, 280),
        probeTcpPort(ip, 80, 250),
      ]);
      const openPorts = [
        p8008 ? 8008 : 0,
        p8009 ? 8009 : 0,
        p8080 ? 8080 : 0,
        p5555 ? 5555 : 0,
        p8001 ? 8001 : 0,
        p80 ? 80 : 0,
      ].filter((p) => p > 0);
      const vendor = lookupOuiVendor(arp?.mac || '');
      const isRouter = ip === gatewayIp;
      const isSmartTv =
        p8008 ||
        p8009 ||
        p8001 ||
        p5555 ||
        /TV|Bravia|Chromecast|Samsung|LG/i.test(vendor);
      const role = isRouter ? 'ROUTER' : isSmartTv ? 'SMART_TV' : ip === primary?.address ? 'THIS_PC' : 'DEVICE';
      devices.push({
        ip,
        mac: arp?.mac || '',
        vendorHint: vendor || (isRouter ? 'Network Gateway Router' : 'LAN Host'),
        role,
        openPorts,
        isReachable: true,
        supportsDial: p8008 || p8080,
        supportsAdb: p5555,
      });
    })
  );

  devices.sort((a, b) => {
    const score = (d) => (d.role === 'ROUTER' ? 0 : d.role === 'SMART_TV' ? 1 : 2);
    return score(a) - score(b) || a.ip.localeCompare(b.ip, undefined, { numeric: true });
  });

  return {
    ok: true,
    localIp: primary?.address || '',
    subnet: primary?.subnetPrefix ? `${primary.subnetPrefix}.0/24` : '',
    gatewayIp,
    routerAdminUrl: gatewayIp ? `http://${gatewayIp}` : '',
    interfaces: ifaces,
    devices,
    scannedAt: new Date().toISOString(),
  };
}

function sendSsdpSearch(st = 'urn:dial-multiscreen-org:service:dial:1', listenMs = 1900) {
  return new Promise((resolve) => {
    const found = new Map();
    const socket = dgram.createSocket({ type: 'udp4', reuseAddr: true });
    const msg = Buffer.from(
      [
        'M-SEARCH * HTTP/1.1',
        'HOST: 239.255.255.250:1900',
        'MAN: "ssdp:discover"',
        'MX: 2',
        `ST: ${st}`,
        '',
        '',
      ].join('\r\n')
    );

    const done = () => {
      try {
        socket.close();
      } catch {
        // ignore
      }
      resolve(Array.from(found.values()));
    };

    const timer = setTimeout(done, listenMs);
    socket.on('error', () => {
      clearTimeout(timer);
      done();
    });
    socket.on('message', (buf, rinfo) => {
      const text = buf.toString('utf8');
      const locMatch = text.match(/LOCATION:\s*(https?:\/\/[^\r\n]+)/i);
      const serverMatch = text.match(/SERVER:\s*([^\r\n]+)/i);
      const usnMatch = text.match(/USN:\s*([^\r\n]+)/i);
      const loc = locMatch ? locMatch[1].trim() : '';
      const key = `${rinfo.address}|${loc}`;
      if (!found.has(key)) {
        found.set(key, {
          ip: rinfo.address,
          locationUrl: loc,
          server: serverMatch ? serverMatch[1].trim() : '',
          usn: usnMatch ? usnMatch[1].trim() : '',
        });
      }
    });
    socket.bind(() => {
      try {
        socket.setBroadcast(true);
        socket.send(msg, 0, msg.length, 1900, '239.255.255.250');
      } catch {
        clearTimeout(timer);
        done();
      }
    });
  });
}

function parseXmlTag(xml, tag) {
  const rx = new RegExp(`<${tag}[^>]*>([\\s\\S]*?)<\\/${tag}>`, 'i');
  const m = String(xml || '').match(rx);
  return m ? m[1].replace(/<[^>]+>/g, '').trim() : '';
}

async function probeDialLocation(ip, locationUrl) {
  const candidateUrls = [
    locationUrl,
    `http://${ip}:8008/ssdp/device-desc.xml`,
    `http://${ip}:8080/ws/app/`,
  ].filter(Boolean);

  for (const url of candidateUrls) {
    try {
      const controller = new AbortController();
      const t = setTimeout(() => controller.abort(), 1800);
      const res = await fetch(url, { signal: controller.signal });
      clearTimeout(t);
      const appUrlHeader = res.headers.get('Application-URL') || res.headers.get('application-url') || '';
      const body = await res.text().catch(() => '');
      const friendlyName = parseXmlTag(body, 'friendlyName');
      const manufacturer = parseXmlTag(body, 'manufacturer');
      const modelName = parseXmlTag(body, 'modelName');
      const baseAppUrl = appUrlHeader
        ? appUrlHeader.replace(/\/+$/, '')
        : url.includes(':8008')
          ? `http://${ip}:8008/apps`
          : `http://${ip}:8080/apps`;

      let youtubeStatus = 'UNKNOWN';
      try {
        const ytCtrl = new AbortController();
        const ytTimer = setTimeout(() => ytCtrl.abort(), 1400);
        const ytRes = await fetch(`${baseAppUrl}/YouTube`, { signal: ytCtrl.signal });
        clearTimeout(ytTimer);
        if (ytRes.ok) {
          const ytXml = await ytRes.text().catch(() => '');
          youtubeStatus = parseXmlTag(ytXml, 'state') || 'AVAILABLE';
        }
      } catch {
        // ignore
      }

      if (friendlyName || manufacturer || appUrlHeader || youtubeStatus !== 'UNKNOWN') {
        return {
          ip,
          friendlyName: friendlyName || `Smart TV (${ip})`,
          manufacturer: manufacturer || 'Smart TV',
          modelName: modelName || '',
          applicationUrl: baseAppUrl,
          youtubeStatus,
          supportsDial: true,
        };
      }
    } catch {
      // try next candidate
    }
  }
  return null;
}

async function discoverSmartTvs() {
  const ifaces = getLocalNetworkInterfaces();
  const primary = ifaces[0] || null;
  const gatewayIp = await detectDefaultGateway();

  const [dialHits, allHits, arpMap] = await Promise.all([
    sendSsdpSearch('urn:dial-multiscreen-org:service:dial:1', 1800),
    sendSsdpSearch('ssdp:all', 1600),
    readArpTable(),
  ]);

  const byIp = new Map();
  for (const h of [...dialHits, ...allHits]) {
    if (h.ip && !byIp.has(h.ip)) {
      byIp.set(h.ip, h.locationUrl || '');
    }
  }

  for (const ip of arpMap.keys()) {
    if (!byIp.has(ip)) {
      const [p8008, p8080, p5555] = await Promise.all([
        probeTcpPort(ip, 8008, 250),
        probeTcpPort(ip, 8080, 250),
        probeTcpPort(ip, 5555, 250),
      ]);
      if (p8008 || p8080 || p5555) {
        byIp.set(ip, p8008 ? `http://${ip}:8008/ssdp/device-desc.xml` : '');
      }
    }
  }

  const tvs = [];
  await Promise.all(
    Array.from(byIp.entries()).map(async ([ip, loc]) => {
      const dial = await probeDialLocation(ip, loc);
      const hasAdb = await probeTcpPort(ip, 5555, 260);
      if (dial || hasAdb) {
        tvs.push({
          ip,
          friendlyName: dial?.friendlyName || `Android / Smart TV (${ip})`,
          manufacturer: dial?.manufacturer || lookupOuiVendor(arpMap.get(ip)?.mac || '') || 'Smart TV',
          modelName: dial?.modelName || '',
          applicationUrl: dial?.applicationUrl || `http://${ip}:8008/apps`,
          youtubeStatus: dial?.youtubeStatus || (hasAdb ? 'ADB_READY' : 'UNKNOWN'),
          supportsDial: Boolean(dial?.supportsDial),
          supportsAdb: hasAdb,
        });
      }
    })
  );

  const probableCauses = [];
  if (!primary) {
    probableCauses.push('This computer has no active Wi-Fi or Ethernet IPv4 connection.');
  } else if (tvs.length === 0) {
    if (dialHits.length === 0 && allHits.length === 0) {
      probableCauses.push('Zero SSDP multicast packets responded — TV may be on a different Wi-Fi band/guest SSID, or router AP Isolation is enabled, or OS firewall blocked UDP port 1900.');
    }
    probableCauses.push('TV network standby / Quick Start / DIAL screen casting may be turned off inside TV Settings.');
    probableCauses.push('If it is a Roku/Samsung/LG TV, enable Mobile Device / Network Remote Control in TV Settings.');
  }

  const troubleshootingSteps = [
    'Confirm your TV and this device are connected to the exact same Wi-Fi network name (not a Guest SSID).',
    'Disable AP / Client Isolation in your Wi-Fi router settings if both devices are on the same SSID but still invisible.',
    'On Android TV / Google TV: enable Chromecast built-in or Networked Standby; on Samsung/LG: allow Mobile TV On / DIAL.',
    'Optional ADB fallback for Android TV: enable USB/Network Debugging on TV and run adb connect <TV_IP>:5555.',
  ];

  return {
    ok: true,
    wifiConnected: Boolean(primary),
    localIp: primary?.address || '',
    subnet: primary?.subnetPrefix ? `${primary.subnetPrefix}.0/24` : '',
    gatewayIp,
    ssdpPacketCount: dialHits.length + allHits.length,
    tvs,
    probableCauses,
    troubleshootingSteps,
  };
}

async function openYoutubeOnTv({ targetIp, applicationUrl, videoQuery, videoId } = {}) {
  let tv = null;
  let report = null;

  if (targetIp || applicationUrl) {
    let parsedHost = '';
    if (applicationUrl) {
      try {
        parsedHost = new URL(applicationUrl).hostname;
      } catch {
        parsedHost = '';
      }
    }
    const ip = targetIp || parsedHost;
    if (!ip) {
      return { ok: false, error: 'Invalid Smart TV IP or DIAL URL.' };
    }
    tv = await probeDialLocation(ip, applicationUrl ? `${applicationUrl.replace(/\/apps\/?$/, '')}/ssdp/device-desc.xml` : '');
    if (!tv) {
      tv = {
        ip,
        friendlyName: `TV (${ip})`,
        applicationUrl: (applicationUrl || `http://${ip}:8008/apps`).replace(/\/+$/, ''),
        supportsDial: true,
        supportsAdb: await probeTcpPort(ip, 5555, 400),
      };
    }
  } else {
    report = await discoverSmartTvs();
    tv = report.tvs[0] || null;
  }

  if (!tv) {
    return {
      ok: false,
      error: 'No reachable Smart TV found on the current Wi-Fi network.',
      report: report || (await discoverSmartTvs()),
    };
  }

  const launchQuery = videoId
    ? `v=${encodeURIComponent(videoId)}`
    : videoQuery
      ? `pairingCode=${encodeURIComponent(videoQuery)}`
      : '';
  const dialEndpoints = Array.from(
    new Set([
      tv.applicationUrl ? `${tv.applicationUrl.replace(/\/+$/, '')}/YouTube` : '',
      `http://${tv.ip}:8008/apps/YouTube`,
      `http://${tv.ip}:8080/ws/app/YouTube`,
    ].filter(Boolean))
  );

  for (const endpoint of dialEndpoints) {
    const bodies = launchQuery ? [launchQuery, ''] : [''];
    for (const payloadBody of bodies) {
      try {
        const ctrl = new AbortController();
        const timer = setTimeout(() => ctrl.abort(), 3500);
        const res = await fetch(endpoint, {
          method: 'POST',
          headers: { 'Content-Type': 'text/plain; charset=utf-8' },
          body: payloadBody,
          signal: ctrl.signal,
        });
        clearTimeout(timer);
        if (res.ok || res.status === 201 || res.status === 204) {
          return {
            ok: true,
            methodUsed: `DIAL (${endpoint})`,
            tv,
            message: `YouTube launch signal accepted by ${tv.friendlyName} (${tv.ip}).`,
          };
        }
      } catch {
        // try next payload/endpoint
      }
    }
  }

  // Fallback to ADB if available and port 5555 is open
  const adbCheck = await probeCommandVersion('adb', ['version']);
  if (adbCheck.available && (tv.supportsAdb || (await probeTcpPort(tv.ip, 5555, 500)))) {
    await execBinary('adb', ['connect', `${tv.ip}:5555`], 3500);
    const ytUrl = videoId
      ? `https://www.youtube.com/watch?v=${encodeURIComponent(videoId)}`
      : videoQuery
        ? `https://www.youtube.com/results?search_query=${encodeURIComponent(videoQuery)}`
        : 'https://www.youtube.com';
    const adbRes = await execBinary(
      'adb',
      ['-s', `${tv.ip}:5555`, 'shell', 'am', 'start', '-a', 'android.intent.action.VIEW', '-d', ytUrl],
      4500
    );
    if (adbRes.ok) {
      return {
        ok: true,
        methodUsed: 'ADB Network Bridge',
        tv,
        message: `YouTube opened on ${tv.friendlyName} (${tv.ip}) via ADB.`,
      };
    }
  }

  return {
    ok: false,
    error: `Found ${tv.friendlyName} (${tv.ip}), but DIAL launch and ADB fallback did not succeed.`,
    tv,
    report: report || (await discoverSmartTvs()),
  };
}

async function runOnlineSearch(query, source = 'ALL') {
  const clean = String(query || '').trim();
  if (!clean) return { ok: false, results: [], error: 'Search query is empty.' };
  const results = [];
  const tasks = [];

  if (source === 'ALL' || source === 'WEB') {
    tasks.push(
      fetch(`https://api.duckduckgo.com/?q=${encodeURIComponent(clean)}&format=json&no_html=1&skip_disambig=1`, {
        headers: { 'User-Agent': 'GVPL-Nexus-Agent/1.0' },
      })
        .then((r) => (r.ok ? r.json() : null))
        .then((data) => {
          if (data?.AbstractText) {
            results.push({
              source: 'WEB_INSTANT',
              title: data.Heading || clean,
              url: data.AbstractURL || `https://duckduckgo.com/?q=${encodeURIComponent(clean)}`,
              snippet: String(data.AbstractText).slice(0, 420),
            });
          }
          const topics = Array.isArray(data?.RelatedTopics) ? data.RelatedTopics : [];
          for (const t of topics.slice(0, 4)) {
            if (t?.Text && t?.FirstURL) {
              results.push({
                source: 'WEB_RELATED',
                title: String(t.Text).split(' - ')[0].slice(0, 100),
                url: t.FirstURL,
                snippet: String(t.Text).slice(0, 280),
              });
            }
          }
        })
        .catch(() => {})
    );
  }

  if (source === 'ALL' || source === 'GITHUB') {
    tasks.push(
      fetch(`https://api.github.com/search/repositories?q=${encodeURIComponent(clean)}&per_page=4`, {
        headers: { Accept: 'application/vnd.github+json', 'User-Agent': 'GVPL-Nexus-Agent/1.0' },
      })
        .then((r) => (r.ok ? r.json() : null))
        .then((data) => {
          for (const item of (data?.items || []).slice(0, 4)) {
            results.push({
              source: 'GITHUB_REPO',
              title: item.full_name,
              url: item.html_url,
              snippet: `${item.description || 'Repository'} | Stars: ${item.stargazers_count || 0} | Lang: ${item.language || '-'}`,
            });
          }
        })
        .catch(() => {})
    );
  }

  if (source === 'ALL' || source === 'NPM') {
    tasks.push(
      fetch(`https://registry.npmjs.org/-/v1/search?text=${encodeURIComponent(clean)}&size=3`)
        .then((r) => (r.ok ? r.json() : null))
        .then((data) => {
          for (const obj of (data?.objects || []).slice(0, 3)) {
            const p = obj.package;
            if (p?.name) {
              results.push({
                source: 'NPM',
                title: `${p.name}@${p.version || 'latest'}`,
                url: p.links?.npm || `https://www.npmjs.com/package/${p.name}`,
                snippet: String(p.description || 'npm package').slice(0, 240),
              });
            }
          }
        })
        .catch(() => {})
    );
  }

  if (source === 'ALL' || source === 'STACKOVERFLOW') {
    tasks.push(
      fetch(`https://api.stackexchange.com/2.3/search/advanced?order=desc&sort=relevance&q=${encodeURIComponent(clean)}&site=stackoverflow&pagesize=3`)
        .then((r) => (r.ok ? r.json() : null))
        .then((data) => {
          for (const q of (data?.items || []).slice(0, 3)) {
            results.push({
              source: 'STACKOVERFLOW',
              title: q.title,
              url: q.link,
              snippet: `Score: ${q.score || 0} | Answers: ${q.answer_count || 0} | Answered: ${Boolean(q.is_answered)}`,
            });
          }
        })
        .catch(() => {})
    );
  }

  await Promise.all(tasks);
  return { ok: true, query: clean, results };
}

async function handleOsAction(payload, shell) {
  const kind = String(payload?.kind || '').toUpperCase();
  const target = String(payload?.target || '').trim();
  const param = String(payload?.param || '').trim();

  if (kind === 'OPEN_CALL') {
    const cleanPhone = target.replace(/[^0-9+*#]/g, '');
    if (!cleanPhone) return { ok: false, error: 'Valid phone number is required.' };
    await shell.openExternal(`tel:${cleanPhone}`);
    return { ok: true, message: `Opened system dialer for ${cleanPhone}.` };
  }

  if (kind === 'OPEN_APP') {
    const key = target.toLowerCase();
    const webFallbacks = {
      youtube: 'https://www.youtube.com',
      whatsapp: 'https://web.whatsapp.com',
      github: 'https://github.com',
      gmail: 'https://mail.google.com',
      chatgpt: 'https://chatgpt.com',
      claude: 'https://claude.ai',
    };
    if (/^https?:\/\//i.test(target)) {
      await shell.openExternal(target);
      return { ok: true, message: `Opened ${target} in default browser.` };
    }
    const platform = process.platform;
    let launched = false;
    if (platform === 'win32') {
      const winAliases = {
        chrome: 'chrome',
        edge: 'msedge',
        vscode: 'code',
        code: 'code',
        terminal: 'wt',
        notepad: 'notepad',
        calculator: 'calc',
        whatsapp: 'whatsapp:',
      };
      const exe = winAliases[key] || target.replace(/[^a-zA-Z0-9 ._-]/g, '');
      if (exe.endsWith(':')) {
        await shell.openExternal(exe).catch(() => {});
        launched = true;
      } else {
        const res = await execBinary('cmd', ['/c', 'start', '', exe], 2500);
        launched = res.ok;
        if (!launched && (key === 'terminal' || key === 'wt')) {
          const fallbackRes = await execBinary('cmd', ['/c', 'start', '', 'cmd'], 2500);
          launched = fallbackRes.ok;
        }
      }
    } else if (platform === 'darwin') {
      const macAliases = {
        chrome: 'Google Chrome',
        vscode: 'Visual Studio Code',
        code: 'Visual Studio Code',
        terminal: 'Terminal',
        whatsapp: 'WhatsApp',
        safari: 'Safari',
      };
      const appName = macAliases[key] || target;
      const res = await execBinary('open', ['-a', appName], 2500);
      launched = res.ok;
    } else {
      const linuxAliases = {
        chrome: 'google-chrome',
        vscode: 'code',
        code: 'code',
        terminal: 'x-terminal-emulator',
        firefox: 'firefox',
      };
      const bin = linuxAliases[key] || target.replace(/[^a-zA-Z0-9._-]/g, '');
      const res = await execBinary('which', [bin], 2000);
      if (res.ok) {
        spawn(bin, [], { detached: true, stdio: 'ignore' }).unref();
        launched = true;
      }
    }
    if (launched) {
      return { ok: true, message: `Launched ${target}.` };
    }
    if (webFallbacks[key]) {
      await shell.openExternal(webFallbacks[key]);
      return { ok: true, message: `${target} desktop app not found; opened ${webFallbacks[key]} in browser.` };
    }
    return { ok: false, error: `Could not launch ${target} natively on ${platform}.` };
  }

  if (kind === 'WIFI_HOTSPOT_STATUS') {
    if (process.platform === 'win32') {
      const r = await execBinary('netsh', ['wlan', 'show', 'interfaces'], 3000);
      return { ok: r.ok, output: r.stdout || r.stderr };
    }
    if (process.platform === 'linux') {
      const r = await execBinary('nmcli', ['device', 'status'], 3000);
      return { ok: r.ok, output: r.stdout || r.stderr };
    }
    const r = await execBinary('ifconfig', [], 3000);
    return { ok: r.ok, output: r.stdout.slice(0, 2000) || r.stderr };
  }

  if (kind === 'WIFI_CONTROL') {
    const mode = target.toUpperCase();
    if (process.platform === 'linux') {
      if (mode === 'WIFI_ON' || mode === 'WIFI_OFF') {
        const res = await execBinary('nmcli', ['radio', 'wifi', mode === 'WIFI_ON' ? 'on' : 'off'], 5000);
        return { ok: res.ok, message: res.stdout || res.stderr || `Wi-Fi switched ${mode === 'WIFI_ON' ? 'ON' : 'OFF'}` };
      }
      if (mode === 'HOTSPOT_SET' && param) {
        const res = await execBinary('nmcli', ['device', 'wifi', 'hotspot', 'ssid', 'GVPL-Hotspot', 'password', param], 8000);
        return { ok: res.ok, message: res.stdout || res.stderr || 'Hotspot updated via nmcli.' };
      }
    } else if (process.platform === 'win32') {
      if (mode === 'WIFI_ON' || mode === 'WIFI_OFF') {
        const state = mode === 'WIFI_ON' ? 'enabled' : 'disabled';
        const res = await execBinary('netsh', ['interface', 'set', 'interface', 'Wi-Fi', state], 5000);
        if (!res.ok) {
          await shell.openExternal('ms-settings:network-wifi').catch(() => {});
          return { ok: false, error: 'Windows requires Administrator elevation for silent toggle; opened Windows Wi-Fi Settings instead.' };
        }
        return { ok: true, message: `Wi-Fi adapter ${state}.` };
      }
      if (mode === 'HOTSPOT_SET') {
        await shell.openExternal('ms-settings:network-mobilehotspot').catch(() => {});
        return { ok: true, message: 'Opened Windows Mobile Hotspot settings so you can apply the new passphrase securely.' };
      }
    }
    return { ok: false, error: `Use OS Settings for ${mode} on ${process.platform}.` };
  }

  return { ok: false, error: `Unsupported OS action kind: ${kind}` };
}

async function confirmFileWriteWithDialog({ dialog, win, filePath, byteLength }) {
  if (!dialog || typeof dialog.showMessageBox !== 'function') return false;
  const opts = {
    type: 'warning',
    buttons: ['Cancel', 'Allow Write'],
    defaultId: 0,
    cancelId: 0,
    noLink: true,
    title: 'Confirm Local File Write — GVPL Nexus ERP',
    message: 'Allow desktop bridge to write this file?',
    detail: `File Path:\n${filePath}\n\nPayload Size: ${byteLength} bytes`,
  };
  const res = win && !win.isDestroyed?.()
    ? await dialog.showMessageBox(win, opts)
    : await dialog.showMessageBox(opts);
  return Boolean(res && res.response === 1);
}

async function confirmCommandExecWithDialog({ dialog, win, command, cwd }) {
  if (!dialog || typeof dialog.showMessageBox !== 'function') return false;
  const opts = {
    type: 'warning',
    buttons: ['Cancel', 'Run Command'],
    defaultId: 0,
    cancelId: 0,
    noLink: true,
    title: 'Confirm Shell Command — GVPL Nexus ERP',
    message: 'Allow desktop bridge to execute this shell command?',
    detail: `Command:\n${command}\n\nWorking Directory:\n${cwd}`,
  };
  const res = win && !win.isDestroyed?.()
    ? await dialog.showMessageBox(win, opts)
    : await dialog.showMessageBox(opts);
  return Boolean(res && res.response === 1);
}

function createSafeStorageHandlers({ safeStorage, vaultFilePath }) {
  const isEncryptionReady = () =>
    Boolean(safeStorage && typeof safeStorage.isEncryptionAvailable === 'function' && safeStorage.isEncryptionAvailable());

  const readVault = () => {
    try {
      if (!fs.existsSync(vaultFilePath)) return {};
      const parsed = JSON.parse(fs.readFileSync(vaultFilePath, 'utf8'));
      return parsed && typeof parsed === 'object' ? parsed : {};
    } catch {
      return {};
    }
  };

  const writeVault = (data) => {
    fs.mkdirSync(path.dirname(vaultFilePath), { recursive: true });
    fs.writeFileSync(vaultFilePath, JSON.stringify(data), { encoding: 'utf8', mode: 0o600 });
  };

  return {
    isAvailable: () => isEncryptionReady(),
    getItem: (key) => {
      if (!isEncryptionReady() || typeof key !== 'string' || !key) return '';
      const vault = readVault();
      const b64 = vault[key];
      if (typeof b64 !== 'string' || !b64) return '';
      try {
        return safeStorage.decryptString(Buffer.from(b64, 'base64'));
      } catch {
        return '';
      }
    },
    setItem: (key, value) => {
      if (!isEncryptionReady() || typeof key !== 'string' || !key) return false;
      const vault = readVault();
      const text = String(value ?? '');
      if (!text) {
        if (Object.prototype.hasOwnProperty.call(vault, key)) {
          delete vault[key];
          writeVault(vault);
        }
        return true;
      }
      try {
        const encrypted = safeStorage.encryptString(text);
        vault[key] = Buffer.from(encrypted).toString('base64');
        writeVault(vault);
        return true;
      } catch {
        return false;
      }
    },
    removeItem: (key) => {
      if (typeof key !== 'string' || !key) return false;
      const vault = readVault();
      if (Object.prototype.hasOwnProperty.call(vault, key)) {
        delete vault[key];
        writeVault(vault);
      }
      return true;
    },
  };
}

function registerNexusBridge({ ipcMain, dialog, shell, safeStorage, app, getMainWindow, isTrustedIpcSender }) {
  ensureDefaultWorkspace();

  const isTrustedEvent = (event) => {
    if (typeof isTrustedIpcSender === 'function' && !isTrustedIpcSender(event)) {
      return false;
    }
    const win = getMainWindow?.();
    if (win && !win.isDestroyed?.() && event?.sender && event.sender !== win.webContents) {
      return false;
    }
    const senderUrl = String(event?.senderFrame?.url || event?.sender?.getURL?.() || '').trim();
    if (!senderUrl) return false;
    try {
      const u = new URL(senderUrl);
      return u.protocol === 'http:' && (u.hostname === 'localhost' || u.hostname === '127.0.0.1');
    } catch {
      return false;
    }
  };

  const userDataDir = app && typeof app.getPath === 'function' ? app.getPath('userData') : ensureDefaultWorkspace();
  const vaultHandlers = createSafeStorageHandlers({
    safeStorage,
    vaultFilePath: path.join(userDataDir, 'gvpl-secure-vault.json'),
  });

  ipcMain.on('gvpl:secure-available', (event) => {
    if (!isTrustedEvent(event)) {
      event.returnValue = false;
      return;
    }
    event.returnValue = vaultHandlers.isAvailable();
  });
  ipcMain.on('gvpl:secure-get', (event, key) => {
    if (!isTrustedEvent(event)) {
      event.returnValue = '';
      return;
    }
    event.returnValue = vaultHandlers.getItem(key);
  });
  ipcMain.on('gvpl:secure-set', (event, params) => {
    if (!isTrustedEvent(event)) {
      event.returnValue = false;
      return;
    }
    event.returnValue = vaultHandlers.setItem(params?.key, params?.value);
  });
  ipcMain.on('gvpl:secure-remove', (event, key) => {
    if (!isTrustedEvent(event)) {
      event.returnValue = false;
      return;
    }
    event.returnValue = vaultHandlers.removeItem(key);
  });

  ipcMain.handle('gvpl:nexus-workspace-info', async (event) => {
    if (!isTrustedEvent(event)) return { ok: false, error: 'Untrusted IPC sender.' };
    const [git, node, npm, python, adb] = await Promise.all([
      probeCommandVersion('git'),
      probeCommandVersion('node'),
      probeCommandVersion('npm'),
      probeCommandVersion(process.platform === 'win32' ? 'python' : 'python3'),
      probeCommandVersion('adb', ['version']),
    ]);
    return {
      ok: true,
      defaultWorkspace: ensureDefaultWorkspace(),
      approvedWorkspaces: Array.from(approvedWorkspaces),
      platform: process.platform,
      arch: process.arch,
      interfaces: getLocalNetworkInterfaces(),
      tools: { git, node, npm, python, adb },
    };
  });

  ipcMain.handle('gvpl:nexus-pick-folder', async (event) => {
    if (!isTrustedEvent(event)) return { ok: false, error: 'Untrusted IPC sender.' };
    const win = getMainWindow?.();
    const res = await dialog.showOpenDialog(win || undefined, {
      title: 'Select Approved Project / Repo Workspace',
      defaultPath: ensureDefaultWorkspace(),
      properties: ['openDirectory', 'createDirectory'],
    });
    if (res.canceled || !res.filePaths || res.filePaths.length === 0) {
      return { ok: false, canceled: true };
    }
    const chosen = path.resolve(res.filePaths[0]);
    approvedWorkspaces.add(chosen);
    return { ok: true, path: chosen };
  });

  ipcMain.handle('gvpl:nexus-fs-list', async (event, params) => {
    if (!isTrustedEvent(event)) return { ok: false, error: 'Untrusted IPC sender.' };
    try {
      const dir = resolveWorkspaceTarget(params?.path || '.', params?.cwd);
      const entries = fs.readdirSync(dir, { withFileTypes: true })
        .filter((e) => !['node_modules', '.git', '.gradle', 'dist', 'build'].includes(e.name))
        .slice(0, 120)
        .map((e) => ({
          name: e.name,
          isDir: e.isDirectory(),
          path: path.join(dir, e.name),
        }));
      return { ok: true, cwd: dir, entries };
    } catch (err) {
      return { ok: false, error: err instanceof Error ? err.message : 'Failed to list directory' };
    }
  });

  ipcMain.handle('gvpl:nexus-fs-read', async (event, params) => {
    if (!isTrustedEvent(event)) return { ok: false, error: 'Untrusted IPC sender.' };
    try {
      const file = resolveWorkspaceTarget(params?.path, params?.cwd);
      const stat = fs.statSync(file);
      if (stat.size > 262144) {
        return { ok: false, error: `File too large (${stat.size} bytes). Max preview 256 KB.` };
      }
      const content = fs.readFileSync(file, 'utf8');
      return { ok: true, path: file, content };
    } catch (err) {
      return { ok: false, error: err instanceof Error ? err.message : 'Failed to read file' };
    }
  });

  ipcMain.handle('gvpl:nexus-fs-write', async (event, params) => {
    if (!isTrustedEvent(event)) return { ok: false, error: 'Untrusted IPC sender.' };
    try {
      const file = resolveWorkspaceTarget(params?.path, params?.cwd);
      const content = String(params?.content ?? '');
      const byteLength = Buffer.byteLength(content, 'utf8');
      const win = getMainWindow?.();
      const confirmed = await confirmFileWriteWithDialog({ dialog, win, filePath: file, byteLength });
      if (!confirmed) {
        return { ok: false, canceled: true, error: 'File write canceled by user.' };
      }
      fs.mkdirSync(path.dirname(file), { recursive: true });
      fs.writeFileSync(file, content, 'utf8');
      return { ok: true, path: file, bytes: byteLength };
    } catch (err) {
      return { ok: false, error: err instanceof Error ? err.message : 'Failed to write file' };
    }
  });

  ipcMain.on('gvpl:nexus-exec-start', async (event, params) => {
    const execId = String(params?.execId || `exec_${Date.now()}`);
    if (!isTrustedEvent(event)) {
      if (!event?.sender?.isDestroyed?.()) {
        event.sender.send('gvpl:nexus-exec-done', {
          execId,
          code: 1,
          error: 'Untrusted IPC sender.',
          durationMs: 0,
        });
      }
      return;
    }
    const command = String(params?.command || '').trim();
    const secrets = Array.isArray(params?.scrubSecrets) ? params.scrubSecrets : [];
    const timeoutMs = Math.min(300000, Math.max(5000, Number(params?.timeoutMs) || 120000));

    const blockedReason = isBlockedCommand(command);
    if (blockedReason) {
      event.sender.send('gvpl:nexus-exec-done', {
        execId,
        code: 1,
        error: blockedReason,
        durationMs: 0,
      });
      return;
    }

    let safeCwd;
    try {
      safeCwd = resolveWorkspaceTarget('.', params?.cwd);
      fs.mkdirSync(safeCwd, { recursive: true });
    } catch (err) {
      event.sender.send('gvpl:nexus-exec-done', {
        execId,
        code: 1,
        error: err instanceof Error ? err.message : 'Invalid workspace cwd',
        durationMs: 0,
      });
      return;
    }

    const win = getMainWindow?.();
    const confirmed = await confirmCommandExecWithDialog({ dialog, win, command, cwd: safeCwd });
    if (!confirmed) {
      if (!event.sender.isDestroyed()) {
        event.sender.send('gvpl:nexus-exec-done', {
          execId,
          code: 1,
          error: 'Command execution canceled by user.',
          durationMs: 0,
        });
      }
      return;
    }

    const startedAt = Date.now();
    const child = spawn(command, {
      cwd: safeCwd,
      shell: true,
      windowsHide: true,
      env: buildSanitizedChildEnv(),
    });
    activeChildren.set(execId, child);

    const timer = setTimeout(() => {
      try {
        child.kill('SIGTERM');
      } catch {
        // ignore
      }
    }, timeoutMs);

    const emitChunk = (stream, data) => {
      const clean = scrubSecrets(data.toString('utf8'), secrets);
      if (clean && !event.sender.isDestroyed()) {
        event.sender.send('gvpl:nexus-exec-data', { execId, stream, chunk: clean });
      }
    };

    child.stdout?.on('data', (d) => emitChunk('stdout', d));
    child.stderr?.on('data', (d) => emitChunk('stderr', d));
    child.on('error', (err) => {
      clearTimeout(timer);
      activeChildren.delete(execId);
      if (!event.sender.isDestroyed()) {
        event.sender.send('gvpl:nexus-exec-done', {
          execId,
          code: 1,
          error: scrubSecrets(err.message, secrets),
          durationMs: Date.now() - startedAt,
        });
      }
    });
    child.on('close', (code, signal) => {
      clearTimeout(timer);
      activeChildren.delete(execId);
      if (!event.sender.isDestroyed()) {
        event.sender.send('gvpl:nexus-exec-done', {
          execId,
          code: typeof code === 'number' ? code : 1,
          signal: signal || null,
          durationMs: Date.now() - startedAt,
        });
      }
    });
  });

  ipcMain.on('gvpl:nexus-exec-cancel', (event, execId) => {
    if (!isTrustedEvent(event)) return;
    const child = activeChildren.get(execId);
    if (child) {
      try {
        child.kill('SIGTERM');
      } catch {
        // ignore
      }
      activeChildren.delete(execId);
    }
  });

  ipcMain.handle('gvpl:nexus-lan-scan', async (event, params) => {
    if (!isTrustedEvent(event)) return { ok: false, error: 'Untrusted IPC sender.', devices: [] };
    try {
      return await runLanScan({ activeSweep: params?.activeSweep !== false });
    } catch (err) {
      return { ok: false, error: err instanceof Error ? err.message : 'LAN scan failed', devices: [] };
    }
  });

  ipcMain.handle('gvpl:nexus-tv-discover', async (event) => {
    if (!isTrustedEvent(event)) return { ok: false, error: 'Untrusted IPC sender.', tvs: [] };
    try {
      return await discoverSmartTvs();
    } catch (err) {
      return { ok: false, error: err instanceof Error ? err.message : 'TV discovery failed', tvs: [] };
    }
  });

  ipcMain.handle('gvpl:nexus-tv-open-youtube', async (event, params) => {
    if (!isTrustedEvent(event)) return { ok: false, error: 'Untrusted IPC sender.' };
    try {
      return await openYoutubeOnTv(params || {});
    } catch (err) {
      return { ok: false, error: err instanceof Error ? err.message : 'TV YouTube launch failed' };
    }
  });

  ipcMain.handle('gvpl:nexus-os-action', async (event, params) => {
    if (!isTrustedEvent(event)) return { ok: false, error: 'Untrusted IPC sender.' };
    try {
      return await handleOsAction(params || {}, shell);
    } catch (err) {
      return { ok: false, error: err instanceof Error ? err.message : 'OS action failed' };
    }
  });

  ipcMain.handle('gvpl:nexus-web-search', async (event, params) => {
    if (!isTrustedEvent(event)) return { ok: false, results: [], error: 'Untrusted IPC sender.' };
    try {
      return await runOnlineSearch(params?.query || '', params?.source || 'ALL');
    } catch (err) {
      return { ok: false, results: [], error: err instanceof Error ? err.message : 'Online search failed' };
    }
  });
}

function signBridgeEnvelope(payloadJson, sharedSecret, timestampMs = Date.now(), nonce) {
  const crypto = require('crypto');
  const cleanNonce =
    typeof nonce === 'string' && nonce.trim().length >= 8
      ? nonce.trim()
      : crypto.randomBytes(16).toString('hex');
  const canonical = `${timestampMs}.${cleanNonce}.${payloadJson}`;
  const signatureHex = crypto
    .createHmac('sha256', String(sharedSecret || ''))
    .update(canonical, 'utf8')
    .digest('hex');
  return { timestampMs, nonce: cleanNonce, signatureHex, payloadJson };
}

function createBridgeReplayGuard(opts = {}) {
  const crypto = require('crypto');
  const windowMs = Number(opts.windowMs) > 0 ? Number(opts.windowMs) : 120_000;
  const maxTrackedNonces = Number(opts.maxTrackedNonces) > 0 ? Number(opts.maxTrackedNonces) : 1000;
  const nowProvider = typeof opts.nowProvider === 'function' ? opts.nowProvider : () => Date.now();
  const seenNonces = new Map();

  return {
    verifyEnvelope(envelope, sharedSecret) {
      if (!sharedSecret || !String(sharedSecret).trim()) {
        return { accepted: false, reason: 'Bridge shared secret is not configured.' };
      }
      if (!envelope || typeof envelope !== 'object') {
        return { accepted: false, reason: 'Malformed bridge envelope.' };
      }
      const cleanNonce = String(envelope.nonce || '').trim();
      if (cleanNonce.length < 8 || cleanNonce.length > 128) {
        return { accepted: false, reason: 'Invalid bridge nonce.' };
      }
      const ts = Number(envelope.timestampMs);
      const now = nowProvider();
      if (!Number.isFinite(ts) || Math.abs(now - ts) > windowMs) {
        return { accepted: false, reason: `Bridge request timestamp outside allowed ${Math.round(windowMs / 1000)}s window.` };
      }
      const expected = signBridgeEnvelope(String(envelope.payloadJson || ''), sharedSecret, ts, cleanNonce).signatureHex;
      const provided = String(envelope.signatureHex || '').trim().toLowerCase();
      if (provided.length !== expected.length) {
        return { accepted: false, reason: 'Invalid bridge HMAC signature.' };
      }
      const sigOk = crypto.timingSafeEqual(Buffer.from(expected, 'utf8'), Buffer.from(provided, 'utf8'));
      if (!sigOk) {
        return { accepted: false, reason: 'Invalid bridge HMAC signature.' };
      }
      for (const [k, seenAt] of seenNonces.entries()) {
        if (now - seenAt > windowMs * 2) {
          seenNonces.delete(k);
        }
      }
      if (seenNonces.has(cleanNonce)) {
        return { accepted: false, reason: 'Replayed bridge nonce rejected.' };
      }
      seenNonces.set(cleanNonce, now);
      while (seenNonces.size > maxTrackedNonces) {
        const oldest = seenNonces.keys().next().value;
        if (oldest === undefined) break;
        seenNonces.delete(oldest);
      }
      return { accepted: true, reason: '' };
    },
  };
}

module.exports = {
  registerNexusBridge,
  buildSanitizedChildEnv,
  confirmFileWriteWithDialog,
  confirmCommandExecWithDialog,
  createSafeStorageHandlers,
  isBlockedCommand,
  scrubSecrets,
  lookupOuiVendor,
  parseXmlTag,
  resolveWorkspaceTarget,
  signBridgeEnvelope,
  createBridgeReplayGuard,
};
