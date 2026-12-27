const http = require("node:http");
const https = require("node:https");
const os = require("node:os");
const path = require("node:path");
const fs = require("node:fs");
const fsp = require("node:fs/promises");
const { randomBytes, randomInt, createHash } = require("node:crypto");
const { execFile, spawn } = require("node:child_process");
const { promisify } = require("node:util");
const { Readable } = require("node:stream");
const { pipeline } = require("node:stream/promises");
const sea = require("node:sea");
const {Discovery,localSubnet} = sea.isSea() ? (() => {
  const module = {exports:{}};
  new Function("require","module","exports",Buffer.from(sea.getAsset("discovery.cjs")).toString("utf8"))(require,module,module.exports);
  return module.exports;
})() : require("./discovery.cjs");

const exec = promisify(execFile);
const headless = process.argv.includes("--headless");
const launchBrowser = !headless && !process.argv.includes("--no-open");
const desktopWindow = launchBrowser && process.platform === "win32" && sea.isSea();
const appVersion = sea.isSea() ? JSON.parse(Buffer.from(sea.getAsset("package.json")).toString()).version : require("./package.json").version;
const releaseApi = "https://api.github.com/repos/bsxucome/lan-share/releases";
const releaseBase = "https://github.com/bsxucome/lan-share/releases/download/";
const updateIdleTimeout = 30000;
let desktopUpdate;
let closeDesktopWindow;
let desktopWindowPid;
const defaultInbox = path.join(process.env.LAN_SHARE_INBOX || path.join(os.homedir(), "Downloads"), "局域网分享");
const settingsDirectory = process.env.LAN_SHARE_SETTINGS_DIR || path.join(process.env.LOCALAPPDATA || os.homedir(), "LanShare");
const settingsFile = path.join(settingsDirectory, "settings.json");
let settings = loadSettings();
const chunkSize = 4 * 1024 * 1024;
const adminKey = randomBytes(32).toString("hex");
const endedListeners = new Map();
const endedNoticeDuration = 5 * 60 * 1000;
const maxEndedListeners = 4;
let session = null;
let joinedShare = null;
let joining = false;
let changingSession = false;
let choosing = false;
let discovery = null;
let discoveryStart = Promise.resolve();
let discoveryError = "";

const assets = new Map([
  ["/", ["index.html", "text/html; charset=utf-8"]],
  ["/join.html", ["join.html","text/html; charset=utf-8"]],
  ["/join.js", ["join.js","text/javascript; charset=utf-8"]],
  ["/app.css", ["app.css", "text/css; charset=utf-8"]],
  ["/app.js", ["app.js", "text/javascript; charset=utf-8"]],
  ["/qr.js", ["qr.js", "text/javascript; charset=utf-8"]],
  ["/icon.svg", ["icon.svg", "image/svg+xml"]],
].map(([route, [name, type]]) => [
  route,
  {type, content: sea.isSea() ? Buffer.from(sea.getAsset(name)) : fs.readFileSync(path.join(__dirname, "web", name))},
]));

class RequestError extends Error {
  constructor(status, message, fields = {}) {
    super(message);
    this.status = status;
    this.fields = fields;
  }
}

function loadSettings() {
  try {
    const saved = JSON.parse(fs.readFileSync(settingsFile, "utf8"));
    if (!saved || typeof saved !== "object" || Array.isArray(saved)) throw new Error("无效的设置文件");
    saved.receiveMode = saved.receiveMode === "auto" ? "auto" : "manual";
    if (!validNickname(saved.nickname)) delete saved.nickname;
    if (typeof saved.receiveDirectory !== "string" || !path.isAbsolute(saved.receiveDirectory)) delete saved.receiveDirectory;
    return saved;
  } catch (error) {
    if (error.code === "ENOENT") return {receiveMode: "auto"};
    console.error("设置读取失败", error.message);
    return {receiveMode: "manual"};
  }
}

function settingsView() {
  return {receiveMode: settings.receiveMode, nickname: settings.nickname ?? null, inbox: inbox(), defaultInbox,
    customInbox: Boolean(settings.receiveDirectory)};
}

function inbox() { return settings.receiveDirectory || defaultInbox; }

function saveSettings(changes) {
  if (!changes || typeof changes !== "object" || Array.isArray(changes)) throw new RequestError(400, "无效的设置");
  const fields = Object.keys(changes);
  if (!fields.length || fields.some(field => !["receiveMode","nickname","receiveDirectory"].includes(field))) throw new RequestError(400, "无效的设置项");
  if (Object.hasOwn(changes,"receiveMode") && !["auto", "manual"].includes(changes.receiveMode)) throw new RequestError(400, "无效的接收方式");
  if (Object.hasOwn(changes,"nickname") && !validNickname(changes.nickname)) throw new RequestError(400, "设备昵称无效");
  const next = {...settings, ...changes};
  if (typeof next.nickname === "string") next.nickname = next.nickname.trim();
  if (Object.hasOwn(changes,"receiveDirectory")) {
    const directory = changes.receiveDirectory === null ? defaultInbox : changes.receiveDirectory;
    if (typeof directory !== "string" || !path.isAbsolute(directory) || directory.includes("\0")) throw new RequestError(400,"接收目录无效");
    let probe;
    try {
      if (changes.receiveDirectory === null) fs.mkdirSync(directory,{recursive:true});
      if (!fs.statSync(directory).isDirectory()) throw new Error("Not a directory");
      probe = fs.mkdtempSync(path.join(directory,".lanshare-write-"));
      fs.rmdirSync(probe);
    } catch (error) {
      throw new RequestError(400,"接收目录不存在或无法写入，请选择其他文件夹");
    }
    if (changes.receiveDirectory === null || path.normalize(directory) === path.normalize(defaultInbox)) delete next.receiveDirectory;
    else next.receiveDirectory = path.normalize(directory);
  }
  fs.mkdirSync(settingsDirectory, {recursive: true});
  const temporary = settingsFile + "." + randomBytes(8).toString("hex") + ".tmp";
  try {
    fs.writeFileSync(temporary, JSON.stringify(next) + "\n", {flag: "wx"});
    fs.renameSync(temporary, settingsFile);
    settings = next;
  } finally {
    if (fs.existsSync(temporary)) fs.unlinkSync(temporary);
  }
  return settingsView();
}

const ipv4 = address => address.split(".").reduce((result, octet) => (result << 8) | Number(octet), 0);
function privateIPv4(address) {
  const parts = address.split(".").map(Number);
  return parts[0] === 10 || (parts[0] === 172 && parts[1] >= 16 && parts[1] <= 31) ||
    (parts[0] === 192 && parts[1] === 168);
}
function interfaces() {
  return Object.entries(os.networkInterfaces()).flatMap(([label, entries]) =>
    entries.filter(entry => !entry.internal && entry.family === "IPv4" && privateIPv4(entry.address))
      .map(entry => ({label, address: entry.address, netmask: entry.netmask}))
  );
}

function preferredInterface() {
  const available = interfaces();
  return available.find(entry => /^(?:WLAN|Wi[\s-]?Fi|无线网络连接)(?:\s+\d+)?$/i.test(entry.label)) || available[0];
}

function selectDiscoveryAdapter(adapter) {
  if (!discovery || !adapter) return Promise.resolve();
  discoveryStart = discoveryStart.catch(() => {}).then(async () => {
    try {
      await discovery.start(adapter);
      discoveryError = "";
    } catch (error) {
      discovery.stopNetwork();
      discoveryError = "自动发现暂不可用，可使用连接码分享";
    }
  });
  return discoveryStart;
}

function hosting(address) {
  return Boolean(session && !session.closing && session.adapter.address === address);
}

function nativeShare(address) {
  if (!hosting(address)) throw new RequestError(409,"分享已结束");
  const active = session;
  return {
    url:active.url,
    valid:() => active.server.listening,
    identify:(socket,id,ip) => {
      const port = socket.localPort;
      active.securePeers.set(port,{id,ip});
      socket.once("close",() => active.securePeers.delete(port));
    },
  };
}

