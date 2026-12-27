(() => {
  const host = document.getElementById("app");
  const settingsPage = document.getElementById("settings-page");
  const picker = document.getElementById("file-picker");
  const dialog = document.getElementById("modal");
  const notice = document.getElementById("notice");
  const prefix = location.pathname === "/" ? "" : location.pathname;
  const mobile = Boolean(prefix);
  const desktopGuest = prefix.startsWith("/j/");
  const android = mobile && navigator.userAgent.includes("LanShareAndroid/");
  const nativeDownloads = android && navigator.userAgent.includes("LanShareNativeDownloads/1");
  const nativeReconnect = android && navigator.userAgent.includes("LanShareNativeReconnect/1");
  const nativeLeave = android && navigator.userAgent.includes("LanShareNativeLeave/1");
  const announcedHost = navigator.userAgent.match(/LanShareHostName\/([^\s]+)/)?.[1];
  const nativeOpenFiles = android && navigator.userAgent.includes("LanShareNativeOpenFiles/1");
  const nativeMessages = android && navigator.userAgent.includes("LanShareNativeMessages/1");
  const nativeSentFiles = new Map();
  const localFileToken = /^[0-9a-f]{32}$/;
  const escaped = {"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"};
  const safe = text => String(text).replace(/[&<>"']/g, char => escaped[char]);
  const icons = {
    qr:'<path d="M3 9V4h5m8 0h5v5m0 6v5h-5m-8 0H3v-5M7 12h10"/>',
    code:'<path d="M3 3h6v6H3zm12 0h6v6h-6zM3 15h6v6H3zm12 0h2v2h-2zm4 4h2v2h-2z"/>',
    phone:'<rect x="7" y="3" width="10" height="18" rx="2"/><path d="M11 17h2"/>',
    monitor:'<rect x="3" y="4" width="18" height="13" rx="2"/><path d="M8 21h8m-4-4v4"/>',
    devices:'<rect x="2" y="4" width="14" height="10" rx="1.5"/><path d="M6 18h6m-3-4v4"/><rect x="18" y="9" width="4" height="9" rx="1"/><path d="M19.5 16h1"/>',
    ethernet:'<rect x="4" y="5" width="16" height="12" rx="2"/><path d="M8 5v4m4-4v4m4-4v4M12 17v4m-4 0h8"/>',
    chevron:'<path d="m9 6 6 6-6 6"/>',
    down:'<path d="m6 9 6 6 6-6"/>',
    back:'<path d="m12 5-7 7 7 7m-7-7h14"/>',
    exchange:'<path d="M4 8h16m-4-4 4 4-4 4M20 16H4m4-4-4 4 4 4"/>',
    info:'<circle cx="12" cy="12" r="9"/><path d="M12 11v5m0-9h.01"/>',
    lock:'<rect x="6" y="11" width="12" height="10" rx="2"/><path d="M8 11V7a4 4 0 0 1 8 0v4m-4 4v2"/>',
    search:'<circle cx="10.5" cy="10.5" r="5.5"/><path d="m15 15 5 5"/>',
    link:'<path d="m10 14 4-4m-5 6-2 2a3.5 3.5 0 0 1-5-5l4-4a3.5 3.5 0 0 1 5 0m4-1 2-2a3.5 3.5 0 0 1 5 5l-4 4a3.5 3.5 0 0 1-5 0" transform="translate(1.14 1.14) scale(.9)"/>',
    unlinked:'<path d="M8 10H5a3 3 0 0 0 0 6h4a3 3 0 0 0 2-1m5-5h3a3 3 0 0 1 0 6h-4a3 3 0 0 1-2-1M12 4v3m-4-2 1.5 2M16 5l-1.5 2"/>',
    more:'<path d="M5 12h.01m6.99 0h.01m6.99 0h.01" stroke-width="3"/>',
    wifi:'<path d="M3 8a15 15 0 0 1 18 0M6 12a10 10 0 0 1 12 0m-9 4a5 5 0 0 1 6 0m-3 4h.01"/>',
    send:'<path d="M4 12 20 4l-5 16-4-7-7-1zm7 1 9-9"/>',
    x:'<path d="m6 6 12 12M18 6 6 18"/>',
    upload:'<path d="M12 16V4m-4 4 4-4 4 4M4 16v3a1 1 0 0 0 1 1h14a1 1 0 0 0 1-1v-3"/>',
    tray:'<path d="M3 14h5l2 3h4l2-3h5m-18 0 3-7h12l3 7v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1z"/>',
    end:'<path d="M10 17H5V7h5m5 2 3 3-3 3m-6-3h9"/>',
    folder:'<path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/>',
    file:'<path d="M6 3h7l5 5v13H6zm7 0v6h5m-9 4h6m-6 4h5"/>',
    video:'<rect x="3" y="5" width="18" height="14" rx="2"/><path d="m10 9 5 3-5 3z"/>',
    image:'<rect x="3" y="4" width="18" height="16" rx="2"/><path d="m3 17 5-5 4 4 4-6 5 5m-13-6h.01"/>',
    archive:'<rect x="4" y="4" width="16" height="16" rx="2"/><path d="M10 4v6h4V4m-4 11h4"/>',
    check:'<path d="m5 12 4 4L19 6"/>',
    copy:'<rect x="8" y="8" width="12" height="12" rx="2"/><path d="M16 8V6a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2h2"/>',
    update:'<path d="M20 7v5h-5M4 17v-5h5M5.9 7a7 7 0 0 1 11.8-1L20 9M4 15l2.3 3A7 7 0 0 0 18 17"/>',
    settings:'<path d="M4 7h16M4 17h16"/><circle cx="9" cy="7" r="2.5" fill="var(--surface)"/><circle cx="15" cy="17" r="2.5" fill="var(--surface)"/>',
  };
  const icon = name => `<svg class="icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${icons[name]}</svg>`;
  const appTitle = '<h1><img src="/icon.svg" width="32" height="32" alt="">局域网分享</h1>';
  const tile = name => `<span class="tile">${icon(name)}</span>`;
  const button = (label, action, options = {}) => {
    const {type = "", glyph = "", iconOnly = false, value = "", pressed, expanded, disabled = false} = options;
    const accessibleName = iconOnly ? ` aria-label="${label}"${mobile ? "" : ` title="${label}"`}` : "";
    return `<button type="button" class="${type}${iconOnly ? " icon-button" : ""}" data-action="${action}" data-value="${value}"${accessibleName}${typeof pressed === "boolean" ? ` aria-pressed="${pressed}"` : ""}${typeof expanded === "boolean" ? ` aria-expanded="${expanded}" aria-controls="qr-box"` : ""}${disabled ? " disabled" : ""}>${glyph ? icon(glyph) : ""}${iconOnly ? "" : label}</button>`;
  };

  const jobByKey = new Map();
  const downloadClicks = new Map();
  const desktopReceived = new Map();
  const chunkSize = 4 * 1024 * 1024;
  const clientKey = randomKey();
  let browserKey = clientKey;
  try {
    browserKey = localStorage.getItem("lan-share-client") || clientKey;
    localStorage.setItem("lan-share-client", browserKey);
  } catch (error) {}
  let adminKey = "";
  if (!mobile || desktopGuest) {
    adminKey = location.hash.slice(1) || sessionStorage.getItem("lan-share-admin") || "";
    if (location.hash) {
      sessionStorage.setItem("lan-share-admin", adminKey);
      history.replaceState(null, "", "/");
    }
  }
  let current = {active: false, files: [], addresses: []};
  let receivedState = false;
  let networkDown = false;
  let terminal = false;
  let sessionEnded = false;
  let polling = false;
  let qrOpen = null;
  let joinOptionsOpen = false;
  let discoveryGuideOpen = false;
  let choosingNative = false;
  let uploadsRunning = 0;
  let tab = "receive";
  let signature = "";
  let noticeTime;
  let messageFeedbackTime;
  let dragDepth = 0;
  let availableUpdate = null;
  let checkingUpdate = false;
  let watchedUpdate;
  let settingsCategory = "transfer";
  let settingsData = null;
  let settingsSaving = false;
  let settingsFeedbackTime;
  let settingsNetworkExpanded = false;
  let homeScroll = 0;
  let homeMessageScroll = 0;
  let joiningPage = desktopJoinReturn();
  let guestMenuOpen = false;
  let guestLeaving = false;
  let guestLeft = false;
  let joinSearching = false;
  let joinSearchTimer;
  let joinAddressOpen = false;
  let joinAddress = "";
  let joinAddressError = "";
  let joinAddressSending = false;
  let trustManagement = false;
  let trustTab = "trusted";
  let trustQuery = "";
  let pairingDialog = "";
  let pairingConfirming = "";
  let textSession = "";
  let messageList = [];
  let messageDraft = "";
  let messageAttempt = null;
  let messageSending = false;
  let readMessageIds = new Set();
  let joinedMessageCount = 0;
  let unreadMessages = 0;
  let readFileIds = new Set();
  let unreadFiles = 0;
  const nativeIdentity = navigator.userAgent.match(/LanShareDeviceId\/([a-f0-9]{24})\b/);
  const messageClient = nativeIdentity?.[1] || (/^[a-f0-9]{24}$/.test(browserKey) ? browserKey : clientKey);
  const deviceKind = android ? "android-app" : /Android/i.test(navigator.userAgent) ? "android-web" : /iPhone|iPad|iPod/i.test(navigator.userAgent) ? "ios" : /Windows|Macintosh|Linux/i.test(navigator.userAgent) ? "computer" : "browser";
  const deviceKinds = {"android-app":"安卓应用", "android-web":"安卓浏览器",ios:"iPhone / iPad",computer:"电脑浏览器",browser:"浏览器"};
  let messageNickname = "";
  try {
    const encoded = navigator.userAgent.match(/LanShareName\/([^\s]*)/);
    messageNickname = encoded ? decodeURIComponent(encoded[1]) : localStorage.getItem("lan-share-nickname") || "";
  } catch (error) {}
  let largestViewport = 0;
  let viewportWidth = 0;
  host.classList.toggle("mobile", mobile);
  host.classList.toggle("desktop-guest", desktopGuest);
  document.documentElement.classList.toggle("desktop-mode", !mobile || desktopGuest);

  function desktopJoinReturn() {
    if (mobile || !sessionStorage.getItem("lan-share-return-to-join")) return false;
    sessionStorage.removeItem("lan-share-return-to-join");
    return true;
  }

  function sharingDeviceName() {
    const name = current.hostName?.trim();
    let fallback = "";
    try { if (announcedHost) fallback = decodeURIComponent(announcedHost); } catch {}
    return name || fallback || (current.peer ? "安卓手机" : "Windows 电脑");
  }

  const androidPage = "https://bsxucome.github.io/lan-share/";
  const iosBrowser = /iPhone|iPad|iPod/.test(navigator.userAgent) ||
    (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1);

  function desktopGuestMenu() {
    return `<div class="guest-menu-anchor">
      <button type="button" class="quiet icon-button guest-more" data-action="guest-menu"
        aria-controls="guest-menu" aria-expanded="false" aria-label="更多" title="更多">${icon("more")}</button>
      <div class="guest-menu" id="guest-menu" hidden>
        ${button("扫码下载安卓版","android-qr",{type:"guest-menu-item",glyph:"devices"})}
      </div></div>`;
  }

  function guestControls(downloads) {
    if (desktopGuest) return downloads;
    const name = safe(sharingDeviceName());
    const connected = current.active && !networkDown && !terminal;
    return `<div class="guest-menu-anchor">
      <button type="button" class="session-state guest-device-button${connected ? " connected" : ""}" data-action="guest-menu" data-value=""
        aria-controls="guest-menu" aria-expanded="false" aria-label="分享设备：${name}"><i class="guest-status-dot" aria-hidden="true"></i>
        <span>${name}</span>${icon("down")}</button>
      <div class="guest-menu" id="guest-menu" hidden>
        <div class="guest-menu-heading"><span>${connected ? "当前分享来自" : "上次分享来自"}</span><strong>${name}</strong></div>
        ${button("下载记录","downloads",{type:"guest-menu-item",glyph:"folder"})}
        ${!android && !iosBrowser ? `<a class="guest-menu-item android-link" href="${androidPage}"
          target="_blank" rel="noopener noreferrer">${icon("devices")}下载安卓版</a>` : ""}
        ${!guestLeft ? button("退出分享","guest-leave",{type:"guest-menu-item guest-menu-leave",glyph:"end"}) : ""}
      </div></div>`;
  }

  function setGuestMenu(open, returnFocus = false) {
    const control = host.querySelector('[data-action="guest-menu"]');
    const menu = host.querySelector("#guest-menu");
    guestMenuOpen = Boolean(open && menu);
    if (control && menu) {
      menu.hidden = !guestMenuOpen;
      control.setAttribute("aria-expanded",String(guestMenuOpen));
      if (returnFocus) control.focus({preventScroll:true});
    }
  }

  function randomKey() {
    return Array.from(crypto.getRandomValues(new Uint8Array(12)), byte => byte.toString(16).padStart(2, "0")).join("");
  }
  function wait(ms) {
    return new Promise(resolve => setTimeout(resolve, ms));
  }
  function showNotice(message) {
    clearTimeout(noticeTime);
    notice.value = message;
    notice.hidden = false;
    noticeTime = setTimeout(() => { notice.hidden = true; }, 3500);
  }
  async function api(route, method = "GET", payload, custom = {}) {
    const headers = {...custom};
    if (!mobile) headers.Authorization = "Bearer " + adminKey;
    if (payload !== undefined && !(payload instanceof Blob)) {
      headers["Content-Type"] = "application/json";
      payload = JSON.stringify(payload);
    }
    const controller = typeof AbortController === "function" ? new AbortController() : null;
    let timeout;
    try {
      const expired = new Promise((resolve,reject) => {
        timeout = setTimeout(() => {
          if (controller) controller.abort();
          reject(new Error("连接超时"));
        }, route === "/pick" || route === "/settings/directory" ? 900000 : 18000);
      });
      const request = fetch(prefix + "/api" + route, {method,headers,body:payload,cache:"no-store",
        signal:controller ? controller.signal : undefined});
      const response = await Promise.race([request,expired]);
      const data = await response.json();
      if (!response.ok) throw Object.assign(new Error(data.error || "操作失败"), {status:response.status, offset:data.offset});
      return data;
    } finally {
      clearTimeout(timeout);
    }
  }

  function sizeText(size) {
    if (size < 1024) return size + " B";
    if (size < 1024 ** 2) return (size / 1024).toFixed(1) + " KB";
    if (size < 1024 ** 3) return (size / 1024 ** 2).toFixed(1) + " MB";
    return (size / 1024 ** 3).toFixed(2) + " GB";
  }

  function showProgress(file) {
    return !["done","pending","accepted","rejected"].includes(file.status) && (file.kind !== "out" || file.status !== "ready");
  }

  function wantedDownload(file) {
    return mobile && !terminal && file.kind === "out" &&
      (desktopGuest ? !desktopReceived.has(file.id) : file.status !== "done") && !downloadClicks.has(file.id);
  }

  function fileGlyph(name) {
    if (/\.(mp4|mov|mkv|webm|avi|m4v|3gp)$/i.test(name)) return "video";
    if (/\.(png|jpe?g|heic|gif|webp|bmp|avif)$/i.test(name)) return "image";
    if (/\.(zip|7z|rar|tar|gz)$/i.test(name)) return "archive";
    return "file";
  }

  function row(file) {
    const desktop = !mobile;
    const sentToken = nativeSentFiles.get(file.id);
    const ownUpload = mobile ? file.kind === "in" : file.kind === "stage";
    const hasJob = [...jobByKey.values()].some(job => job.id === file.id);
    let action = "";
    if (desktopGuest && desktopReceived.has(file.id)) {
      action = button("打开接收目录","join-folder",{type:"quiet",glyph:"folder",iconOnly:true});
    } else if (desktopGuest && downloadClicks.has(file.id)) {
      action = '<span class="meta">接收中…</span>';
    } else if (file.status === "rejected") {
      action = '<span class="meta rejected">已拒绝</span>';
    } else if (file.status === "pending") {
      if (desktop) action = `<div class="incoming-actions">${button("拒绝","reject-incoming",{value:file.id})}${button("接收","accept-incoming",{type:"primary",value:file.id})}</div>`;
      else action = `<span class="meta">${terminal ? "未接收" : "等待对方接收"}</span>`;
    } else if (file.status === "accepted") {
      action = mobile && !terminal && !hasJob ? button("重选续传","select",{value:file.id}) : `<span class="meta">${terminal ? "已中断" : "等待发送"}</span>`;
    } else if (wantedDownload(file)) {
      action = button(file.status === "paused" ? "继续" : android ? "接收" : "下载", "download",
        {type:"soft", value:file.id, disabled:networkDown});
    } else if (desktop && file.status === "ready") {
      action = '<span class="meta">待接收</span>';
    } else if (file.status === "done") {
      if (desktop && file.kind === "in") {
        action = button("在资源管理器中定位文件","reveal",{glyph:"folder",iconOnly:true,value:file.id});
      } else if (nativeOpenFiles && (file.kind === "out" || sentToken)) {
        action = file.kind === "out" ? button("打开","open-received",{value:file.id})
          : button("打开","open-sent",{value:sentToken});
      } else {
        action = `<span class="success" role="img" aria-label="已传输">${icon("check")}</span>`;
      }
    } else if (mobile && terminal) {
      action = file.status === "ready" ? '<span class="meta">未接收</span>' : '<span class="meta">已中断</span>';
    } else if (file.status === "paused" && ownUpload && !hasJob) {
      action = button("重选续传", "select", {value:file.id});
    }
    return `<li class="record" data-file="${file.id}">
      ${tile(fileGlyph(file.name))}<div><strong>${safe(desktopReceived.get(file.id) || file.name)}</strong><span class="size">${sizeText(file.size)}</span></div>
      ${action}
      ${(!mobile || !terminal) && showProgress(file) ? `<div class="progress-row">
        <div class="meter" role="progressbar" aria-label="${safe(file.name)}" aria-valuemin="0" aria-valuemax="100" aria-valuenow="0"><i></i></div>
        <span class="progress-text"></span>
      </div>` : ""}
    </li>`;
  }

  function list(files, empty) {
    return files.length ? `<ul class="list">${files.map(row).join("")}</ul>` : `<p class="empty">${tile("tray")}${empty}</p>`;
  }

  function historyGroup(kind, title, files) {
    const heading = "history-" + kind;
    return `<section class="history-group history-${kind}" aria-labelledby="${heading}">
      <div class="history-band"><h4 id="${heading}">${title}</h4></div>
      ${list(files,"暂无" + title + "记录")}
    </section>`;
  }

  function qr(value, label = "局域网连接二维码") {
    if (!value || !window.qrcodegen) return "";
    const code = qrcodegen.QrCode.encodeText(value, qrcodegen.QrCode.Ecc.MEDIUM);
    const quiet = 4;
    const size = code.size + quiet * 2;
    let drawing = "";
    for (let y = 0; y < code.size; y++) {
      for (let x = 0; x < code.size; x++) {
        if (code.getModule(x,y)) drawing += `M${x + quiet} ${y + quiet}h1v1h-1z`;
      }
    }
    return `<svg class="qr" viewBox="0 0 ${size} ${size}" role="img" aria-label="${safe(label)}"><path fill="currentColor" shape-rendering="crispEdges" d="${drawing}"/></svg>`;
  }

  function networkName(label) {
    const wifi = /^(?:WLAN|Wi[\s-]?Fi|无线网络连接)(?:\s+(\d+))?$/i.exec(label);
    return wifi ? "Wi-Fi" + (wifi[1] ? " " + wifi[1] : "") : label;
  }

  function networkGlyph(name) {
    return /^Wi-Fi(?: \d+)?$/.test(name) ? "wifi" : "ethernet";
  }

  function sortedNetworks() {
    return current.addresses.map(entry => ({...entry, name:networkName(entry.label)}))
      .sort((a,b) => Number(networkGlyph(b.name) === "wifi") - Number(networkGlyph(a.name) === "wifi"));
  }

  function syncNetworkPicker(selector) {
    const selected = selector?.selectedOptions[0];
    if (!selected) return;
    const field = selector.closest(".network-picker");
    field.querySelector(".network-name").textContent = selected.dataset.name;
    field.querySelector(".network-address").textContent = selected.value;
    field.querySelector(".network-symbol").innerHTML = icon(networkGlyph(selected.dataset.name));
  }

  function unreadTab(label, value, count, description) {
    const badge = count ? `<span class="tab-unread ${value === "messages" ? "message-unread" : "receive-unread"}" role="img" aria-label="${count} ${description}">${count > 99 ? "99+" : count}</span>` : "";
    return button(`<span class="tab-badge-label">${label}${badge}</span>`,"tab", {value,pressed:value === "records" ? tab !== "messages" : tab === value});
  }

  function messageRows() {
    const groups = [];
    const legacySenders = new Map();
    for (const message of messageList) {
      const identity = message.own ? "self" : message.ip;
      if (!legacySenders.has(identity)) legacySenders.set(identity, legacySenders.size + 1);
      const sender = Number.isSafeInteger(message.sender) ? message.sender : legacySenders.get(identity);
      const name = message.name || (message.own ? "我" : `设备 ${String(sender).padStart(2,"0")}`);
      const previous = groups[groups.length-1];
      if (previous && previous.sender === sender && previous.name === name && previous.ip === message.ip && previous.own === message.own) previous.messages.push(message);
      else groups.push({sender,name,ip:message.ip,own:message.own,messages:[message]});
    }
    return groups.map(group => {
      const avatarName = mobile && group.own ? messageNickname || `设备 ${String(group.sender).padStart(2,"0")}` : group.name;
      const mark = avatarName === "我的电脑" ? "PC" : avatarName === "分享手机" || /^设备 \d+$/.test(avatarName)
        ? String(group.sender).padStart(2,"0") : Array.from(avatarName)[0]?.toUpperCase() || "?";
      const color = group.sender === 0 ? 0 : (group.sender - 1) % 7 + 1;
      return `<div class="message-row${group.own ? " own" : ""}" data-sender="${group.sender}">
        ${mobile && group.own ? `<button type="button" class="message-avatar" data-action="nickname" data-value="" data-color="${color}" aria-label="修改我的昵称">${safe(mark)}</button>` : `<span class="message-avatar" data-color="${color}" aria-hidden="true">${safe(mark)}</span>`}
        <div class="message-content"><div class="message-sender"><strong>${safe(group.own ? "我" : group.name)}</strong><span class="message-ip">${safe(group.ip)}</span></div>
        ${group.messages.map(message => `<div class="message-bubble-row"><div class="message-bubble" data-message-id="${safe(message.id)}">${safe(message.text)}</div>
        ${button("复制消息","copy-message",{type:"quiet",glyph:"copy",iconOnly:true,value:safe(message.id)})}</div>`).join("")}</div></div>`;
    }).join("");
  }

  function messageView() {
    const rows = messageRows();
    const disabled = !current.active || networkDown || terminal;
    return `<div class="message-panel"><div class="message-list" role="log" aria-label="文本消息">${rows || '<p class="message-empty">暂无消息</p>'}</div>
      <div class="message-composer"><textarea id="message-text" aria-label="文本消息" placeholder="输入或粘贴文本" maxlength="4000"${disabled ? " disabled" : ""}>${safe(messageDraft)}</textarea>
      ${mobile ? button("发送消息","message-send",{type:"primary send-message",glyph:"send",iconOnly:true,disabled:disabled || messageSending || !messageDraft.trim()}) : button("发送","message-send",{type:"primary",disabled:disabled || messageSending || !messageDraft.trim()})}</div><div class="message-feedback" role="status"></div></div>`;
  }

  function syncMessageSession(state) {
    const key = state.active ? (mobile ? prefix : state.shareId || state.url) : "";
    if (key === textSession) return;
    if (!key) {
      try { sessionStorage.removeItem("lan-share-read-messages"); } catch {}
    }
    textSession = key;
    messageList = [];
    messageDraft = "";
    messageAttempt = null;
    messageSending = false;
    readMessageIds = new Set();
    // The first state response records the join boundary before fetching the message history.
    joinedMessageCount = mobile && Number.isSafeInteger(state.messageCount) ? state.messageCount : 0;
    unreadMessages = 0;
    readFileIds = new Set();
    unreadFiles = 0;
    if (key) {
      let checkpoint;
      try { checkpoint = JSON.parse(sessionStorage.getItem("lan-share-read-messages")); } catch {}
      if (checkpoint?.key === key) {
        if (Array.isArray(checkpoint.ids)) readMessageIds = new Set(checkpoint.ids);
        joinedMessageCount = Number.isSafeInteger(checkpoint.joinedMessageCount) ? checkpoint.joinedMessageCount : 0;
        if (Array.isArray(checkpoint.fileIds)) readFileIds = new Set(checkpoint.fileIds);
      } else if (mobile) {
        for (const file of state.files) if (file.kind === "out") readFileIds.add(file.id);
      }
      saveReadCheckpoint();
    }
    if (tab === "messages") tab = mobile ? "receive" : "records";
  }

  function saveReadCheckpoint() {
    if (!textSession) return;
    try { sessionStorage.setItem("lan-share-read-messages", JSON.stringify({key:textSession, ids:[...readMessageIds], joinedMessageCount, fileIds:[...readFileIds]})); }
    catch {}
  }

  function markMessagesRead() {
    unreadMessages = 0;
    const previousCount = readMessageIds.size;
    for (const message of messageList) if (!message.own) readMessageIds.add(message.id);
    if (readMessageIds.size !== previousCount) saveReadCheckpoint();
  }

  async function refreshMessages(state) {
    if (!state.active || !Number.isSafeInteger(state.messageCount) || state.messageCount === messageList.length) return;
    const key = textSession;
    const {messages} = await api("/messages?client=" + messageClient);
    if (!current.active || key !== textSession || !Array.isArray(messages)) return;
    messageList = messages;
    if (tab === "messages" && !document.hidden && settingsPage.hidden) markMessagesRead();
    else unreadMessages = messages.slice(joinedMessageCount).filter(message => !message.own && !readMessageIds.has(message.id)).length;
  }

  function receiveTabActive() { return mobile ? tab === "receive" : tab !== "messages"; }

  function markReceivedFilesRead() {
    unreadFiles = 0;
    const previousCount = readFileIds.size;
    for (const file of current.files) if (file.kind === (mobile ? "out" : "in")) readFileIds.add(file.id);
    if (readFileIds.size !== previousCount) saveReadCheckpoint();
  }

  function refreshReceivedFiles() {
    if (!current.active) return;
    if (receiveTabActive() && !document.hidden && settingsPage.hidden) markReceivedFilesRead();
    else unreadFiles = current.files.filter(file => file.kind === (mobile ? "out" : "in") && !readFileIds.has(file.id)).length;
  }

  function messageFeedback(text) {
    const feedback = host.querySelector(".message-feedback");
    if (feedback) {
      feedback.textContent = text;
      if (mobile) {
        clearTimeout(messageFeedbackTime);
        messageFeedbackTime = setTimeout(() => { if (feedback.isConnected) feedback.textContent = ""; },1800);
      }
    }
  }

  async function sendText() {
    if (!messageDraft.trim() || messageSending || !current.active || networkDown || terminal) return;
    const text = messageDraft;
    const key = textSession;
    if (!messageAttempt || messageAttempt.text !== text) messageAttempt = {id:randomKey(),text,nickname:messageNickname};
    const attempt = messageAttempt;
    messageSending = true;
    render();
    try {
      const {message} = await api("/messages?client=" + messageClient,"POST",attempt);
      if (key !== textSession) return;
      if (!messageList.some(item => item.id === message.id)) messageList.push(message);
      if (messageDraft === text) messageDraft = "";
      messageAttempt = null;
    } catch (error) {
      if (key === textSession) showNotice(error.message);
    } finally {
      if (key === textSession) { messageSending = false; render(); void poll(); }
    }
  }

  async function copyMessage(id) {
    const message = messageList.find(item => item.id === id);
    if (!message) return;
    if (nativeMessages) {
      location.href = prefix + "/copy-message#" + encodeURIComponent(message.text);
      return;
    }
    try {
      await navigator.clipboard.writeText(message.text);
      messageFeedback("已复制");
    } catch (error) {
      const field = document.createElement("textarea");
      field.value = message.text;
      field.setAttribute("readonly", "");
      field.className = "copy-helper";
      host.append(field);
      field.select();
      const copied = document.execCommand("copy");
      field.remove();
      if (copied) return messageFeedback("已复制");
      const bubble = [...host.querySelectorAll(".message-bubble")].find(row => row.dataset.messageId === id);
      if (bubble) {
        const selection = window.getSelection();
        const range = document.createRange();
        range.selectNodeContents(bubble);
        selection.removeAllRanges(); selection.addRange(range);
        messageFeedback("已选中文本，可手动复制");
      }
    }
  }

  function deviceList(devices) {
    if (!devices.length) return '<p class="device-list-empty">暂无设备加入</p>';
    return `<ul class="connected-devices">
      ${devices.map(device => `<li class="connected-device" title="${safe(device.ip)}">${tile(device.kind === "computer" ? "monitor" : "phone")}<div><strong>${safe(device.name)}</strong><span class="device-details">${safe(deviceKinds[device.kind] || "浏览器")}</span></div></li>`).join("")}</ul>`;
  }

  function receiveModeDescription(mode) {
    return mode === "manual" ? "收到文件请求后，选择接收或拒绝" : "收到文件后自动保存到接收目录";
  }

  function discoveryTime(until) {
    const seconds = Math.max(0,Math.ceil((until-Date.now())/1000));
    return String(Math.floor(seconds/60)).padStart(2,"0")+":"+String(seconds%60).padStart(2,"0");
  }
  function matchesDevice(device,query) { return (device.name+" "+device.ip).toLowerCase().includes(query.trim().toLowerCase()); }
  function joinPanel() {
    const discovery = current.discovery;
    const devices = [...(discovery?.trusted || []).filter(device => device.online),...(discovery?.others || [])];
    const busy = Boolean(discovery?.connecting || joinAddressSending);
    const unavailable = !current.addresses.length || !discovery?.ready && Boolean(discovery?.error);
    const searching = joinSearching && !unavailable;
    const title = unavailable ? "无法自动查找分享" : "未找到附近的分享";
    const help = unavailable ? "可以粘贴对方的完整连接地址。" : "可直接输入浏览器加入地址，或让对方开启「附近设备直连」";
    const content = devices.length ? `<div class="join-list" aria-label="找到的分享">${devices.map(device => `
      <button type="button" class="join-row" data-action="discovery-connect" data-value="${safe(device.id)}"${busy ? " disabled" : ""}>
      ${tile(device.kind === "computer" ? "monitor" : "phone")}<span class="discovery-device"><strong>${safe(device.name)}</strong><span>${safe(device.ip)}</span></span>
      <span class="join-label">${discovery.connecting === device.id ? "连接中…" : "加入"}</span></button>`).join("")}</div>` :
      searching ? `<div class="join-status" role="status" id="join-searching" tabindex="-1">
        <span class="join-radar-tile" aria-hidden="true"><span class="join-radar"><span class="join-radar-sweep"></span></span></span>
        <h2>正在查找附近的分享…</h2></div>` :
      `<div class="join-status join-empty">
        <div role="status"><h2>${title}</h2><p>${help}</p></div>
        ${unavailable ? "" : button("重新查找","join-retry",{type:"primary join-retry",disabled:busy})}</div>`;
    const actions = joinAddressOpen ? `<form id="join-address-form" class="join-address-form"><div class="join-address-controls">
      <input id="join-url" type="text" inputmode="url" aria-label="连接地址" placeholder="输入 IP 地址或粘贴分享链接" autocomplete="off" spellcheck="false"
        value="${safe(joinAddress)}" required${busy ? " disabled" : ""}>
      <button type="submit" class="primary"${busy ? " disabled" : ""}>${joinAddressSending ? "连接中…" : "加入"}</button>
      ${button("收起","join-address",{type:"quiet",glyph:"x",iconOnly:true,disabled:busy})}</div>
      <p class="join-address-error" role="status">${safe(joinAddressError || (busy ? "正在连接…" : discovery?.error || ""))}</p></form>` :
      button("输入 IP 或连接地址","join-address",{type:"join-address-toggle",glyph:"link",disabled:busy});
    const error = discovery?.ready && discovery.error && !busy && !joinAddressOpen ? `<p class="discovery-error" role="status">${safe(discovery.error)}</p>` : "";
    return `<section class="join-page"><div class="join-content${devices.length ? " has-devices" : ""}">${content}${error}</div>
      <div class="join-actions">${actions}</div></section>`;
  }
  function networkPicker(networks) {
    const options = networks.map(entry => `<option value="${safe(entry.address)}" data-name="${safe(entry.name)}"${current.discovery?.address === entry.address ? " selected" : ""}>${safe(entry.name)} · ${safe(entry.address)}</option>`).join("");
    return options ? `<label class="network-picker">
      <span class="network-symbol" aria-hidden="true">${icon(networkGlyph(networks[0].name))}</span>
      <span class="network-info" aria-hidden="true"><span class="network-name">${safe(networks[0].name)}</span><span class="network-address">${safe(networks[0].address)}</span></span>
      <span class="network-switch" aria-hidden="true">切换${icon("down")}</span>
      <select aria-label="局域网地址" id="adapter">${options}</select></label>` : '<p class="network-unavailable">连接 Wi-Fi 或有线网络后重试。</p>';
  }
  function trustManagerView() {
    const discovery = current.discovery;
    if (!discovery) return '<p class="network-unavailable">自动发现暂不可用</p>';
    return `<div class="settings-row"><div class="settings-row-main"><h3>信任设备自动发现</h3><p>附近设备直连开启后，允许信任设备在新设备发现到期后继续加入</p></div>
      ${button(discovery.visibility==="hidden" ? "关闭" : "开启","trusted-visibility",{pressed:discovery.visibility!=="hidden"})}</div>
      <div class="trust-toolbar"><div class="tabs" role="group" aria-label="设备状态">${button("已信任 "+discovery.trusted.length,"trust-tab",{value:"trusted",pressed:trustTab==="trusted"})}${button("已屏蔽 "+discovery.blocked.length,"trust-tab",{value:"blocked",pressed:trustTab==="blocked"})}</div>
      <label class="discovery-search">${icon("search")}<input id="trust-search" type="search" aria-label="搜索管理设备" placeholder="搜索设备" value="${safe(trustQuery)}"></label></div><div id="trust-list"></div>`;
  }
  function syncTrustManager() {
    const list = settingsPage.querySelector("#trust-list");
    const discovery = current.discovery;
    if (!list || !discovery) return;
    const visibility = settingsPage.querySelector('[data-action="trusted-visibility"]');
    visibility.textContent = discovery.visibility === "hidden" ? "关闭" : "开启";
    visibility.setAttribute("aria-pressed",String(discovery.visibility !== "hidden"));
    const blocked = trustTab === "blocked";
    const items = (blocked ? discovery.blocked : discovery.trusted).filter(device => matchesDevice(device,trustQuery));
    const content = items.length ? items.map(device => `<div class="discovery-row">${tile(device.kind === "computer" ? "monitor" : "phone")}<div class="discovery-device"><strong>${safe(device.name)}</strong><span>${safe(device.online ? "在线 · "+device.ip : device.ip || "离线")}</span></div>
      <div class="discovery-actions">${blocked ? button("解除屏蔽","discovery-unblock",{value:device.id}) : button("取消信任","discovery-revoke",{value:device.id})+button("屏蔽","discovery-block",{value:device.id,type:"quiet"})}</div></div>`).join("") : '<p class="discovery-empty">暂无设备</p>';
    if (list.dataset.source !== content) {list.dataset.source=content;list.innerHTML=content;}
    for (const control of settingsPage.querySelectorAll('[data-action="trust-tab"]')) {
      const selected = control.dataset.value === trustTab;
      control.setAttribute("aria-pressed",String(selected));
      control.textContent = control.dataset.value === "trusted" ? "已信任 "+discovery.trusted.length : "已屏蔽 "+discovery.blocked.length;
    }
  }
  function updateBrowserDialog() {
    const request = current.browserRequest;
    const visible = dialog.querySelector(".browser-request");
    if (dialog.open && visible && visible.dataset.id !== request?.id) dialog.close();
    if (!request || dialog.open || current.discovery?.pairing) return;
    dialogView("浏览器申请加入", `<div class="browser-request" data-id="${safe(request.id)}">
      <p>请核对 ${safe(request.ip)} 浏览器上显示的号码</p>
      <div class="pairing-code"><strong>${safe(request.code)}</strong></div>
      <p>允许后，对方可以查看本次分享的文件和消息。</p></div>`,
      button("拒绝","browser-deny",{value:request.id}) + button("允许加入","browser-allow",{value:request.id,type:"primary"}));
  }

  function updatePairingDialog() {
    const pair = current.discovery?.pairing;
    if (!pair) {
      if (pairingDialog) {
        pairingDialog = "";
        if (dialog.open && dialog.querySelector(".pairing-verify")) dialog.close();
      }
      return;
    }
    if (pairingDialog !== pair.id) {
      pairingDialog = pair.id;
      const more = `<button type="button" class="quiet icon-button pairing-more" data-action="pairing-more" aria-label="更多"
        aria-expanded="false" aria-controls="pairing-options">${icon("more")}</button>`;
      dialogView("核对验证码",`<div class="pairing-verify">
        <p class="pairing-instruction">与「${safe(pair.peer)}」上的验证码一致后确认</p>
        <div class="pairing-code"><strong>${safe(pair.code.slice(0,3) + " " + pair.code.slice(3))}</strong><p id="pairing-time"></p></div>
        <div id="pairing-options" class="pairing-options" hidden>
          <p>设备地址 · ${safe(pair.ip)}</p>
          <label><input id="pairing-remember" type="checkbox">信任此设备，下次直接连接</label>
          ${button("屏蔽设备","pairing-block",{type:"quiet"})}
        </div>
        </div>`,button("取消","pairing-cancel") + button("确认连接","pairing-confirm",{type:"primary"}),false,more);
    }
    if (!dialog.querySelector(".pairing-verify")) return;
    const seconds = Math.max(0,Math.ceil((pair.until - Date.now()) / 1000));
    dialog.querySelector("#pairing-time").textContent = pair.confirmed ? `等待对方确认 · ${seconds} 秒` : `剩余 ${seconds} 秒`;
    const confirm = dialog.querySelector('[data-action="pairing-confirm"]');
    confirm.disabled = pair.confirmed || pairingConfirming === pair.id || seconds === 0;
    confirm.textContent = pair.confirmed ? "已确认" : "确认连接";
    dialog.querySelector("#pairing-remember").disabled = confirm.disabled;
  }

  function setPairingOptions(open, restoreFocus = false) {
    const more = dialog.querySelector('[data-action="pairing-more"]');
    dialog.querySelector("#pairing-options").hidden = !open;
    more.setAttribute("aria-expanded",String(open));
    if (restoreFocus) more.focus();
  }
  async function discoveryAction(action,fields) {
    current=await api("/discovery/"+action,"POST",fields);
    syncMessageSession(current);
    render();
    syncTrustManager();
    updatePairingDialog();
  }

  function renderSettings() {
    const categories = [
      ["transfer","文件传输","exchange"],
      ["devices","设备与连接","devices"],
      ["updates","关于与更新","info"],
    ];
    const selected = categories.find(category => category[0] === settingsCategory);
    const navigation = categories.map(([key,label,glyph]) => `<button type="button" class="settings-nav" data-action="settings-category" data-value="${key}"${key === settingsCategory ? ' aria-current="page"' : ""}>${icon(glyph)}${label}</button>`).join("");
    let content;
    if (settingsCategory === "transfer") {
      const inbox = settingsData.inbox || current.inbox || "";
      content = `<p class="settings-group-title">接收文件</p><div class="settings-rows">
        <div class="settings-row"><div class="settings-row-main"><h3>接收方式</h3><p id="receive-mode-description">${receiveModeDescription(settingsData.receiveMode)}</p></div>
          <div class="settings-segment" role="group" aria-label="接收方式">
            ${button("自动接收","settings-receive",{value:"auto",pressed:settingsData.receiveMode === "auto",disabled:settingsSaving})}
            ${button("手动接收","settings-receive",{value:"manual",pressed:settingsData.receiveMode === "manual",disabled:settingsSaving})}
          </div></div>
        <div class="settings-row"><div class="settings-row-main"><h3>接收目录</h3><p class="settings-path" title="${safe(inbox)}">${safe(inbox || "下载\\局域网分享")}</p></div>
          <div class="settings-actions">${settingsData.customInbox ? button("恢复默认","settings-reset-directory",{type:"quiet"}) : ""}
          ${button("打开","settings-folder",{glyph:"folder"})}${button("更改","settings-directory",{type:"soft",disabled:settingsSaving})}</div></div>
        </div>`;
    } else if (settingsCategory === "devices") {
      content = trustManagement ? trustManagerView() : `<p class="settings-group-title">本机设备</p><div class="settings-rows">
        <div class="settings-row"><div class="settings-row-main"><h3>设备昵称</h3><p>其他设备在消息中看到的名称</p></div>
          <div class="settings-actions"><input class="settings-input" id="settings-nickname" aria-label="设备昵称" maxlength="24" value="${safe(settingsData.nickname ?? messageNickname)}" placeholder="我的电脑"${settingsSaving ? " disabled" : ""}>
          ${button("保存","settings-nickname",{disabled:settingsSaving})}</div></div>
        <div class="settings-row"><div class="settings-row-main"><h3>当前网络</h3><p id="settings-network-summary"></p></div>
          <button type="button" data-action="settings-network" aria-expanded="${settingsNetworkExpanded}" aria-controls="settings-network-details">${settingsNetworkExpanded ? "收起详情" : "查看详情"}</button></div>
        <div class="settings-network-details" id="settings-network-details"${settingsNetworkExpanded ? "" : " hidden"}></div>
        <div class="settings-row"><div class="settings-row-main"><h3>信任设备管理</h3><p>查看已信任和已屏蔽的设备</p></div>${button("管理","discovery-manager")}</div></div>`;
    } else {
      content = `<p class="settings-group-title">软件版本</p><div class="settings-rows">
        <div class="settings-row"><div class="settings-row-main"><h3>当前版本</h3><p class="settings-version">v${safe(current.version || "")}</p></div>
          ${button("检查更新","update",{glyph:"update"})}</div></div>`;
    }
    settingsPage.innerHTML = `<header class="chrome"><div class="chrome-inner settings-header">
      <div class="settings-header-start">${button("返回","settings-back",{type:"settings-back",glyph:"back",iconOnly:true})}<h1>设置</h1></div>
      <div class="settings-brand"><img src="/icon.svg" width="24" height="24" alt="">局域网分享</div></div></header>
      <div class="body settings-layout"><nav class="settings-sidebar" aria-label="设置分类">${navigation}</nav>
      <section class="settings-content" aria-labelledby="settings-heading"><h2 id="settings-heading">${trustManagement && settingsCategory==="devices" ? "信任设备管理" : selected[1]}</h2>${content}
      <div class="settings-feedback" role="status" aria-live="polite"></div></section></div>`;
    syncSettingsNetwork();
    syncTrustManager();
  }

  function syncSettingsNetwork() {
    const summary = settingsPage.querySelector("#settings-network-summary");
    if (!summary || settingsPage.hidden) return;
    const networks = sortedNetworks();
    const selectedAddress = current.discovery?.address || networks[0]?.address;
    const network = networks.find(entry => entry.address === selectedAddress);
    summary.textContent = network ? `${network.name} · ${network.address}` : selectedAddress || "暂无可用局域网";
    const details = settingsPage.querySelector("#settings-network-details");
    if (!settingsNetworkExpanded) return;
    const content = networks.length ? networks.map(entry => `<div class="settings-network-item"><span class="tile">${icon(networkGlyph(entry.name))}</span>
      <div><strong>${safe(entry.name)}</strong><span>${safe(entry.address)}</span></div>
      ${entry.address === selectedAddress ? `<span class="settings-network-selected">${current.active ? "使用中" : "已选"}</span>` :
        !current.active && current.discovery ? button("使用","discovery-network",{value:entry.address}) : ""}</div>`).join("") : '<p class="settings-network-empty">暂无可用局域网</p>';
    if (details.innerHTML !== content) details.innerHTML = content;
  }

  function settingsFeedback(message, error = false) {
    if (settingsPage.hidden) return;
    const feedback = settingsPage.querySelector(".settings-feedback");
    feedback.classList.toggle("settings-error",error);
    feedback.innerHTML = message ? `${error ? "" : icon("check")}<span>${safe(message)}</span>` : "";
    clearTimeout(settingsFeedbackTime);
    if (message && !error) settingsFeedbackTime = setTimeout(() => { feedback.innerHTML = ""; },2500);
  }

  function applySettings(data) {
    settingsData = data;
    current.receiveMode = data.receiveMode;
    current.nickname = data.nickname;
    if (typeof data.nickname === "string") messageNickname = data.nickname;
  }

  function syncSettingsControls() {
    for (const control of settingsPage.querySelectorAll('[data-action="settings-receive"]')) {
      control.disabled = settingsSaving;
      control.setAttribute("aria-pressed",String(control.dataset.value === settingsData.receiveMode));
    }
    const description = settingsPage.querySelector("#receive-mode-description");
    if (description) description.textContent = receiveModeDescription(settingsData.receiveMode);
    const nickname = settingsPage.querySelector("#settings-nickname");
    if (nickname) nickname.disabled = settingsSaving;
    const save = settingsPage.querySelector('[data-action="settings-nickname"]');
    if (save) save.disabled = settingsSaving;
  }

  async function savePageSettings(changes) {
    if (settingsSaving) return;
    const category = settingsCategory;
    settingsSaving = true;
    settingsFeedback("");
    syncSettingsControls();
    try {
      applySettings(await api("/settings","POST",changes));
      const nickname = settingsPage.querySelector("#settings-nickname");
      if (nickname && Object.hasOwn(changes,"nickname")) nickname.value = settingsData.nickname ?? "";
      if (category === settingsCategory && !settingsPage.hidden) settingsFeedback("设置已保存");
      render();
    } catch (error) {
      if (category === settingsCategory && !settingsPage.hidden) settingsFeedback(error.message,true);
    } finally {
      settingsSaving = false;
      syncSettingsControls();
    }
  }

  async function openSettings() {
    applySettings(await api("/settings"));
    settingsCategory = "transfer";
    trustManagement = false;
    settingsNetworkExpanded = false;
    homeScroll = window.scrollY;
    homeMessageScroll = host.querySelector(".message-list")?.scrollTop || 0;
    clearTimeout(noticeTime);
    notice.hidden = true;
    host.hidden = true;
    settingsPage.hidden = false;
    renderSettings();
    window.scrollTo(0,0);
    settingsPage.querySelector('[data-action="settings-back"]').focus({preventScroll:true});
  }

  function closeSettings() {
    clearTimeout(settingsFeedbackTime);
    settingsPage.hidden = true;
    settingsPage.replaceChildren();
    trustManagement = false;
    host.hidden = false;
    if (tab === "messages") markMessagesRead();
    else if (receiveTabActive()) markReceivedFilesRead();
    render();
    resizeMessageEditor(host.querySelector("#message-text"));
    const list = host.querySelector(".message-list");
    if (list) list.scrollTop = homeMessageScroll;
    window.scrollTo(0,homeScroll);
    host.querySelector('[data-action="settings"]')?.focus({preventScroll:true});
  }

  function waitingShare() {
    const {discovery, nickname, qrAvailable, url} = current;
    const discoverable = discovery?.mode === "public";
    const trustedOnly = discovery?.mode === "trusted";
    const guide = !discovery?.ready ? "附近设备发现暂不可用，可以扫码或复制地址加入。"
      : discoverable ? `在另一台设备打开「加入分享」，选择「${safe(nickname || "我的电脑")}」。`
      : trustedOnly ? "新设备发现已到期，信任设备仍可加入。" : "附近设备直连已关闭。";
    return `<section class="flow-card wait-flow" aria-labelledby="scan-heading">
      <h2 id="scan-heading">扫码加入分享</h2><p>两台设备需连接同一局域网</p>
      ${qrAvailable ? qr(url) : button("启用二维码","qr",{glyph:"code"})}
      ${current.browserAddress ? button("浏览器加入 · " + safe(current.browserAddress),"copy-ip",{type:"quiet share-ip",glyph:"copy"}) : ""}
      <button type="button" class="quiet wait-options-toggle" data-action="join-options" data-value=""
        aria-expanded="${joinOptionsOpen}" aria-controls="wait-options">其他加入方式${icon("down")}</button>
      <div id="wait-options" class="wait-options"${joinOptionsOpen ? "" : " hidden"}>
        <div class="wait-methods">
          <button type="button" class="wait-method" data-action="discovery-guide" data-value=""
            aria-expanded="${discoveryGuideOpen}" aria-controls="wait-discovery-guide">
            ${icon("devices")}<span><strong>附近设备直连</strong><small>从另一台设备的列表加入</small></span>${icon(discoveryGuideOpen ? "down" : "chevron")}</button>
          <button type="button" class="wait-method" data-action="copy-share-address" data-value=""${qrAvailable ? "" : " disabled"}>
            ${icon("copy")}<span><strong>复制地址</strong><small>在另一台设备粘贴</small></span></button>
        </div>
        <div id="wait-discovery-guide" class="wait-discovery-guide"${discoveryGuideOpen ? "" : " hidden"}>
          <p role="status">${guide}</p>
          ${discoverable ? "<small>新设备可发现 5 分钟。首次连接时，双方确认配对码。</small>" : ""}
          ${discovery?.ready && !discoverable ? button(trustedOnly ? "允许新设备加入" : "开启直连","discovery-start",{type:"quiet"}) : ""}
          ${discoverable || trustedOnly ? button("关闭直连","discovery-stop",{type:"quiet"}) : ""}
        </div>
      </div>
    </section>`;
  }

  function desktopView() {
    const {active, linked, url, addresses, files} = current;
    let panel;
    const waiting = active && !linked && !(current.devices || []).length && !files.length && !current.messageCount;
    if (!active && joiningPage) {
      panel = joinPanel();
    } else if (!active) {
      panel = `<section class="flow-card home-flow" aria-labelledby="start-heading">
        ${tile("devices")}<h2 id="start-heading">局域网分享</h2>
        <div class="home-flow-actions">${button("加入分享","join",{type:"primary"})}${button("开启分享","start",{disabled:!addresses.length})}</div>
        <p class="home-network-state">${addresses.length ? '<span class="flow-status">'+safe(sortedNetworks().find(entry => entry.address === current.discovery?.address)?.name || sortedNetworks()[0].name)+' 已连接</span>' : "未连接局域网"}</p>
      </section>`;
    } else if (waiting) {
      panel = waitingShare();
    } else {
      const expanded = Boolean(current.qrAvailable && qrOpen);
      const devices = current.devices || [];
      panel = `<div class="workspace">
        <aside class="workspace-side" aria-label="连接与文件传输">
          <section class="sidebar-card connection-card" aria-labelledby="connected-heading">
            <div class="device-heading">
              <h2 id="connected-heading">已加入分享的设备</h2>
              <span class="device-status${devices.length ? " linked" : ""}">${devices.length} 台在线</span>
            </div>
            ${deviceList(devices)}
            <div class="pair-tools">
              ${button("连接码","qr",{type:"pair-toggle",glyph:"code",expanded})}
              ${current.discovery?.ready ? button("附近设备直连","discovery-prompt",{type:"pair-toggle",glyph:"wifi"}) : ""}
            </div>
            <div class="qr-box" id="qr-box"${expanded ? "" : " hidden"}>
              ${expanded ? qr(url) + (current.browserAddress ? button("浏览器加入 · " + safe(current.browserAddress),"copy-ip",{type:"quiet share-ip",glyph:"copy"}) : "") + button("连接地址","address",{type:"pair-address quiet",glyph:"copy"}) : ""}
            </div>
          </section>
          <section class="sidebar-card send-card" aria-label="发送文件">
            <div class="drop drop-target">
              <p class="drop-label">${tile("upload")}<span>拖放文件到这里</span></p>
              ${button(choosingNative ? "正在选择…" : "发送文件","choose",{type:"primary",disabled:choosingNative})}
            </div>
          </section>
        </aside>
        <section class="transfer-board" aria-label="传输记录与消息">
          <div class="workspace-tabs"><div class="tabs" role="group" aria-label="桌面端功能">
            ${unreadTab("传输记录","records",unreadFiles,"个新接收文件")}${unreadTab("消息","messages",unreadMessages,"条未读消息")}
          </div>${tab !== "messages" ? button("接收目录","folder",{type:"quiet",glyph:"folder",iconOnly:true}) : button("昵称","nickname",{type:"quiet nickname-button"})}</div>
          ${tab === "messages" ? messageView() : historyGroup("receive","接收",files.filter(file => file.kind === "in")) + historyGroup("send","发送",files.filter(file => file.kind !== "in"))}
        </section>
      </div>`;
    }
    if (terminal) panel = '<p class="empty">请从 Windows 程序打开管理页。</p>';
    else if (networkDown) panel = '<p class="empty">本机程序已断开，正在重连…</p>' + panel;
    else if (!receivedState) panel = '<p class="empty">正在连接…</p>';
    const heading = waiting ? '<h1>分享中</h1>' : joiningPage && !active ? button("返回","join-back",
      {type:"quiet",glyph:"back",iconOnly:true,disabled:Boolean(joinAddressSending || current.discovery?.connecting)})+'<h1>加入分享</h1>' : appTitle;
    const tools = active ? button("结束分享","end",{type:"quiet",glyph:"end"}) : joiningPage ? "" : button("设置","settings",{type:"quiet",glyph:"settings"});
    const flow = receivedState && !terminal && !networkDown && (waiting || !active);
    return `<header class="chrome"><div class="chrome-inner"><div class="flow-heading">${heading}</div><div class="tools">${tools}</div></div></header>
      <div class="body${flow ? waiting ? " flow-body wait-body" : joiningPage ? " join-body" : " flow-body" : ""}">${panel}</div>`;
  }

  function mobileView() {
    if (terminal && !guestLeft && (desktopGuest || nativeLeave || nativeReconnect)) {
      const folder = desktopGuest ? button("接收目录","join-folder",{type:"quiet",glyph:"folder"}) :
        button("下载记录","downloads",{type:"quiet",glyph:"folder",iconOnly:true});
      const title = sessionEnded ? "对方已结束分享" : desktopGuest ? "连接已失效" : "连接码已失效";
      return `<header class="chrome"><div class="chrome-inner">${appTitle}${folder}</div></header>
        <div class="body flow-body end-body">
          <section class="flow-card end-card" aria-labelledby="session-message-title">
            ${tile("unlinked")}<h2 id="session-message-title" tabindex="-1">${title}</h2>
            ${button("返回加入分享","join-again",{type:"primary"})}
          </section>
        </div>`;
    }
    const unavailable = terminal || networkDown;
    const receive = tab === "receive";
    const files = current.files.filter(file => file.kind === (receive ? "out" : "in"));
    const pending = current.files.filter(wantedDownload);
    const downloads = desktopGuest ? button("接收目录","join-folder",{type:"quiet",glyph:"folder",iconOnly:true}) :
      !android || nativeDownloads ? button("下载记录","downloads",{type:"quiet",glyph:"folder",iconOnly:true}) : "";
    const desktopExit = desktopGuest ? button("退出分享","guest-leave",{type:"guest-header-leave",glyph:"end"}) : "";
    const initialTools = desktopGuest ? `<div class="guest-header-tools">${downloads}${desktopGuestMenu()}${desktopExit}</div>` : downloads;
    const header = receivedState && (!terminal || current.files.length) ? `<header class="phone-toolbar"><div class="phone-toolbar-inner">
      <div class="tabs" role="group" aria-label="收发文件">
        ${unreadTab("接收","receive",unreadFiles,"个新接收文件")}
        ${button("发送","tab",{value:"send",pressed:tab === "send"})}
        ${Number.isSafeInteger(current.messageCount) ? unreadTab("消息","messages",unreadMessages,"条未读消息") : ""}
      </div>
      <div class="session-tools">${guestControls(receive ? downloads : "")}</div>
    </div></header>` : `<header class="chrome"><div class="chrome-inner">${appTitle}${initialTools}</div></header>`;
    const device = current.peer || desktopGuest ? "对方设备" : "电脑";
    const title = guestLeft ? "已退出分享" : sessionEnded ? device + "已结束分享" : terminal ? "连接码已失效" : "暂时连不上" + device;
    const help = terminal ? "请扫描" + device + "上的新连接码" : nativeReconnect ? "正在重试连接…" : device + "重新开启分享后，请扫新码";
    const status = unavailable ? `<section class="session-message" aria-labelledby="session-message-title">
          <h2 id="session-message-title" tabindex="-1">${title}</h2>
          ${guestLeft ? button("下载记录","downloads",{type:"quiet",glyph:"folder"}) : nativeReconnect ? `${networkDown ? `<p>${help}</p>` : ""}${button("重新连接","reconnect",{type:"primary",glyph:"qr"})}` : `<p>${help}</p>`}
        </section>` : "";
    const showTransfers = receivedState && (!terminal || current.files.length > 0);
    const empty = receive ? unavailable ? "暂无接收记录" : "暂无待接收文件" : "暂无发送记录";
    const desktopBar = desktopGuest && showTransfers ? `<header class="chrome"><div class="chrome-inner">${appTitle}<div class="guest-header-tools">${desktopGuestMenu()}${desktopExit}</div></div></header>` : "";
    const connected = current.active && !unavailable;
    const desktopFooter = desktopGuest ? `<footer class="guest-footer"><div><span class="guest-footer-state${connected ? " connected" : ""}">
      <i class="guest-status-dot" aria-hidden="true"></i>${connected ? "已连接" : "已断开"} · ${safe(sharingDeviceName())}</span></div></footer>` : "";
    return `${desktopBar}${header}
    <div class="body">
        ${status}
        ${!receivedState && !unavailable ? '<p class="empty">正在连接…</p>' : ""}
        ${showTransfers && tab === "messages" ? messageView() : showTransfers ? `<section class="mobile-transfers" aria-label="${receive ? "接收文件" : "发送文件"}">
          ${!unavailable && receive && android && pending.length > 1 ? `<div class="bulk">${button("全部接收","download-all",{type:"soft"})}</div>` : ""}
          ${unavailable || receive ? "" : button("选择文件","select",{type:"primary send-mobile",glyph:"upload"})}
          ${list(files,empty)}
        </section>` : ""}
    </div>${desktopFooter}`;
  }

  function resizeMessageEditor(input) {
    if (!mobile || !input) return;
    const list = host.querySelector(".message-list");
    const atBottom = list && list.scrollHeight - list.scrollTop - list.clientHeight < 35;
    input.style.height = "44px";
    input.style.height = `${Math.min(100,Math.max(44,input.scrollHeight + 2))}px`;
    if (atBottom) list.scrollTop = list.scrollHeight;
  }

  function updateProgress() {
    for (const file of current.files) {
      const element = host.querySelector(`[data-file="${file.id}"]`);
      const meter = element && element.querySelector(".meter");
      if (!meter) continue;
      const amount = file.size ? Math.min(1,file.offset / file.size) : 0;
      const percent = Math.min(99,Math.floor(amount * 100));
      const paused = networkDown || file.status === "paused";
      meter.style.setProperty("--fraction", amount);
      meter.classList.toggle("paused", paused);
      meter.setAttribute("aria-valuenow", percent);
      element.querySelector(".progress-text").textContent = `${paused ? "暂停 · " : ""}${percent}%`;
    }
  }

  function updateMessageViewport() {
    if (!mobile) return;
    const active = tab === "messages" && Boolean(host.querySelector(".message-panel"));
    const height = Math.round(window.visualViewport?.height || window.innerHeight);
    const width = window.innerWidth;
    if (viewportWidth !== width) { viewportWidth = width; largestViewport = height; }
    largestViewport = Math.max(height,largestViewport);
    const list = host.querySelector(".message-list");
    const changed = host.style.getPropertyValue("--message-viewport") !== `${height}px`;
    const bottom = list && list.scrollHeight - list.scrollTop - list.clientHeight < 35;
    host.style.setProperty("--message-viewport",`${height}px`);
    host.classList.toggle("message-mode",active);
    document.documentElement.classList.toggle("message-mode",active);
    host.classList.toggle("message-keyboard",active && largestViewport - height > 100);
    if (list && changed && (bottom || document.activeElement?.id === "message-text")) list.scrollTop = list.scrollHeight;
  }

  function render() {
    const next = JSON.stringify([receivedState, terminal, sessionEnded, guestLeft, networkDown, current.active, current.linked, current.url, current.peer, current.hostName, current.devices,
      current.addresses, current.canUpdate, availableUpdate?.latest, qrOpen, tab, choosingNative, [...downloadClicks.keys()], [...nativeSentFiles], [...desktopReceived],
      current.messageCount, messageList.map(message => message.id), unreadMessages, unreadFiles, messageSending, messageNickname,
      current.discovery, current.nickname, current.qrAvailable, joinOptionsOpen, discoveryGuideOpen, joiningPage, joinSearching, joinAddressOpen, joinAddressError, joinAddressSending,
      current.files.map(({offset, ...file}) => file), [...jobByKey.values()].map(job => job.id)]);
    if (next !== signature) {
      const focused = host.contains(document.activeElement) ? document.activeElement : null;
      const addressCursor = focused?.id === "join-url" ? [focused.selectionStart,focused.selectionEnd] : null;
      const joinScroll = host.querySelector(".join-list")?.scrollTop || 0;
      const messageInput = focused?.id === "message-text" ? [focused.selectionStart,focused.selectionEnd] : null;
      const nearbyInput = focused?.id === "discovery-search" ? [focused.selectionStart,focused.selectionEnd] : null;
      const oldMessages = host.querySelector(".message-list");
      const oldScroll = oldMessages?.scrollTop || 0;
      const bottom = !oldMessages || oldMessages.scrollHeight - oldScroll - oldMessages.clientHeight < 30;
      // Preserve the actual editor and its input connection while incoming messages or file state change.
      if (mobile && tab === "messages" && oldMessages && !networkDown && !terminal && current.active && host.querySelector(".phone-toolbar")) {
        const snapshot = document.createElement("template");
        snapshot.innerHTML = mobileView();
        const incomingHeader = snapshot.content.querySelector(".phone-toolbar");
        const header = host.querySelector(".phone-toolbar");
        if (header && incomingHeader && header.innerHTML !== incomingHeader.innerHTML) header.replaceWith(incomingHeader);
        setGuestMenu(guestMenuOpen);
        const incomingList = snapshot.content.querySelector(".message-list");
        if (incomingList && oldMessages.innerHTML !== incomingList.innerHTML) oldMessages.innerHTML = incomingList.innerHTML;
        const editor = host.querySelector("#message-text");
        if (editor.value !== messageDraft) { editor.value = messageDraft; resizeMessageEditor(editor); }
        editor.disabled = false;
        host.querySelector('[data-action="message-send"]').disabled = messageSending || !messageDraft.trim();
        signature = next;
        updateMessageViewport();
        oldMessages.scrollTop = bottom ? oldMessages.scrollHeight : oldScroll;
        updateProgress();
        return;
      }
      const key = focused && focused.dataset.action;
      const value = focused && focused.dataset.value;
      const address = document.getElementById("adapter");
      const previousAddress = address && address.value;
      host.innerHTML = mobile ? mobileView() : desktopView();
      setGuestMenu(guestMenuOpen);
      updateMessageViewport();
      host.setAttribute("aria-busy", "false");
      const selector = document.getElementById("adapter");
      if (previousAddress) {
        if (selector && [...selector.options].some(option => option.value === previousAddress)) selector.value = previousAddress;
      }
      if (selector) {
        syncNetworkPicker(selector);
        if (address && focused === address) selector.focus({preventScroll:true});
      }
      if (nearbyInput && host.querySelector("#discovery-search")) {
        const input=host.querySelector("#discovery-search"); input.focus({preventScroll:true});
        if(nearbyInput[0]!==null)input.setSelectionRange(...nearbyInput);
      }
      if (key && host.querySelector(`[data-action="${key}"][data-value="${value}"]`)) {
        host.querySelector(`[data-action="${key}"][data-value="${value}"]`).focus({preventScroll:true});
      }
      if (focused?.id === "join-searching") {
        const nextControl = host.querySelector("#join-searching, .join-retry, .join-row");
        nextControl?.focus({preventScroll:true});
      }
      const joinEditor = host.querySelector("#join-url");
      if (addressCursor && joinEditor && !joinEditor.disabled) {
        joinEditor.focus({preventScroll:true});
        joinEditor.setSelectionRange(...addressCursor);
      }
      const joinList = host.querySelector(".join-list");
      if (joinList) joinList.scrollTop = joinScroll;
      const newMessages = host.querySelector(".message-list");
      if (newMessages) newMessages.scrollTop = bottom ? newMessages.scrollHeight : oldScroll;
      const text = document.getElementById("message-text");
      resizeMessageEditor(text);
      if (messageInput && text && !text.disabled) {
        text.focus({preventScroll:true}); text.setSelectionRange(...messageInput);
      }
      signature = next;
    }
    updateProgress();
  }

  async function poll() {
    if (polling || terminal || guestLeaving) return;
    polling = true;
    try {
      const route = mobile ? "/state?" + new URLSearchParams({client:messageClient,kind:deviceKind,nickname:messageNickname}) : "/state";
      const next = await api(route);
      if (guestLeaving || guestLeft) return;
      if (!mobile && next.guestPath) { location.replace(next.guestPath); return; }
      if (current.linked !== next.linked && next.linked || current.shareId !== next.shareId) qrOpen = null;
      if (current.shareId !== next.shareId) joinOptionsOpen = discoveryGuideOpen = false;
      current = next;
      if (!mobile && !settingsSaving && typeof next.nickname === "string") messageNickname = next.nickname;
      receivedState = true;
      networkDown = false;
      syncMessageSession(next);
      refreshReceivedFiles();
      try { await refreshMessages(next); } catch (error) { /* Retry message retrieval with the next state poll. */ }
      if (mobile && !next.active) {
        sessionEnded = terminal = true;
      }
      if (!terminal) {
        for (const job of jobByKey.values()) {
          if (job.waiting && next.files.some(file => file.id === job.id && file.status !== "pending")) job.waiting = false;
        }
        startQueuedUploads();
      }
      for (const [id, clickedAt] of desktopGuest ? [] : downloadClicks) {
        const file = current.files.find(entry => entry.id === id);
        if (!file || file.status === "done" || (file.status !== "active" && Date.now() - clickedAt > 7000)) downloadClicks.delete(id);
      }
    } catch (error) {
      terminal = [403,404,410].includes(error.status);
      sessionEnded = mobile && error.status === 410;
      networkDown = !terminal;
    } finally {
      polling = false;
      if (mobile && terminal) {
        syncMessageSession({active:false});
        for (const job of jobByKey.values()) {
          try { localStorage.removeItem(job.storageKey); } catch (error) {}
        }
        jobByKey.clear();
      }
      render();
      if (!settingsPage.hidden) {syncSettingsNetwork();syncTrustManager();}
      if (!mobile) {
        updatePairingDialog();
        updateBrowserDialog();
        showUpdateProgress(current.update);
      }
      if (mobile && terminal) document.getElementById("session-message-title")?.focus();
    }
  }

  async function fingerprint(file) {
    const samples = [file.slice(0,65536), file.slice(Math.max(0,file.size - 65536))];
    let hash = 2166136261;
    for (const sample of samples) {
      const bytes = typeof sample.arrayBuffer === "function" ? await sample.arrayBuffer() : await new Promise((resolve,reject) => {
        const reader = new FileReader();
        reader.onload = () => resolve(reader.result);
        reader.onerror = () => reject(reader.error);
        reader.readAsArrayBuffer(sample);
      });
      for (const byte of new Uint8Array(bytes)) hash = Math.imul(hash ^ byte, 16777619);
    }
    return `${browserKey}_${file.lastModified.toString(36)}_${(hash >>> 0).toString(36)}`;
  }

  async function upload(job) {
    const {file, key, sessionUrl} = job;
    let delay = 350;
    while (!terminal && (mobile || current.active && current.url === sessionUrl)) {
      try {
        let stored = await api("/upload","POST",{name:file.name,size:file.size,key});
        job.id = stored.id;
        if (job.localToken) nativeSentFiles.set(stored.id, job.localToken);
        if (stored.status === "pending") return "waiting";
        if (stored.status === "rejected") return "rejected";
        if (stored.status === "done" || stored.kind === "out") return;
        do {
          if (terminal) throw Object.assign(new Error("分享已结束"), {status:410});
          const start = stored.offset;
          stored = await api("/upload/" + stored.id,"PUT",file.slice(start,Math.min(start + chunkSize,file.size)),
            {"X-File-Offset":String(start),"Content-Type":"application/octet-stream"});
          delay = 350;
        } while (stored.status !== "done" && stored.kind !== "out");
        return;
      } catch (error) {
        if ([400,403,404,410,413,415,507].includes(error.status)) throw error;
        await wait(delay);
        delay = Math.min(delay * 2, 4500);
      }
    }
    throw new Error("分享已结束");
  }

  function startQueuedUploads() {
    if (terminal) return;
    for (const [id, job] of jobByKey) {
      if (uploadsRunning >= 2) return;
      if (job.running || job.waiting) continue;
      job.running = true;
      uploadsRunning++;
      void runQueuedUpload(id,job);
    }
  }

  async function runQueuedUpload(id,job) {
    let waiting = false;
    try {
      const result = await upload(job);
      waiting = result === "waiting";
      if (!waiting) { try { localStorage.removeItem(job.storageKey); } catch (error) {} }
    } catch (error) {
      if (!terminal) showNotice(error.message);
    } finally {
      uploadsRunning--;
      job.running = false;
      job.waiting = waiting;
      if (!waiting || terminal) jobByKey.delete(id);
      startQueuedUploads();
      void poll();
    }
  }

  async function enqueue(files, localTokens = []) {
    if (!files.length || terminal) return;
    if (mobile) tab = "send";
    const sessionUrl = current.url;
    for (const [index, file] of files.entries()) {
      const id = `${sessionUrl || prefix}:${file.name}:${file.size}:${await fingerprint(file)}`;
      if (terminal) return;
      if (jobByKey.has(id)) continue;
      const storageKey = "lan-share-upload:" + id;
      let key = randomKey();
      try {
        key = localStorage.getItem(storageKey) || key;
        localStorage.setItem(storageKey,key);
      } catch (error) {}
      const localToken = localTokens[index];
      jobByKey.set(id,{file,key,sessionUrl,storageKey,
        localToken:typeof localToken === "string" && localFileToken.test(localToken) ? localToken : ""});
    }
    startQueuedUploads();
    render();
  }

  function dialogView(title, body, actions, sheet = false, headingAction = "") {
    dialog.classList.toggle("phone-sheet",sheet && mobile);
    const heading = `<h2 id="modal-title">${title}</h2>`;
    dialog.innerHTML = sheet && mobile ? `<div class="sheet-handle" aria-hidden="true"></div><div class="sheet-heading">${heading}${button("关闭","close",{type:"soft",glyph:"x",iconOnly:true})}</div>${body}${actions ? `<menu>${actions}</menu>` : ""}` :
      `${headingAction ? `<div class="dialog-heading">${heading}${headingAction}</div>` : heading}${body}<menu>${actions}</menu>`;
    if (!dialog.open) dialog.showModal();
  }

  async function checkUpdate(manual) {
    if (checkingUpdate) { if (manual) showNotice("正在检查更新，请稍候"); return; }
    checkingUpdate = true;
    if (manual) dialogView("检查更新", `<p>当前版本 v${safe(current.version || "")}</p><p>正在检查…</p>`, button("关闭","close"));
    try {
      const release = await api("/update/check");
      availableUpdate = release.url ? release : null;
      render();
      if (!manual && (!availableUpdate || dialog.open || current.active || !settingsPage.hidden)) return;
      if (manual && !dialog.open) return;
      if (availableUpdate) dialogView("发现新版本", `<p>v${safe(release.current)} → v${safe(release.latest)} · ${sizeText(release.size)}</p>${current.active ? "<p>请结束分享后更新。</p>" : ""}`,
        button("稍后","close") + button("立即更新","install-update",{type:"primary",disabled:current.active || !current.canUpdate}));
      else dialogView("已是最新版本", `<p>v${safe(release.current)}</p>`, button("关闭","close"));
    } catch (error) {
      if (manual && dialog.open) dialogView("检查更新", `<p>${safe(error.message)}</p>`, button("关闭","close"));
    } finally { checkingUpdate = false; }
  }

  function updateResult(title, message) {
    watchedUpdate = undefined;
    const url = availableUpdate?.url;
    dialogView(title, `<p>${safe(message)}</p>${url ? `<input id="copy-address" aria-label="安装包下载地址" value="${safe(url)}" readonly>` : ""}`,
      button("关闭","close") + (url ? button("复制下载地址","copy",{type:"primary",glyph:"copy"}) : ""));
  }

  function showUpdateProgress(update) {
    if (!update || update.id !== watchedUpdate || !dialog.open) return;
    const status = dialog.querySelector("#update-stage");
    if (!status) return;
    if (update.phase === "failed") return updateResult("更新未完成",update.error);
    if (update.phase === "cancelled") return updateResult("已取消更新","可以重新检查更新，或手动下载安装包。");
    const labels = {
      checking:"正在检查安装包…",
      downloading:update.attempt > 1 ? "正在通过备用入口下载…" : "正在下载安装包…",
      verifying:"正在校验安装包…",
      installing:"正在启动安装程序，应用即将重启…",
      cancelling:"正在取消下载…",
    };
    const label = labels[update.phase];
    if (status.textContent !== label) status.textContent = label;
    const progress = dialog.querySelector("#update-progress");
    const detail = dialog.querySelector("#update-download-size");
    const downloading = update.phase === "downloading";
    progress.hidden = detail.hidden = !downloading;
    if (downloading) {
      progress.max = update.size;
      progress.value = update.received;
      detail.textContent = `${sizeText(update.received)} / ${sizeText(update.size)}`;
    }
    dialog.querySelector('[data-action="cancel-update"]').disabled = update.phase === "installing" || update.phase === "cancelling";
  }
  async function desktopCommand(route, data = {}) {
    const response = await fetch("/api"+route,{method:"POST",
      headers:{Authorization:"Bearer "+adminKey,"Content-Type":"application/json"},body:JSON.stringify(data)});
    const result = await response.json();
    if (!response.ok) throw Error(result.error || "操作失败");
    return result;
  }

  function guestHasTransfers() {
    return Boolean(downloadClicks.size || [...jobByKey.values()].some(job => job.running || job.waiting));
  }

  async function leaveGuest() {
    if (guestLeaving) return;
    guestLeaving = true;
    try {
      if (desktopGuest) {
        await desktopCommand("/join/leave",{client:messageClient});
        sessionStorage.setItem("lan-share-return-to-join","1");
        location.replace("/");
      } else {
        try { await fetch(prefix+"/api/leave?client="+messageClient,{method:"POST",signal:AbortSignal.timeout(2500)}); } catch {}
        guestLeft = terminal = true;
        downloadClicks.clear();
        current = {...current,active:false,files:[]};
        syncMessageSession(current);
        if (dialog.open) dialog.close();
        render();
      }
    } finally { guestLeaving = false; }
  }
  async function requestDownload(id) {
    if (terminal) return;
    if (networkDown) return showNotice("等待电脑重新连接");
    downloadClicks.set(id,Date.now());
    if (desktopGuest) {
      const file = current.files.find(entry => entry.id === id);
      render();
      try {
        const result = await desktopCommand("/join/receive/"+id,{size:file.size,name:file.name});
        desktopReceived.set(id,result.name);
        showNotice("已保存到接收目录");
      } finally { downloadClicks.delete(id); render(); }
      return;
    }
    const link = document.createElement("a");
    link.href = prefix + "/api/download/" + id;
    link.download = "";
    document.body.append(link);
    link.click();
    link.remove();
    render();
  }

  async function handle(action, value) {
    switch (action) {
      case "settings":
        return openSettings();
      case "settings-back":
        return closeSettings();
      case "settings-category":
        if (!["transfer","devices","updates"].includes(value) || settingsCategory === value && !trustManagement) return;
        clearTimeout(settingsFeedbackTime);
        settingsCategory = value;
        trustManagement = false;
        settingsNetworkExpanded = false;
        renderSettings();
        settingsPage.querySelector('[aria-current="page"]').focus({preventScroll:true});
        return;
      case "discovery-manager":
        if (dialog.open) dialog.close();
        if (settingsPage.hidden) await openSettings();
        settingsCategory="devices";trustManagement=true;trustTab="trusted";trustQuery="";
        return renderSettings();
      case "trusted-visibility":
        return discoveryAction("trusted-visibility",{enabled:current.discovery?.visibility === "hidden"});
      case "discovery-network":
        await discoveryAction("network",{address:value});
        return syncSettingsNetwork();
      case "trust-tab":
        trustTab=value;trustQuery="";
        if (settingsPage.querySelector("#trust-search")) settingsPage.querySelector("#trust-search").value="";
        return syncTrustManager();
      case "join":
      case "join-retry":
        joiningPage = true;
        joinSearching = true;
        clearTimeout(joinSearchTimer);
        joinSearchTimer = setTimeout(() => {joinSearching = false; render();},3800);
        render();
        if (action === "join-retry") host.querySelector("#join-searching")?.focus({preventScroll:true});
        return poll();
      case "join-back":
        joiningPage = false;
        clearTimeout(joinSearchTimer);
        joinSearching = joinAddressOpen = false;
        joinAddress = joinAddressError = "";
        return render();
      case "join-address":
        joinAddressOpen = !joinAddressOpen;
        joinAddressError = "";
        render();
        return host.querySelector(joinAddressOpen ? "#join-url" : ".join-address-toggle")?.focus({preventScroll:true});
      case "android-qr":
        setGuestMenu(false,true);
        return dialogView("扫码下载安卓版",`<div class="android-qr">
          ${qr(androidPage,"安卓版下载页二维码")}
          <p>用安卓手机相机扫码，打开官方下载页。</p>
          <small>下载安装包需要联网</small>
        </div>`,button("关闭","close"));
      case "guest-menu":
        return setGuestMenu(!guestMenuOpen);
      case "guest-leave":
        setGuestMenu(false,true);
        if (nativeLeave) {
          location.href = prefix + "/leave?upload=" + ([...jobByKey.values()].some(job => job.running || job.waiting) ? "1" : "0");
          return;
        }
        if (guestHasTransfers()) return dialogView("退出分享？","<p>未完成的传输将停止，已保存的文件会保留。</p>",
          button("继续传输","close")+button("退出分享","guest-leave-confirm",{type:"danger"}),!desktopGuest);
        return leaveGuest();
      case "guest-leave-confirm":
        return leaveGuest();
      case "join-again":
        if (desktopGuest) return leaveGuest();
        if (nativeLeave) return handle("guest-leave");
        if (nativeReconnect) location.href = prefix + "/reconnect";
        return;
      case "join-folder":
        return desktopCommand("/folder");
      case "discovery-prompt": {
        if (current.discovery?.mode === "off") await discoveryAction("mode",{enabled:true});
        const isPublic = current.discovery?.mode === "public";
        const detail = isPublic ? "新设备可在「加入分享」里找到本机。剩余 "+discoveryTime(current.discovery.until)
          : "新设备发现已到期，信任设备仍可加入。";
        return dialogView("附近设备直连",`<p>${detail}</p>`,button("关闭","close")+button("关闭直连","discovery-stop")+
          (isPublic ? "" : button("允许新设备加入","discovery-start",{type:"primary"})));
      }
      case "discovery-start":
      case "discovery-stop":
        if (dialog.open) dialog.close();
        return discoveryAction("mode",{enabled:action === "discovery-start"});
      case "discovery-connect":
        return discoveryAction("connect",{id:value});
      case "discovery-block":
      case "discovery-revoke":
      case "discovery-unblock":
        await discoveryAction("manage",{id:value,action:action.slice("discovery-".length)});
        if (!settingsPage.hidden) settingsFeedback(action==="discovery-block"?"已屏蔽设备":action==="discovery-revoke"?"已取消信任":"已解除屏蔽");
        return;
      case "pairing-more":
        return setPairingOptions(dialog.querySelector("#pairing-options").hidden);
      case "pairing-confirm": {
        const id = pairingDialog;
        if (!id || pairingConfirming === id || current.discovery?.pairing?.confirmed) return;
        pairingConfirming = id;
        setPairingOptions(false);
        try {
          await discoveryAction("confirm",{id,trust:dialog.querySelector("#pairing-remember").checked});
        } finally {
          if (pairingConfirming === id) pairingConfirming = "";
          updatePairingDialog();
        }
        return;
      }
      case "pairing-cancel":
      case "pairing-block": {
        const id = pairingDialog;
        if (id) await discoveryAction("cancel",{id,block:action === "pairing-block"});
        return;
      }
      case "settings-receive":
        if (settingsData.receiveMode !== value) return savePageSettings({receiveMode:value});
        return;
      case "settings-nickname":
        return savePageSettings({nickname:settingsPage.querySelector("#settings-nickname").value.trim()});
      case "settings-folder": {
        try {
          await api("/folder","POST",{});
          if (settingsCategory === "transfer") settingsFeedback("已打开接收目录");
        } catch (error) {
          if (settingsCategory === "transfer") settingsFeedback(error.message,true);
        }
        return;
      }
      case "settings-directory": {
        if (settingsSaving) return;
        settingsSaving = true;
        try {
          const result = await api("/settings/directory","POST",{});
          applySettings(result);
          if (settingsCategory === "transfer" && !settingsPage.hidden) {
            settingsSaving = false;
            renderSettings();
            if (result.changed) settingsFeedback("设置已保存");
          }
        } catch (error) {
          if (settingsCategory === "transfer") settingsFeedback(error.message,true);
        } finally { settingsSaving = false; syncSettingsControls(); }
        return;
      }
      case "settings-reset-directory": {
        if (settingsSaving) return;
        settingsSaving = true;
        try {
          applySettings(await api("/settings","POST",{receiveDirectory:null}));
          if (settingsCategory === "transfer" && !settingsPage.hidden) {
            settingsSaving = false;
            renderSettings();
            settingsFeedback("设置已保存");
          }
        } catch (error) {
          if (settingsCategory === "transfer") settingsFeedback(error.message,true);
        } finally { settingsSaving = false; syncSettingsControls(); }
        return;
      }
      case "settings-network": {
        settingsNetworkExpanded = !settingsNetworkExpanded;
        const toggle = settingsPage.querySelector('[data-action="settings-network"]');
        toggle.textContent = settingsNetworkExpanded ? "收起详情" : "查看详情";
        toggle.setAttribute("aria-expanded",String(settingsNetworkExpanded));
        settingsPage.querySelector("#settings-network-details").hidden = !settingsNetworkExpanded;
        return syncSettingsNetwork();
      }
      case "accept-incoming":
      case "reject-incoming":
        await api(`/incoming/${value}/${action === "accept-incoming" ? "accept" : "reject"}`,"POST",{});
        return poll();
      case "update":
        return checkUpdate(true);
      case "install-update":
        if (!availableUpdate) return;
        dialogView("正在更新", '<p id="update-stage" role="status">正在检查安装包…</p><progress id="update-progress" aria-label="安装包下载进度" hidden></progress><p id="update-download-size" hidden></p>',
          button("取消更新","cancel-update",{disabled:true}));
        try {
          const {update} = await api("/update/install","POST",{version:availableUpdate.latest});
          watchedUpdate = update.id;
          showUpdateProgress(update);
        } catch (error) { updateResult("更新未完成",error.message); }
        return;
      case "cancel-update":
        if (watchedUpdate === undefined) return;
        showUpdateProgress((await api("/update/cancel","POST",{id:watchedUpdate})).update);
        return;
      case "refresh":
        return poll();
      case "start":
        current = await api("/start","POST",{address:current.discovery?.address || sortedNetworks()[0]?.address,qr:true});
        syncMessageSession(current);
        qrOpen = null;
        joinOptionsOpen = discoveryGuideOpen = false;
        return render();
      case "join-options":
        joinOptionsOpen = !joinOptionsOpen;
        if (!joinOptionsOpen) discoveryGuideOpen = false;
        render();
        if (joinOptionsOpen) host.querySelector("#wait-options")?.scrollIntoView({block:"nearest"});
        return;
      case "discovery-guide":
        if (!discoveryGuideOpen && current.discovery?.ready && current.discovery.mode === "off") {
          await discoveryAction("mode",{enabled:true});
        }
        discoveryGuideOpen = !discoveryGuideOpen;
        render();
        if (discoveryGuideOpen) host.querySelector("#wait-discovery-guide")?.scrollIntoView({block:"nearest"});
        return;
      case "copy-share-address":
        if (!current.qrAvailable) return;
        try { await navigator.clipboard.writeText(current.url); }
        catch { return handle("address"); }
        return showNotice("地址已复制");
      case "qr":
        if(current.qrAvailable===false)return dialogView("连接码分享","<p>开启后，持有连接码的浏览器设备可加入当前分享。浏览器连接采用原有 HTTP 传输。</p>",button("取消","close")+button("显示连接码","qr-enable",{type:"primary"}));
        qrOpen = !qrOpen;
        render();
        if (qrOpen) host.querySelector("#qr-box")?.scrollIntoView({block:"nearest"});
        return;
      case "qr-enable":
        current = await api("/qr-enable","POST",{});
        qrOpen = true;
        dialog.close();
        render();
        host.querySelector("#qr-box")?.scrollIntoView({block:"nearest"});
        return;
      case "browser-deny":
      case "browser-allow":
        await api("/browser-decision","POST",{id:value,decision:action === "browser-allow" ? "allow" : "deny"});
        if (dialog.querySelector(".browser-request")?.dataset.id === value) dialog.close();
        return poll();
      case "copy-ip":
        try { await navigator.clipboard.writeText(current.browserAddress); return showNotice("浏览器地址已复制"); }
        catch { return dialogView("浏览器加入地址",`<input aria-label="浏览器加入地址" value="${safe(current.browserAddress)}" readonly>`,button("关闭","close")); }
      case "address":
        return dialogView("连接地址",`<p>手机和电脑需在同一局域网。</p><input id="copy-address" aria-label="连接地址" value="${safe(current.url)}" readonly>`,
          button("关闭","close") + button("复制","copy",{type:"primary",glyph:"copy"}));
      case "copy": {
        const field = document.getElementById("copy-address");
        field.select();
        try {
          await navigator.clipboard.writeText(field.value);
          return showNotice("地址已复制");
        } catch (error) { return showNotice("地址已选中，可手动复制"); }
      }
      case "close":
        return dialog.close();
      case "end":
        if (current.files.some(file => !["done","rejected"].includes(file.status))) return dialogView("结束分享？",
          "<p>未完成的传输将停止。</p>",button("取消","close") + button("结束分享","confirm-end",{type:"primary"}));
        return handle("confirm-end");
      case "confirm-end":
        if (dialog.open) dialog.close();
        current = await api("/end","POST",{});
        syncMessageSession(current);
        return render();
      case "choose": {
        if (choosingNative) return;
        choosingNative = true;
        render();
        try {
          await api("/pick","POST",{});
          return await poll();
        } finally {
          choosingNative = false;
          render();
        }
      }
      case "folder":
        await api("/folder","POST",{});
        return showNotice("已打开接收目录");
      case "reveal":
        await api("/reveal/" + value,"POST",{});
        return showNotice("已在资源管理器中定位文件");
      case "downloads": {
        setGuestMenu(false,true);
        if (nativeDownloads) {
          location.href = prefix + "/downloads";
          return;
        }
        return dialogView("下载记录","<p>请在浏览器菜单中打开「下载内容」。</p>",button("关闭","close"));
      }
      case "reconnect":
        if (nativeReconnect) location.href = prefix + "/reconnect";
        return;
      case "open-received":
      case "open-sent":
        if (nativeOpenFiles && localFileToken.test(value)) location.href = prefix + "/" + action + "/" + value;
        return;
      case "tab":
        tab = value;
        if (tab === "messages") markMessagesRead();
        else if (receiveTabActive()) markReceivedFilesRead();
        return render();
      case "message-send":
        return sendText();
      case "nickname": {
        dialogView(mobile ? "我的昵称" : "设备昵称",`<input id="message-nickname" aria-label="设备昵称" maxlength="24" value="${safe(messageNickname)}" placeholder="自动分配昵称">`,(mobile ? "" : button("取消","close")) + button("保存","save-nickname",{type:"primary"}),mobile);
        if(mobile) dialog.querySelector("#message-nickname").focus();
        return;
      }
      case "save-nickname": {
        const name = dialog.querySelector("#message-nickname")?.value.trim() || "";
        if (/[\x00-\x1f\x7f-\x9f]/.test(name)) return showNotice("设备昵称不能包含控制字符");
        if (!mobile) applySettings(await api("/settings","POST",{nickname:name}));
        messageNickname = name;
        try { localStorage.setItem("lan-share-nickname",name); } catch (error) {}
        dialog.close();
        if (nativeIdentity) location.href = prefix + "/message-nickname#" + encodeURIComponent(name);
        render();
        if (mobile) void poll();
        return;
      }
      case "copy-message":
        return copyMessage(value);
      case "select":
        if (mobile && (terminal || networkDown)) return;
        picker.click();
        return;
      case "download":
        return requestDownload(value);
      case "download-all": {
        if (terminal) return;
        if (networkDown) return showNotice("等待电脑重新连接");
        const ids = current.files.filter(wantedDownload).map(file => file.id);
        for (const id of ids) downloadClicks.set(id,Date.now());
        location.href = prefix + "/batch#" + ids.join(",");
        return;
      }
    }
  }

  document.addEventListener("click", async event => {
    if (guestMenuOpen && !event.target.closest(".guest-menu-anchor")) setGuestMenu(false);
    if (event.target.closest(".android-link")) setGuestMenu(false,true);
    const control = event.target.closest("button[data-action]");
    if (!control || control.disabled) return;
    control.disabled = true;
    try {
      await handle(control.dataset.action,control.dataset.value);
    } catch (error) {
      showNotice(error.message);
    } finally {
      if (control.dataset.action !== "cancel-update") {
        const pair = current.discovery?.pairing;
        control.disabled = control.dataset.action === "pairing-confirm" ? !pair || pair.confirmed || pairingConfirming === pair.id || pair.until <= Date.now() :
          control.dataset.action === "message-send" && (messageSending || !messageDraft.trim() || !current.active || networkDown || terminal);
      }
    }
  });
  host.addEventListener("change", event => {
    if (event.target.id === "adapter") {
      syncNetworkPicker(event.target);
      if (current.discovery) void discoveryAction("network",{address:event.target.value}).catch(error=>showNotice(error.message));
    }
  });
  document.addEventListener("input",event=>{
    if(event.target.id==="trust-search"){trustQuery=event.target.value;syncTrustManager();}
  });
  dialog.addEventListener("click",event => {
    const options = dialog.querySelector("#pairing-options");
    if (options && !options.hidden && !event.target.closest("#pairing-options, .pairing-more")) setPairingOptions(false);
  });
  dialog.addEventListener("cancel",event=>{
    const deny = dialog.querySelector('[data-action="browser-deny"]');
    if (deny) { event.preventDefault(); deny.click(); return; }
    const cancelUpdate = dialog.querySelector('[data-action="cancel-update"]');
    if (cancelUpdate) {
      event.preventDefault();
      if (!cancelUpdate.disabled) cancelUpdate.click();
    }
    if (pairingDialog) {
      event.preventDefault();
      if (dialog.querySelector("#pairing-options")?.hidden === false) setPairingOptions(false,true);
      else void handle("pairing-cancel","").catch(error=>showNotice(error.message));
    }
  });
  host.addEventListener("input", event => {
    if (event.target.id === "join-url") {
      joinAddress = event.target.value;
      if (joinAddressError) {
        joinAddressError = "";
        render();
      }
      return;
    }
    if (event.target.id !== "message-text") return;
    messageDraft = event.target.value;
    resizeMessageEditor(event.target);
    if (messageAttempt && messageAttempt.text !== messageDraft) messageAttempt = null;
    const send = host.querySelector('[data-action="message-send"]');
    if (send) send.disabled = messageSending || !messageDraft.trim();
  });
  host.addEventListener("submit", async event => {
    if (event.target.id !== "join-address-form") return;
    event.preventDefault();
    if (joinAddressSending || current.discovery?.connecting) return;
    joinAddressError = "";
    if (!joinAddress.trim()) {
      joinAddressError = "请输入 IP 地址或完整连接地址";
    } else {
      joinAddressSending = true;
      render();
      try {
        const result = await api("/join/address","POST",{address:joinAddress.trim(),network:current.discovery?.address});
        if (result.guestPath) return location.replace(result.guestPath);
        current = result; // IP pairing continues through the existing confirmation dialog.
      } catch (error) { joinAddressError = error.message; }
      finally { joinAddressSending = false; }
    }
    render();
    host.querySelector("#join-url")?.focus({preventScroll:true});
  });
  host.addEventListener("pointerdown", event => {
    if (mobile && document.activeElement?.id === "message-text" && event.target.closest('[data-action="message-send"]')) event.preventDefault();
  });
  host.addEventListener("keydown", event => {
    if (event.key === "Escape" && guestMenuOpen) {
      event.preventDefault();
      setGuestMenu(false,true);
      return;
    }
    if (event.target.id === "join-url" && event.key === "Escape" && !event.isComposing) {
      event.preventDefault();
      void handle("join-address");
    }
    if (!mobile && event.target.id === "message-text" && event.key === "Enter" && !event.shiftKey && !event.isComposing && event.keyCode !== 229) {
      event.preventDefault(); void sendText();
    }
  });
  if (nativeLeave) window.lanShareGuestBack = () => {
    if (guestMenuOpen) setGuestMenu(false,true);
    else void handle("guest-leave");
    return true;
  };
  settingsPage.addEventListener("keydown", event => {
    if (event.target.id === "settings-nickname" && event.key === "Enter" && !event.isComposing && !settingsSaving) {
      event.preventDefault();
      settingsPage.querySelector('[data-action="settings-nickname"]').click();
    }
  });
  picker.addEventListener("change", () => {
    const files = [...picker.files];
    const pickedTokens = window.lanSharePickedFileTokens;
    delete window.lanSharePickedFileTokens;
    picker.value = "";
    const tokens = nativeOpenFiles && Array.isArray(pickedTokens) && pickedTokens.length === files.length ? pickedTokens : [];
    void enqueue(files, tokens).catch(error => showNotice(error.message));
  });
  host.addEventListener("dragenter", event => {
    const target = event.target.closest(".drop");
    if (!target) return;
    event.preventDefault();
    dragDepth++;
    target.dataset.dragging = "";
  });
  host.addEventListener("dragover", event => {
    if (event.target.closest(".drop")) event.preventDefault();
  });
  host.addEventListener("dragleave", event => {
    const target = event.target.closest(".drop");
    if (!target) return;
    dragDepth = Math.max(0,dragDepth - 1);
    if (!dragDepth) target.removeAttribute("data-dragging");
  });
  host.addEventListener("drop", event => {
    const target = event.target.closest(".drop");
    if (!target) return;
    event.preventDefault();
    target.removeAttribute("data-dragging");
    dragDepth = 0;
    void enqueue([...event.dataTransfer.files]).catch(error => showNotice(error.message));
  });
  void poll().then(() => { if (!mobile && current.canUpdate) void checkUpdate(false); });
  if (mobile) {
    updateMessageViewport();
    window.addEventListener("resize",updateMessageViewport);
    window.visualViewport?.addEventListener("resize",updateMessageViewport);
  }
  setInterval(() => { void poll(); }, 800);
  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible") {
      if (settingsPage.hidden) {
        if (tab === "messages" && unreadMessages) { markMessagesRead(); render(); }
        else if (receiveTabActive() && unreadFiles) { markReceivedFilesRead(); render(); }
      }
      void poll();
    }
  });
})();