function openJoinedShare(url, peer, transport) {
  if (session || joinedShare || changingSession) throw new RequestError(409,"请先结束当前分享或连接");
  joinedShare = {url,peer,transport,path:"/j/"+randomBytes(24).toString("hex"),requests:new Set()};
}

async function leaveJoinedShare(client) {
  const share = joinedShare;
  joinedShare = null;
  for (const request of share?.requests || []) request.destroy();
  if (!share || !/^[a-f0-9]{24}$/.test(client || "")) return;
  const deadline = AbortSignal.timeout(2500);
  let socket;
  try {
    // A host that does not support explicit leave will still age out the device.
    if (share.transport) {
      const connecting = share.transport();
      socket = await new Promise((resolve,reject) => {
        deadline.addEventListener("abort",() => reject(deadline.reason),{once:true});
        connecting.then(connected => {
          if (deadline.aborted) connected.destroy();
          else resolve(connected);
        },reject);
      });
    }
    await new Promise((resolve,reject) => {
      const request = requestJoinedShare(share,"/leave?client="+client,"POST",{},response => {
        response.resume();
        response.once("end",resolve);
        response.once("error",reject);
      },socket);
      request.once("close",resolve);
      request.once("error",reject);
      if (deadline.aborted) request.destroy();
      else deadline.addEventListener("abort",() => request.destroy(),{once:true});
      if (!request.destroyed) request.end();
    });
  } catch {}
  finally { socket?.destroy(); }
}

const forwardedRequestHeaders = ["content-type","content-length","range","x-file-offset"];
const forwardedResponseHeaders = ["content-type","content-length","content-range","content-disposition","accept-ranges"];

function requestJoinedShare(share, operation, method, supplied, onResponse, socket) {
  const headers = {host:share.url.host,connection:"close"};
  for (const name of forwardedRequestHeaders) if (supplied[name] !== undefined) headers[name] = supplied[name];
  const request = http.request({
    hostname:share.url.hostname,port:share.url.port,path:share.url.pathname+"/api"+operation,method,headers,
    ...(socket ? {createConnection:() => socket} : {agent:false,localAddress:share.localAddress}),
  },onResponse);
  share.requests.add(request);
  request.once("close",() => share.requests.delete(request));
  request.setTimeout(25000,() => request.destroy());
  return request;
}

async function connectByAddress(address, network) {
  if (updateInProgress()) throw new RequestError(409,"正在更新，请稍候");
  if (session || joinedShare || changingSession || joining || discovery?.pair) throw new RequestError(409,"请先结束当前分享或连接");
  let url;
  try { url = new URL(address); } catch {}
  const adapter = interfaces().find(item => item.address === network) || preferredInterface();
  if (typeof address === "string" && require("node:net").isIPv4(address)) {
    if (!adapter || !privateIPv4(address) || !localSubnet(address,adapter)) {
      throw new RequestError(400,"请输入当前局域网内的 IP 地址");
    }
    if (!discovery || discovery.adapter?.address !== adapter.address || !discovery.tlsServer?.listening) {
      throw new RequestError(503,"IP 连接暂不可用，请扫码或粘贴完整链接");
    }
    discoveryError = "";
    void discovery.outgoing(null,address).catch(() => {
      discoveryError = "IP 连接未完成，请确认对方已开启分享、两端已更新且处于同一局域网";
    });
    return;
  }
  if (!url || url.protocol !== "http:" || url.username || url.password || url.search || url.hash ||
      !url.port || !/^\/s\/[a-f0-9]{48}$/.test(url.pathname) ||
      !privateIPv4(url.hostname) || !adapter || !localSubnet(url.hostname,adapter)) {
    throw new RequestError(400,"请输入当前局域网内的分享地址");
  }
  joining = true;
  try {
    const share = {url,localAddress:adapter.address,requests:new Set()};
    await new Promise((resolve,reject) => {
      const invalid = () => reject(new RequestError(502,"无法加入分享，请确认对方仍在分享"));
      const request = requestJoinedShare(share,"/state","GET",{},response => {
        if (response.statusCode !== 200 || !/^application\/json\b/.test(response.headers["content-type"] || "")) {
          response.destroy(); return invalid();
        }
        let body = "";
        response.setEncoding("utf8");
        response.on("data",chunk => { body += chunk; if (body.length > 131072) { response.destroy(); invalid(); } });
        response.once("error",invalid);
        response.once("end",() => {
          try { if (JSON.parse(body).active === true) return resolve(); } catch {}
          invalid();
        });
      });
      request.setTimeout(5000,() => request.destroy());
      request.once("error",invalid);
      request.once("close",invalid);
      request.end();
    });
    openJoinedShare(url,{ip:url.hostname});
    joinedShare.localAddress = adapter.address;
  } finally { joining = false; }
}

async function joinedRequest(share, req, res, route) {
  if (route === share.path && serveAsset(req,res,"/")) return;
  const operation = route.slice(share.path.length+4);
  const method = req.method;
  if (!route.startsWith(share.path+"/api/") || !(
    ((method === "GET" || method === "POST") && operation === "/messages") ||
    (method === "GET" && operation === "/state") ||
    (method === "POST" && operation === "/leave") ||
    (method === "POST" && operation === "/upload") ||
    (method === "PUT" && /^\/upload\/[a-f0-9]{32}$/.test(operation)) ||
    (["GET","HEAD"].includes(method) && /^\/download\/[a-f0-9]{32}$/.test(operation))
  )) throw new RequestError(404,"找不到文件或操作");
  let socket;
  try { socket = await share.transport?.(); }
  catch { throw new RequestError(502,"暂时连不上分享设备"); }
  if (joinedShare !== share || res.destroyed) {
    socket?.destroy();
    throw new RequestError(410,"已断开连接");
  }
  await new Promise((resolve,reject) => {
    const fail = () => reject(new RequestError(502,"暂时连不上分享设备"));
    const upstream = requestJoinedShare(share,operation+req.url.slice(route.length),method,req.headers,response => {
      const contentType = response.headers["content-type"] || "";
      const file = response.statusCode < 300 && operation.startsWith("/download/");
      if (response.statusCode >= 300 && response.statusCode < 400 || !file && !/^application\/json\b/.test(contentType)) {
        response.destroy(); return fail();
      }
      for (const name of forwardedResponseHeaders) {
        if (response.headers[name] !== undefined) res.setHeader(name,response.headers[name]);
      }
      if (file) {
        res.setHeader("Content-Type","application/octet-stream");
        if (!/^attachment\b/i.test(res.getHeader("Content-Disposition") || "")) res.setHeader("Content-Disposition","attachment");
      }
      res.statusCode = response.statusCode;
      pipeline(response,res).then(resolve,fail);
    },socket);
    res.once("close",() => upstream.destroy());
    upstream.on("error",fail);
    req.on("error",() => upstream.destroy());
    req.pipe(upstream);
  });
}

async function receiveJoinedFile(id, fields, res) {
  const share = joinedShare;
  if (!share) throw new RequestError(410,"已断开连接");
  const {size, name} = fields || {};
  if (!Number.isSafeInteger(size) || size < 0 || typeof name !== "string") throw new RequestError(400,"文件信息不正确");
  share.receiving ??= new Set();
  if (share.receiving.has(id)) throw new RequestError(409,"文件正在接收");
  share.receiving.add(id);
  let temporary, socket, upstream;
  const cancel = () => upstream?.destroy();
  res.once("close",cancel);
  try {
    const directory = inbox();
    await fsp.mkdir(directory,{recursive:true});
    temporary = await fsp.mkdtemp(path.join(directory,".未完成-"));
    const file = {filename:path.join(temporary,id),name:safeName(name),receiveDirectory:directory};
    socket = await share.transport?.();
    if (joinedShare !== share || res.destroyed) throw new RequestError(410,"已断开连接");
    await new Promise((resolve,reject) => {
      upstream = requestJoinedShare(share,"/download/"+id,"GET",{},response => {
        if (response.statusCode !== 200 || Number(response.headers["content-length"]) !== size ||
          !/^attachment\b/i.test(response.headers["content-disposition"] || "")) {
          response.destroy();
          return reject(new RequestError(409,"对方文件已更改或无法下载"));
        }
        pipeline(response,fs.createWriteStream(file.filename,{flags:"wx"})).then(resolve,reject);
      },socket);
      upstream.once("error",reject);
      upstream.end();
    });
    if ((await fsp.stat(file.filename)).size !== size) throw new RequestError(502,"文件接收不完整");
    if (joinedShare !== share || res.destroyed) throw new RequestError(410,"已断开连接");
    await storeCompleted(file);
    return {name:file.name};
  } catch (error) {
    if (error instanceof RequestError) throw error;
    throw new RequestError(502,"接收未完成，请重试");
  } finally {
    res.off("close",cancel);
    socket?.destroy();
    share.receiving.delete(id);
    if (temporary) await fsp.rm(temporary,{recursive:true,force:true}).catch(() => {});
  }
}

function json(res, status, data) {
  const bytes = Buffer.from(JSON.stringify(data));
  res.writeHead(status, {"Content-Type": "application/json; charset=utf-8", "Content-Length": bytes.length});
  res.end(bytes);
}

function headers(res) {
  res.setHeader("Cache-Control", "no-store");
  res.setHeader("X-Content-Type-Options", "nosniff");
  res.setHeader("Referrer-Policy", "no-referrer");
  res.setHeader("Content-Security-Policy", "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self'; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'");
  res.setHeader("X-Frame-Options", "DENY");
}

function serveAsset(req, res, route) {
  const asset = assets.get(route);
  if (!asset || !["GET", "HEAD"].includes(req.method)) return false;
  res.writeHead(200, {"Content-Type": asset.type, "Content-Length": asset.content.length});
  res.end(req.method === "HEAD" ? undefined : asset.content);
  return true;
}

function listener(handler) {
  const server = http.createServer((req, res) => {
    headers(res);
    Promise.resolve().then(() => handler(req, res)).catch(error => {
      if (res.destroyed || res.writableEnded) return;
      if (res.headersSent) return res.destroy();
      if (error instanceof RequestError) return json(res, error.status, {error: error.message, ...error.fields});
      console.error(error.code || error.name, error.message);
      json(res, error.code === "ENOSPC" ? 507 : 500, {
        error: error.code === "ENOSPC" ? "电脑磁盘空间不足" : "操作未完成，请重试",
      });
    });
  });
  server.requestTimeout = 120000;
  server.headersTimeout = 15000;
  return server;
}

async function bind(server, port, host) {
  await new Promise((resolve, reject) => {
    server.once("error", reject);
    server.listen(port, host, () => {
      server.off("error", reject);
      resolve();
    });
  });
}

async function readBody(req, limit) {
  const length = Number(req.headers["content-length"]);
  if (!Number.isSafeInteger(length) || length < 0 || length > limit) {
    req.resume();
    throw new RequestError(413, "请求过大或长度无效");
  }
  let size = 0;
  const chunks = [];
  for await (const chunk of req) {
    size += chunk.length;
    if (size > length) throw new RequestError(413, "长度无效");
    chunks.push(chunk);
  }
  if (size !== length || !req.complete) throw new RequestError(400, "数据接收不完整");
  return Buffer.concat(chunks, size);
}

async function readJson(req) {
  if (!req.headers["content-type"]?.startsWith("application/json")) throw new RequestError(415, "请求格式不正确");
  const body = await readBody(req, 64 * 1024);
  try { return JSON.parse(body); }
  catch { throw new RequestError(400, "请求格式不正确"); }
}

function safeName(value) {
  const cleaned = String(value ?? "").replace(/[<>:"/\\|?*\x00-\x1f]/g, "_").trim()
    .replace(/^[. ]+|[. ]+$/g, "").replace(/[\uD800-\uDFFF]/gu, "_").slice(0, 164).toWellFormed();
  if (!cleaned) return "文件";
  return /^(con|prn|aux|nul|com[1-9]|lpt[1-9])(?:\.|$)/i.test(cleaned) ? "_" + cleaned : cleaned;
}

function disposition(name) {
  const ascii = name.replace(/[^\x20-\x7e]/g, "_").replace(/["\\]/g, "_");
  const utf8 = encodeURIComponent(name).replace(/['()*]/g, character => "%" + character.charCodeAt(0).toString(16));
  return `attachment; filename="${ascii}"; filename*=UTF-8''${utf8}`;
}

function newFile(kind, name, size, filename) {
  return {id: randomBytes(16).toString("hex"), kind, name, size, filename, offset: 0,
    status: kind === "out" ? "ready" : "paused"};
}

function fileView(file) {
  const {id, kind, name, size, offset} = file;
  const status = file.status === "active" && file.kind !== "out" && !file.busy && Date.now() - file.lastChunk > 4500
    ? "paused" : file.status;
  return {id, kind, name, size, offset, status};
}

function state(active, admin) {
  const files = active ? [...active.files.values()].reverse().filter(file => admin || file.kind !== "stage") : [];
  const devices = admin && active && !active.closing ? onlineDevices(active) : [];
  return {
    active: Boolean(active),
    linked: Boolean(active && Date.now() - active.lastSeen < 10500),
    url: admin ? active?.publicUrl || active?.url : undefined,
    browserAddress: admin ? active?.browserAddress : undefined,
    browserRequest: admin && active ? pendingBrowser(active) : undefined,
    shareId: admin ? active?.key : undefined,
    guestPath: admin ? joinedShare?.path : undefined,
    qrAvailable: admin ? Boolean(active && (!active.secure || active.publicUrl)) : undefined,
    hostIp: active?.adapter.address,
    hostName: !admin && active ? settings.nickname?.trim() || "Windows 电脑" : undefined,
    files: files.map(fileView),
    messageCount: active && !active.closing ? active.messages.size : 0,
    devices: admin ? devices : undefined,
    inbox: admin ? inbox() : undefined,
    addresses: admin ? interfaces() : undefined,
    version: admin ? appVersion : undefined,
    canUpdate: admin ? desktopWindow : undefined,
    update: admin ? updateView() : undefined,
    receiveMode: admin ? settings.receiveMode : undefined,
    nickname: admin ? settings.nickname ?? null : undefined,
    discovery: admin && discovery ? {...discovery.snapshot(), address:discovery.adapter?.address,error:discoveryError} : undefined,
  };
}

const deviceTimeout = 10500;
const deviceKinds = new Set(["android-app", "android-web", "ios", "computer", "browser"]);

function senderNumber(active, owner) {
  if (!active.messageSenders.has(owner)) active.messageSenders.set(owner, owner === "host" ? 0 : active.nextMessageSender++);
  return active.messageSenders.get(owner);
}

function validNickname(nickname) {
  return typeof nickname === "string" && nickname.length <= 24 && !/[\x00-\x1f\x7f-\x9f]/.test(nickname);
}

function deviceName(sender, nickname) {
  return nickname?.trim() || (sender === 0 ? "我的电脑" : `设备 ${String(sender).padStart(2,"0")}`);
}

function onlineDevices(active) {
  const now = Date.now();
  for (const [owner, device] of active.devices) {
    if (now - device.lastSeen >= deviceTimeout) active.devices.delete(owner);
  }
  return [...active.devices.values()].sort((a,b) => a.sender-b.sender).map(({lastSeen,...device}) => device);
}

function recordDevice(active, req) {
  const query = new URL(req.url, "http://localhost").searchParams;
  const id = query.get("client");
  if (!/^[a-f0-9]{24}$/.test(id || "")) return;
  const securePeer = active.securePeers.get(req.socket.remotePort);
  const owner = securePeer ? "native:" + securePeer.id : "client:" + id;
  const sender = senderNumber(active, owner);
  const nickname = query.get("nickname");
  const kind = query.get("kind");
  active.devices.set(owner, {
    sender, name: deviceName(sender, validNickname(nickname) ? nickname : ""),
    ip: securePeer?.ip || req.socket.remoteAddress.replace(/^::ffff:/, ""), kind: deviceKinds.has(kind) ? kind : "browser", lastSeen: Date.now(),
  });
}

function removeDevice(active, req) {
  const client = new URL(req.url, "http://localhost").searchParams.get("client");
  if (!/^[a-f0-9]{24}$/.test(client || "")) throw new RequestError(400,"连接身份无效");
  const securePeer = active.securePeers.get(req.socket.remotePort);
  const owner = securePeer ? "native:" + securePeer.id : "client:" + client;
  const device = active.devices.get(owner);
  if (securePeer || device?.ip === req.socket.remoteAddress.replace(/^::ffff:/,"")) active.devices.delete(owner);
  if (!active.devices.size) active.lastSeen = 0;
}

function messageOwner(active, req, admin) {
  if (admin) return "host";
  const client = new URL(req.url, "http://localhost").searchParams.get("client");
  if (!/^[a-f0-9]{24}$/.test(client || "")) throw new RequestError(400, "消息身份无效");
  const securePeer = active.securePeers.get(req.socket.remotePort);
  return securePeer ? "native:" + securePeer.id : "client:" + client;
}

function messageView(message, owner) {
  return {id: message.id, text: message.text, ip: message.ip, sender: message.sender, name: message.name, own: message.owner === owner};
}

async function sendMessage(active, req, admin, owner) {
  const {id, text, nickname} = await readJson(req) || {};
  stillActive(active);
  if (!/^[a-f0-9]{24}$/.test(typeof id === "string" ? id : "") ||
    typeof text !== "string" || !text.trim() || text.length > 4000) {
    throw new RequestError(400, "请输入不超过 4000 字的文本消息");
  }
  const key = `${owner}:${id}`;
  const existing = active.messages.get(key);
  if (existing) {
    if (existing.text !== text) throw new RequestError(409, "消息编号已使用");
    return messageView(existing, owner);
  }
  if (active.messages.size >= 1000) throw new RequestError(429, "本次分享的消息已满，请重新开启分享");
  if (nickname !== undefined && !validNickname(nickname)) {
    throw new RequestError(400, "设备昵称无效");
  }
  const sender = senderNumber(active, owner);
  const name = deviceName(sender, admin ? settings.nickname ?? nickname : nickname);
  const message = {id: randomBytes(16).toString("hex"), owner, sender, name, text,
    ip: admin ? active.adapter.address : active.securePeers.get(req.socket.remotePort)?.ip || req.socket.remoteAddress.replace(/^::ffff:/, "")};
  active.messages.set(key, message);
  return messageView(message, owner);
}

function stillActive(active) {
  if (active !== session || active.closing) throw new RequestError(410, "分享已结束");
}

function pendingBrowser(active) {
  const item = active.browserRequest;
  if (!item || item.decision || item.until <= Date.now()) return null;
  return {id:item.id,ip:item.ip,code:item.code};
}

function browserEntry(active, req, res) {
  const ip = req.socket.remoteAddress;
  // HTTP clients normally omit the default port from Host.
  const defaultHost = active.browserAddress.endsWith(":80") && req.headers.host === active.adapter.address;
  if (active !== session || active.closing || (!defaultHost && req.headers.host !== active.browserAddress) || !localSubnet(ip,active.adapter)) {
    throw new RequestError(403,"仅允许当前局域网设备连接");
  }
  if (["/","/app.css","/join.js"].includes(req.url) && serveAsset(req,res,req.url === "/" ? "/join.html" : req.url)) return;
  const ticket = req.headers["x-join-ticket"];
  if (req.url !== "/join" || !/^[a-f0-9]{32}$/.test(ticket || "") || !["POST","GET"].includes(req.method)) {
    throw new RequestError(404,"无效的加入请求");
  }
  const now = Date.now();
  for (const [key,item] of active.browserTickets) {
    if (item.until <= now) active.browserTickets.delete(key);
  }
  let item = active.browserTickets.get(ticket);
  if (!item && req.method === "POST") {
    if (pendingBrowser(active) || active.browserTickets.size >= 32 || now < active.nextBrowserRequest) {
      throw new RequestError(429,"分享方正在处理其他申请，请稍后再试");
    }
    item = {id:randomBytes(16).toString("hex"),ip,code:String(randomInt(100000,1000000)),until:now+60000};
    active.nextBrowserRequest = now + 2000;
    active.browserTickets.set(ticket,item);
    active.browserRequest = item;
  }
  if (!item || item.ip !== ip) throw new RequestError(410,"申请已过期，请重新申请");
  if (item.decision === "deny") throw new RequestError(403,"分享方已拒绝本次申请");
  if (item.decision === "allow") return json(res,200,{url:active.publicUrl || active.url});
  return json(res,200,{code:item.code});
}

async function startBrowserEntry(active) {
  active.browserTickets = new Map();
  active.nextBrowserRequest = 0;
  const ip = active.adapter.address;
  for (const port of [80,0]) {
    const server = listener((req,res) => browserEntry(active,req,res));
    try {
      await bind(server,port,ip);
      active.browserServer = server;
      active.browserAddress = ip + ":" + server.address().port;
      return;
    } catch (error) {
      server.close();
      if (!port) console.error("浏览器加入暂不可用",error.code);
    }
  }
}

async function beginShare(address, secure = false, showQr = false) {
  if (updateInProgress()) throw new RequestError(409, "正在更新，请稍候");
  if (session || changingSession || joinedShare || joining || discovery?.pair) throw new RequestError(409, "请先结束当前分享或连接");
  const adapter = interfaces().find(item => item.address === address);
  if (!adapter) throw new RequestError(400, "请选择可用的局域网地址");
  changingSession = true;
  let temp;
  try {
    const directory = inbox();
    await fsp.mkdir(directory, {recursive: true});
    temp = await fsp.mkdtemp(path.join(directory, ".未完成-"));
    const active = {
      key: randomBytes(24).toString("hex"),
      adapter, secure, securePeers:new Map(), temp, receiveTemps: new Map([[directory,Promise.resolve(temp)]]), files: new Map(), uploads: new Map(), messages: new Map(), messageSenders: new Map(), nextMessageSender: 1,
      devices: new Map(),
      pending: new Set(), lastSeen: 0, closing: false,
    };
    active.server = listener((req, res) => lanRequest(active, req, res));
    const bindAddress = secure ? "127.0.0.1" : adapter.address;
    await bind(active.server, 0, bindAddress);
    active.host = `${bindAddress}:${active.server.address().port}`;
    active.url = `http://${active.host}/s/${active.key}`;
    if (showQr) {
      try { await enableQr(active); }
      catch (error) { console.error("连接码分享暂不可用", error.message); }
    }
    await startBrowserEntry(active);
    session = active;
  } catch (error) {
    if (temp) await fsp.rm(temp, {recursive: true, force: true});
    throw error;
  } finally {
    changingSession = false;
  }
}

async function enableQr(active) {
  if (!active || active.closing) throw new RequestError(410,"分享未开启");
  if (!active.secure || active.publicUrl) return;
  const qrServer = listener((req,res) => lanRequest(active,req,res));
  try {
    await bind(qrServer,0,active.adapter.address);
    if (active.closing) throw new RequestError(410,"分享已结束");
    if (active.qrServer) { qrServer.close(); return; }
    active.publicHost = `${active.adapter.address}:${qrServer.address().port}`;
    active.publicUrl = `http://${active.publicHost}/s/${active.key}`;
    active.qrServer = qrServer;
  } catch (error) { qrServer.close(); throw error; }
}

async function endShare() {
  const active = session;
  if (!active) return;
  changingSession = true;
  active.closing = true;
  session = null;
  discovery?.endHosting();
  active.browserServer?.close();
  active.browserServer?.closeAllConnections();
  active.server.closeAllConnections();
  active.qrServer?.closeAllConnections();
  active.ended = Promise.allSettled([...active.pending]).then(() => {
    const finalState = {...state(active, false), active: false, linked: false};
    active.files.clear();
    active.uploads.clear();
    active.messages.clear();
    active.messageSenders.clear();
    active.devices.clear();
    return finalState;
  });
  try {
    await active.ended;
    const directories = await Promise.allSettled(active.receiveTemps.values());
    await Promise.all(directories.filter(item => item.status === "fulfilled").map(item =>
      fsp.rm(item.value, {recursive: true, force: true, maxRetries: 2})));
  } finally {
    retainEndedListener(active.server);
    if (active.qrServer) retainEndedListener(active.qrServer);
    changingSession = false;
  }
}

function retireEndedListener(server) {
  clearTimeout(endedListeners.get(server));
  endedListeners.delete(server);
  server.close();
  server.closeAllConnections();
}

function retainEndedListener(server) {
  if (endedListeners.size >= maxEndedListeners) {
    retireEndedListener(endedListeners.keys().next().value);
  }
  endedListeners.set(server, setTimeout(() => retireEndedListener(server), endedNoticeDuration).unref());
}

async function runWindowsHelper(args, timeout, signal) {
  const temporary = await fsp.mkdtemp(path.join(os.tmpdir(),"LanSharePicker-"));
  try {
    const picker = path.join(temporary,"LanSharePicker.exe");
    await fsp.writeFile(picker,Buffer.from(sea.getAsset("LanSharePicker.exe")),{flag:"wx"});
    return await exec(picker,args,{windowsHide:false,maxBuffer:1024 * 1024,timeout,signal});
  } finally {
    await fsp.rm(temporary,{recursive:true,force:true,maxRetries:2}).catch(() => {});
  }
}

async function runDesktopWindow(url) {
  const temporary = await fsp.mkdtemp(path.join(os.tmpdir(), "LanShareDesktop-"));
  const files = ["LanShareDesktop.exe", "Microsoft.Web.WebView2.Core.dll", "Microsoft.Web.WebView2.WinForms.dll", "WebView2Loader.dll"];
  try {
    await Promise.all(files.map(name => fsp.writeFile(path.join(temporary, name), Buffer.from(sea.getAsset(name)), {flag: "wx"})));
    await new Promise((resolve, reject) => {
      const window = spawn(path.join(temporary, files[0]), [], {stdio: ["pipe", "ignore", "ignore"]});
      desktopWindowPid = window.pid;
      window.once("error", reject);
      window.once("close", code => code === 0 ? resolve() : reject(new Error("Desktop window exited: " + code)));
      window.stdin.on("error", () => {});
      closeDesktopWindow = () => window.stdin.end();
      window.stdin.write(url + "\n");
    });
  } finally {
    closeDesktopWindow = undefined;
    desktopWindowPid = undefined;
    await fsp.rm(temporary, {recursive: true, force: true, maxRetries: 3}).catch(() => {});
  }
}

function versions(value) {
  if (!/^\d{1,3}\.\d{1,3}\.\d{1,3}$/.test(value)) throw new Error("版本格式无效");
  return value.split(".").reduce((number, part) => number * 1000 + Number(part), 0);
}

function updateInProgress() {
  return desktopUpdate && desktopUpdate.phase !== "failed" && desktopUpdate.phase !== "cancelled";
}

function updateView() {
  if (!desktopUpdate) return;
  const {controller, ...view} = desktopUpdate;
  return view;
}

function requestUpdateThroughProxy(url, proxy, {headers, signal}) {
  const agent = new https.Agent({proxyEnv: {HTTPS_PROXY: proxy}});
  return new Promise((resolve, reject) => {
    const request = https.get(url, {agent, headers: {...headers, "Accept-Encoding": "identity"}, signal}, incoming => {
      const {statusCode, headers: responseHeaders} = incoming;
      incoming.once("close", () => agent.destroy());
      const noBody = [204, 205, 304].includes(statusCode);
      if (noBody) incoming.resume();
      const response = new Response(noBody ? null : Readable.toWeb(incoming), {status: statusCode, headers: responseHeaders});
      resolve(response);
    });
    request.once("error", error => { agent.destroy(); reject(error); });
  });
}

async function fetchUpdate(url, options) {
  if (process.platform !== "win32" || !sea.isSea()) return fetch(url, options);
  let target = new URL(url);
  for (let redirects = 0; redirects <= 5; redirects++) {
    if (target.protocol !== "https:" || target.username || target.password) throw new Error("更新地址无效");
    const {stdout} = await runWindowsHelper(["--update-proxy", target.href], 6000, options.signal);
    const proxy = stdout.trim();
    const response = proxy ? await requestUpdateThroughProxy(target, proxy, options)
      : await fetch(target, {...options, redirect: "manual"});
    const location = response.headers.get("location");
    if (![301, 302, 303, 307, 308].includes(response.status) || !location) return response;
    await response.body?.cancel().catch(() => {});
    target = new URL(location, target);
  }
  throw new Error("更新下载重定向过多");
}

async function checkUpdate(signal) {
  try {
    const checkTimeout = AbortSignal.timeout(12000);
    const response = await fetchUpdate(releaseApi + "/latest", {
      headers: {Accept: "application/vnd.github+json", "User-Agent": "LanShare"},
      signal: signal ? AbortSignal.any([signal, checkTimeout]) : checkTimeout,
    });
    if (!response.ok) {
      await response.body?.cancel().catch(() => {});
      throw new Error("GitHub " + response.status);
    }
    const release = await response.json();
    const latest = String(release.tag_name).replace(/^v/, "");
    if (release.draft || release.prerelease || versions(latest) <= versions(appVersion)) return {current: appVersion, latest: appVersion};
    const name = `LanShare-Windows-x64-Setup-v${latest}.exe`;
    const url = releaseBase + "v" + latest + "/" + name;
    const asset = release.assets.find(item => item.name === name && item.browser_download_url === url &&
      /^sha256:[0-9a-f]{64}$/i.test(item.digest) && Number.isSafeInteger(item.size) && item.size > 0 && item.size <= 150 * 1024 ** 2);
    if (!asset) throw new Error("新版安装包或校验值尚未发布");
    return {current: appVersion, latest, name, url, assetId: asset.id, size: asset.size, digest: asset.digest.toLowerCase()};
  } catch (error) {
    throw new RequestError(503, "无法检查更新，请检查网络或 Windows 系统代理后重试");
  }
}

async function downloadUpdate(release, file, job) {
  const sources = [release.url];
  if (Number.isSafeInteger(release.assetId) && release.assetId > 0) {
    sources.push(`${releaseApi}/assets/${release.assetId}`);
  }
  let verificationError;
  let stalled = false;
  for (const [index, url] of sources.entries()) {
    job.controller.signal.throwIfAborted();
    Object.assign(job, {phase: "downloading", received: 0, size: release.size, attempt: index + 1});
    const idle = new AbortController();
    const signal = AbortSignal.any([job.controller.signal, idle.signal]);
    let timer;
    const resetIdleTimer = () => {
      clearTimeout(timer);
      timer = setTimeout(() => idle.abort(), updateIdleTimeout).unref();
    };
    resetIdleTimer();
    try {
      const response = await fetchUpdate(url, {
        headers: {Accept: "application/octet-stream", "User-Agent": "LanShare"},
        signal,
      });
      if (!response.ok || !response.body || (response.url && !response.url.startsWith("https://"))) {
        await response.body?.cancel().catch(() => {});
        throw new Error("GitHub HTTP " + response.status);
      }
      const hash = createHash("sha256");
      let size = 0;
      await pipeline(Readable.fromWeb(response.body,{signal}), async function* (source) {
        for await (const chunk of source) {
          size += chunk.length;
          if (size > release.size) throw new RequestError(502, "安装包大小与发布信息不符");
          hash.update(chunk);
          if (chunk.length) {
            job.received = size;
            resetIdleTimer();
          }
          yield chunk;
        }
      }, fs.createWriteStream(file, {flags: "wx"}), {signal});
      job.phase = "verifying";
      if (size !== release.size) throw new RequestError(502, "安装包下载不完整");
      if ("sha256:" + hash.digest("hex") !== release.digest) throw new RequestError(502, "安装包校验失败");
      return;
    } catch (error) {
      job.controller.signal.throwIfAborted();
      if (["open", "write", "close"].includes(error.syscall)) throw error;
      if (error instanceof RequestError) verificationError = error;
      if (idle.signal.aborted) stalled = true;
      console.error("更新下载失败", new URL(url).hostname, error.cause?.code || error.code || error.message);
      await fsp.rm(file, {force: true});
    } finally {
      clearTimeout(timer);
    }
  }
  if (verificationError) throw verificationError;
  if (stalled) throw new RequestError(503, "下载长时间未收到数据，可重试或手动下载安装包");
  throw new RequestError(503, "无法从 GitHub 下载安装包，请稍后重试");
}

function startUpdate() {
  if (!desktopWindow) throw new RequestError(409, "请在 Windows 应用窗口中安装更新");
  if (session || changingSession || joinedShare || joining || discovery?.pair) throw new RequestError(409, "请先结束分享或连接再更新");
  if (updateInProgress()) throw new RequestError(409, "正在更新");
  desktopUpdate = {id: (desktopUpdate?.id || 0) + 1, phase: "checking", controller: new AbortController()};
  return desktopUpdate;
}

async function installUpdate(expected, job) {
  let temporary;
  let failureMessage = "无法在 Windows 临时目录保存安装包，请检查磁盘空间和目录权限";
  try {
    const release = await checkUpdate(job.controller.signal);
    if (!release.url || release.latest !== expected) throw new RequestError(409, "版本已变化，请重新检查更新");
    job.controller.signal.throwIfAborted();
    temporary = await fsp.mkdtemp(path.join(os.tmpdir(), "LanShareUpdate-"));
    const file = path.join(temporary, release.name);
    await downloadUpdate(release, file, job);
    const helper = path.join(temporary, "LanSharePicker.exe");
    await fsp.writeFile(helper, Buffer.from(sea.getAsset("LanSharePicker.exe")), {flag: "wx"});
    job.controller.signal.throwIfAborted();
    job.phase = "installing";
    failureMessage = "无法启动 Windows 更新助手，请重试或手动运行新版安装包";
    await new Promise((resolve, reject) => {
      const child = spawn(helper, ["--update", String(process.pid), file, release.latest, process.execPath], {detached: true, stdio: "ignore", windowsHide: true});
      child.once("error", reject);
      child.once("spawn", () => {child.unref(); resolve();});
    });
  } catch (error) {
    if (temporary) await fsp.rm(temporary, {recursive: true, force: true}).catch(() => {});
    if (job.controller.signal.aborted) {
      job.phase = "cancelled";
      return;
    }
    console.error("更新准备失败", error.code || error.message);
    job.error = error instanceof RequestError ? error.message : failureMessage;
    job.phase = "failed";
    return;
  }
  closeDesktopWindow?.();
}

async function pickFiles() {
  if (!sea.isSea()) throw new RequestError(503, "可将文件拖入发送区");
  try {
    const {stdout} = await runWindowsHelper(desktopWindowPid ? ["--pick", String(desktopWindowPid)] : [],600000);
    const selected = JSON.parse(stdout.trim());
    if (!Array.isArray(selected) || selected.some(filename => typeof filename !== "string")) {
      throw new Error("Invalid picker response");
    }
    return selected;
  } catch (error) {
    console.error("Windows file picker:", error.stderr?.trim() || error.code || error.message);
    throw new RequestError(503, "文件窗口未能打开，可将文件拖入发送区");
  }
}

async function openInExplorer(filename, reveal) {
  if (headless) return;
  try {
    if (sea.isSea()) {
      await runWindowsHelper([reveal ? "--reveal" : "--folder",filename],12000);
    } else {
      const explorer = path.join(process.env.WINDIR || "C:/Windows","explorer.exe");
      const args = [reveal ? "/select," + filename : filename];
      const child = require("node:child_process").spawn(explorer,args,{detached:true,stdio:"ignore"});
      await new Promise((resolve,reject) => {
        child.once("error",reject);
        child.once("spawn",resolve);
      });
      child.unref();
    }
  } catch (error) {
    console.error("Windows Explorer:",error.stderr?.trim() || error.code || error.message);
    throw new RequestError(503,"无法打开资源管理器",{path:filename});
  }
}

async function offerPaths(active, filenames) {
  const offered = [];
  for (const filename of filenames) {
    stillActive(active);
    const stat = await fsp.stat(filename);
    if (!stat.isFile() || !Number.isSafeInteger(stat.size)) continue;
    stillActive(active);
    const file = newFile("out", safeName(path.basename(filename)), stat.size, filename);
    file.mtime = stat.mtimeMs;
    active.files.set(file.id, file);
    offered.push(fileView(file));
  }
  return offered;
}

async function reserveUpload(active, fields, kind) {
  const {size, key} = fields ?? {};
  if (!Number.isSafeInteger(size) || size < 0 || typeof key !== "string" || !/^[a-zA-Z0-9_-]{12,100}$/.test(key)) {
    throw new RequestError(400, "文件信息不正确");
  }
  const name = safeName(fields.name);
  const uploadKey = `${kind}:${key}:${size}:${name}`;
  const existing = active.uploads.get(uploadKey);
  if (existing) return existing;
  const file = newFile(kind, name, size);
  let stage = active.temp;
  if (kind === "in") {
    const directory = inbox();
    file.receiveDirectory = directory;
    if (!active.receiveTemps.has(directory)) {
      const creating = fsp.mkdtemp(path.join(directory,".未完成-")).catch(error => {
        active.receiveTemps.delete(directory);
        throw error;
      });
      active.receiveTemps.set(directory,creating);
    }
    stage = await active.receiveTemps.get(directory);
    stillActive(active);
    const reserved = active.uploads.get(uploadKey);
    if (reserved) return reserved;
  }
  file.filename = path.join(stage, file.id);
  if (kind === "in" && settings.receiveMode === "manual") {
    file.status = "pending";
    active.uploads.set(uploadKey, file);
    active.files.set(file.id, file);
    return file;
  }
  await fsp.writeFile(file.filename, "", {flag: "wx"});
  stillActive(active);
  const prior = active.uploads.get(uploadKey);
  if (prior) {
    await fsp.unlink(file.filename);
    return prior;
  }
  active.uploads.set(uploadKey, file);
  active.files.set(file.id, file);
  return file;
}

async function decideIncoming(active, id, accepted) {
  const file = active.files.get(id);
  if (!file || file.kind !== "in") throw new RequestError(404, "找不到接收请求");
  if (file.status !== "pending" || file.busy) throw new RequestError(409, "接收请求已经处理，请刷新记录");
  if (!accepted) {
    file.status = "rejected";
    return fileView(file);
  }
  file.busy = true;
  try {
    await fsp.writeFile(file.filename, "", {flag: "wx"});
    stillActive(active);
    file.status = "accepted";
    return fileView(file);
  } finally { file.busy = false; }
}

async function storeCompleted(file) {
  if (file.kind === "stage") {
    const stat = await fsp.stat(file.filename);
    file.mtime = stat.mtimeMs;
    file.kind = "out";
    file.status = "ready";
    file.offset = 0;
    return;
  }
  const parsed = path.parse(file.name);
  for (let suffix = 0; suffix < 10000; suffix++) {
    const name = suffix === 0 ? file.name : `${parsed.name} (${suffix})${parsed.ext}`;
    const destination = path.join(file.receiveDirectory, name);
    try {
      try { await fsp.link(file.filename, destination); }
      catch (error) {
        if (!["EPERM", "ENOTSUP", "EOPNOTSUPP", "EXDEV"].includes(error.code)) throw error;
        await fsp.copyFile(file.filename, destination, fs.constants.COPYFILE_EXCL);
      }
      await fsp.unlink(file.filename).catch(() => {});
      file.filename = destination;
      file.name = name;
      file.status = "done";
      return;
    } catch (error) {
      if (error.code !== "EEXIST") throw error;
    }
  }
  throw new RequestError(507, "同名文件过多");
}

async function acceptChunk(active, file, req) {
  if (file.status === "pending" || file.status === "rejected") {
    req.resume();
    throw new RequestError(409, file.status === "pending" ? "等待电脑确认接收" : "电脑已拒绝接收", {offset: 0});
  }
  if (file.busy) {
    req.resume();
    throw new RequestError(409, "文件正在接收", {offset: file.offset});
  }
  if (file.status === "done" || file.kind === "out") {
    req.resume();
    return fileView(file);
  }
  const offset = Number(req.headers["x-file-offset"]);
  if (!Number.isSafeInteger(offset) || offset !== file.offset) {
    req.resume();
    throw new RequestError(409, "传输位置已更新", {offset: file.offset});
  }
  file.busy = true;
  file.status = "active";
  let stored = false;
  try {
    const bytes = await readBody(req, Math.min(chunkSize, file.size - offset));
    stillActive(active);
    if (bytes.length === 0 && offset !== file.size) throw new RequestError(400, "文件块为空");
    const fd = await fsp.open(file.filename, "r+");
    try {
      let written = 0;
      while (written < bytes.length) {
        const result = await fd.write(bytes, written, bytes.length - written, offset + written);
        if (!result.bytesWritten) throw new RequestError(507, "无法写入文件");
        written += result.bytesWritten;
      }
    } finally {
      await fd.close();
    }
    file.offset = offset + bytes.length;
    if (file.offset === file.size) await storeCompleted(file);
    file.lastChunk = Date.now();
    stored = true;
    return fileView(file);
  } finally {
    file.busy = false;
    if (!stored && file.status === "active") file.status = "paused";
  }
}

function tracked(active, promise) {
  active.pending.add(promise);
  return promise.finally(() => active.pending.delete(promise));
}

function byteRange(header, size) {
  const match = /^bytes=(\d*)-(\d*)$/.exec(header);
  if (!match || size === 0 || (!match[1] && !match[2])) return null;
  const from = match[1] ? Number(match[1]) : Math.max(0, size - Number(match[2]));
  const to = match[1] && match[2] ? Math.min(size - 1, Number(match[2])) : size - 1;
  return Number.isSafeInteger(from) && from >= 0 && from <= to && to < size ? {from, to} : null;
}

async function download(active, file, req, res) {
  const fd = await fsp.open(file.filename, "r").catch(() => null);
  if (!fd) throw new RequestError(404, "源文件已移动");
  let watching = false;
  try {
    const stat = await fd.stat();
    if (stat.size !== file.size || stat.mtimeMs !== file.mtime) throw new RequestError(409, "源文件已更改，请重新分享");
    const etag = `"${file.id}"`;
    const range = req.headers.range && (!req.headers["if-range"] || req.headers["if-range"] === etag)
      ? byteRange(req.headers.range, file.size) : undefined;
    if (range === null) {
      res.writeHead(416, {"Content-Range": `bytes */${file.size}`});
      return res.end();
    }
    const {from, to} = range || {from: 0, to: file.size - 1};
    const length = to - from + 1;
    res.setHeader("Accept-Ranges", "bytes");
    res.setHeader("ETag", etag);
    res.setHeader("Content-Disposition", disposition(file.name));
    res.setHeader("Content-Type", "application/octet-stream");
    res.setHeader("Content-Length", length);
    if (range) res.setHeader("Content-Range", `bytes ${from}-${to}/${file.size}`);
    res.writeHead(range ? 206 : 200);
    if (req.method === "HEAD") return res.end();
    if (!length) {
      file.status = "done";
      return res.end();
    }
    watching = true;
    file.connections = (file.connections || 0) + 1;
    if (file.connections === 1) file.offset = from;
    file.status = "active";
    const stream = fd.createReadStream({start: from, end: to, autoClose: false});
    stream.on("data", () => {
      active.lastSeen = Date.now();
      file.offset = Math.max(file.offset, from + stream.bytesRead);
    });
    await pipeline(stream, res);
    if (res.writableFinished && to === file.size - 1) file.status = "done";
  } finally {
    if (watching) {
      file.connections--;
      if (!file.connections && file.status === "active") file.status = "paused";
    }
    await fd.close().catch(() => {});
  }
}

async function api(active, admin, route, req, res) {
  const method = req.method;
  if (admin && route.startsWith("/discovery/")) {
    if (!discovery) throw new RequestError(503,"自动发现暂不可用");
    const fields = method === "POST" ? await readJson(req) : {};
    if (route === "/discovery/network" && method === "POST") {
      if (session || joinedShare || joining || discovery.pair) throw new RequestError(409,"请先结束当前分享或连接");
      const adapter = interfaces().find(item => item.address === fields.address);
      if (!adapter) throw new RequestError(400,"请选择可用网络");
      await selectDiscoveryAdapter(adapter);
    } else if (route === "/discovery/mode" && method === "POST") {
      if (!session) throw new RequestError(409,"请先开启分享");
      if (typeof fields.enabled !== "boolean") throw new RequestError(400,"无效操作");
      if (fields.enabled && !discovery.snapshot().ready) throw new RequestError(503,"自动发现暂不可用");
      discovery.makeDiscoverable(fields.enabled);
    } else if (route === "/discovery/trusted-visibility" && method === "POST") {
      if (typeof fields.enabled !== "boolean") throw new RequestError(400,"无效操作");
      discovery.setTrustedDiscovery(fields.enabled);
    } else if (route === "/discovery/connect" && method === "POST") {
      if (updateInProgress()) throw new RequestError(409,"正在更新，请稍候");
      if (session || joinedShare || joining || changingSession || discovery.pair) throw new RequestError(409,"请先结束当前分享或连接");
      if (!discovery.devices.has(fields.id)) throw new RequestError(404,"设备已离线");
      discoveryError = "";
      void discovery.outgoing(fields.id).catch(() => {discoveryError = "连接未完成，请重新连接";});
    } else if (route === "/discovery/confirm" && method === "POST") {
      discovery.confirm(fields.id,fields.trust);
    } else if (route === "/discovery/cancel" && method === "POST") {
      discovery.cancel(fields.id,fields.block);
    } else if (route === "/discovery/manage" && method === "POST") {
      if (!["revoke","block","unblock"].includes(fields.action)) throw new RequestError(400,"无效操作");
      discovery.manage(fields.id,fields.action);
    } else throw new RequestError(404,"找不到发现操作");
    return json(res,200,state(session,true));
  }
  if (admin && route === "/settings" && method === "GET") return json(res, 200, settingsView());
  if (admin && route === "/settings" && method === "POST") return json(res, 200, saveSettings(await readJson(req)));
  if (admin && route === "/settings/directory" && method === "POST") {
    if (choosing) throw new RequestError(409,"正在选择文件，请稍候");
    choosing = true;
    try {
      const {stdout} = await runWindowsHelper(["--choose-folder",String(desktopWindowPid || 0),inbox()],600000);
      const selected = JSON.parse(stdout);
      return json(res,200,selected ? {...saveSettings({receiveDirectory:selected}),changed:true} : {...settingsView(),changed:false});
    } finally { choosing = false; }
  }
  if (admin && route === "/update/check" && method === "GET") return json(res, 200, await checkUpdate());
  if (admin && route === "/update/install" && method === "POST") {
    const {version} = await readJson(req);
    const job = startUpdate();
    json(res, 202, {update: updateView()});
    void installUpdate(version, job);
    return;
  }
  if (admin && route === "/update/cancel" && method === "POST") {
    const {id} = await readJson(req);
    if (desktopUpdate?.id === id && ["checking", "downloading", "verifying"].includes(desktopUpdate.phase)) {
      desktopUpdate.phase = "cancelling";
      desktopUpdate.controller.abort();
    }
    return json(res, 200, {update: updateView()});
  }
  if (route === "/state" && method === "GET") {
    if (!admin && active && !active.closing) recordDevice(active, req);
    return json(res, 200, state(active, admin));
  }
  if (admin && route === "/join/address" && method === "POST") {
    const fields = await readJson(req);
    await connectByAddress(fields?.address,fields?.network);
    return json(res,200,state(null,true));
  }
  if (admin && route === "/join/leave" && method === "POST") {
    await leaveJoinedShare((await readJson(req))?.client);
    return json(res,200,state(null,true));
  }
  const receiveGuestFile = admin && method === "POST" && /^\/join\/receive\/([a-f0-9]{32})$/.exec(route);
  if (receiveGuestFile) return json(res,200,await receiveJoinedFile(receiveGuestFile[1],await readJson(req),res));
  if (admin && route === "/start" && method === "POST") {
    const options = await readJson(req);
    const showQr = options?.qr === true;
    await beginShare(options?.address,true,showQr);
    const started = session;
    await selectDiscoveryAdapter(started.adapter);
    stillActive(started);
    return json(res, 200, state(started, true));
  }
  if (admin && route === "/browser-decision" && method === "POST") {
    const {id, decision} = await readJson(req);
    if (!active || !id || pendingBrowser(active)?.id !== id || !["allow","deny"].includes(decision)) {
      throw new RequestError(410,"加入申请已失效");
    }
    const item = active.browserRequest;
    if (decision === "allow") await enableQr(active);
    stillActive(active);
    if (pendingBrowser(active)?.id !== id) throw new RequestError(410,"加入申请已失效");
    item.decision = decision;
    return json(res,200,{ok:true});
  }
  if (admin && route === "/qr-enable" && method === "POST") {
    await enableQr(session);
    return json(res,200,state(session,true));
  }
  if (admin && route === "/end" && method === "POST") {
    await endShare();
    return json(res, 200, state(null, true));
  }
  if (admin && route === "/folder" && method === "POST") {
    const directory = inbox();
    await fsp.mkdir(directory, {recursive: true});
    await openInExplorer(directory,false);
    return json(res, 200, {path: directory});
  }
  if (!active) throw new RequestError(410, "分享未开启");
  stillActive(active);
  if (!admin && route === "/leave" && method === "POST") {
    removeDevice(active,req);
    return json(res,200,{left:true});
  }
  if (route === "/messages" && (method === "GET" || method === "POST")) {
    const owner = messageOwner(active, req, admin);
    if (method === "GET") return json(res, 200, {messages: [...active.messages.values()].map(message => messageView(message, owner))});
    return json(res, 200, {message: await sendMessage(active, req, admin, owner)});
  }
  const incoming = admin && method === "POST" && /^\/incoming\/([a-f0-9]{32})\/(accept|reject)$/.exec(route);
  if (incoming) return json(res, 200, await tracked(active, decideIncoming(active, incoming[1], incoming[2] === "accept")));
  const reveal = admin && method === "POST" && /^\/reveal\/([a-f0-9]{32})$/.exec(route);
  if (reveal) {
    const file = active.files.get(reveal[1]);
    if (!file || file.kind !== "in" || file.status !== "done") throw new RequestError(404,"这条记录没有已接收的文件");
    const stat = await fsp.stat(file.filename).catch(error => {
      if (error.code === "ENOENT" || error.code === "ENOTDIR") return null;
      throw error;
    });
    if (!stat?.isFile()) throw new RequestError(404,"文件已移动或删除，可从接收目录查看");
    await openInExplorer(file.filename,true);
    return json(res,200,{path:file.filename});
  }
  if (admin && route === "/pick" && method === "POST") {
    if (choosing) throw new RequestError(409, "文件选择窗口已打开");
    choosing = true;
    try {
      const filenames = headless ? (await readJson(req)).paths : await pickFiles();
      return json(res, 200, {files: await offerPaths(active, filenames)});
    } finally {
      choosing = false;
    }
  }
  if (route === "/upload" && method === "POST") {
    const fields = await readJson(req);
    stillActive(active);
    const file = await tracked(active, reserveUpload(active, fields, admin ? "stage" : "in"));
    return json(res, 200, fileView(file));
  }
  const match = /^\/(upload|download)\/([a-f0-9]{32})$/.exec(route);
  const file = match && active.files.get(match[2]);
  if (file && match[1] === "upload" && method === "PUT" && (admin ? file.kind === "stage" || file.kind === "out" : file.kind === "in")) {
    return json(res, 200, await tracked(active, acceptChunk(active, file, req)));
  }
  if (!admin && file?.kind === "out" && match[1] === "download" && ["GET", "HEAD"].includes(method)) {
    return tracked(active, download(active, file, req, res));
  }
  throw new RequestError(404, "找不到文件或操作");
}

async function lanRequest(active, req, res) {
  const {address, netmask} = active.adapter;
  const internal = active.secure && req.headers.host === active.host && req.socket.remoteAddress === "127.0.0.1";
  const publicHost = active.secure ? active.publicHost : active.host;
  if (!internal && (req.headers.host !== publicHost || (ipv4(req.socket.remoteAddress) & ipv4(netmask)) !== (ipv4(address) & ipv4(netmask)))) {
    throw new RequestError(403, "仅允许当前局域网设备连接");
  }
  const route = req.url.split("?")[0];
  const prefix = "/s/" + active.key;
  if (route === prefix || route.startsWith(prefix + "/api/")) {
    if (!active.closing) active.lastSeen = Date.now();
    if (route === prefix && serveAsset(req, res, "/")) return;
    const operation = route.slice(prefix.length + 4);
    if (active.closing) {
      if (operation === "/state" && req.method === "GET") return json(res, 200, await active.ended);
      req.resume();
      throw new RequestError(410, "分享已结束");
    }
    return api(active, false, operation, req, res);
  }
  if (route !== "/" && serveAsset(req, res, route)) return;
  throw new RequestError(404, "分享链接无效");
}

async function main() {
  if (!process.env.LAN_SHARE_DISCOVERY_DISABLED) {
    try {
      discovery = new Discovery(settingsDirectory,() => settings.nickname || "我的电脑",{
        hosting,openHost:nativeShare,openClient:openJoinedShare,
      });
      void selectDiscoveryAdapter(preferredInterface());
    } catch (error) { console.error("自动发现初始化失败",error.message); }
  }
  const control = listener((req, res) => {
    if (req.headers.host !== `127.0.0.1:${control.address().port}`) throw new RequestError(403, "此页面仅供本机管理");
    const route = req.url.split("?")[0];
    if (serveAsset(req, res, route)) return;
    const guest = joinedShare;
    if (guest && (route === guest.path || route.startsWith(guest.path+"/api/"))) return joinedRequest(guest,req,res,route);
    if (!route.startsWith("/api/") || req.headers.authorization !== "Bearer " + adminKey) {
      throw new RequestError(403, "无法访问管理页面");
    }
    return api(session, true, route.slice(4), req, res);
  });
  await bind(control, 0, "127.0.0.1");
  const url = `http://127.0.0.1:${control.address().port}/#${adminKey}`;
  let stopping = false;
  async function shutdown() {
    if (stopping) return;
    stopping = true;
    control.close();
    control.closeAllConnections();
    discovery?.close();
    leaveJoinedShare();
    try { await endShare(); }
    finally { process.exit(0); }
  }
  for (const signal of ["SIGINT", "SIGTERM"]) process.once(signal, shutdown);
  if (desktopWindow) {
    try { await runDesktopWindow(url); }
    finally { await shutdown(); }
    return;
  }
  console.log(url);
  console.log("局域网分享正在运行。关闭此窗口将结束分享。");
  if (launchBrowser) {
    const launcher = spawn("rundll32.exe", ["url.dll,FileProtocolHandler", url], {stdio: "ignore", detached: true, windowsHide: true});
    launcher.on("error", () => console.error("请在浏览器中打开上面的本机地址。"));
    launcher.unref();
  }
}

main().catch(error => {
  console.error("无法启动局域网分享", error.message);
  process.exit(1);
});
