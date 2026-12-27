const fs = require("node:fs");
const path = require("node:path");
const net = require("node:net");
const tls = require("node:tls");
const dgram = require("node:dgram");
const crypto = require("node:crypto");

const port = 43128;
const timeout = 60000;
const digest = value => crypto.createHash("sha256").update(value).digest();
const fingerprint = value => digest(value).toString("hex");
const random = () => crypto.randomBytes(32).toString("hex");
const base64 = value => Buffer.from(value).toString("base64");
const from64 = value => Buffer.from(value,"base64");
const json = value => Buffer.from(JSON.stringify(value));
const hex = value => typeof value === "string" && /^[a-f0-9]{64}$/.test(value);
const delay = ms => new Promise(resolve => setTimeout(resolve,ms));

function der(tag, ...parts) {
  const value = Buffer.concat(parts);
  const length = value.length < 128 ? Buffer.from([value.length]) : value.length < 256 ? Buffer.from([0x81,value.length]) :
    Buffer.from([0x82,value.length >> 8,value.length & 255]);
  return Buffer.concat([Buffer.from([tag]),length,value]);
}

function makeIdentity(directory) {
  fs.mkdirSync(directory,{recursive:true});
  const file = path.join(directory,"device-identity.json");
  try {
    const saved = JSON.parse(fs.readFileSync(file,"utf8"));
    const key = crypto.createPrivateKey({key:from64(saved.key),format:"der",type:"pkcs8"});
    const certificate = new crypto.X509Certificate(from64(saved.cert));
    if (!certificate.checkPrivateKey(key)) throw Error("设备身份文件无效");
    return {key, certificate, id:fingerprint(certificate.raw)};
  } catch (error) {
    if (error.code !== "ENOENT") throw error;
  }
  const {privateKey:key,publicKey} = crypto.generateKeyPairSync("ec",{namedCurve:"prime256v1"});
  const alg = der(0x30,Buffer.from("06082a8648ce3d040302","hex"));
  const name = der(0x30,der(0x31,der(0x30,Buffer.from("0603550403","hex"),der(0x0c,Buffer.from("LanShare Device")))));
  const time = date => der(0x18,Buffer.from(date.toISOString().replace(/[-:T]/g,"").replace(/\.\d{3}Z$/,"Z")));
  const now = new Date();
  const expiry = new Date(now); expiry.setUTCFullYear(now.getUTCFullYear()+20);
  const tbs = der(0x30,der(0xa0,der(2,Buffer.from([2]))),
    der(2,Buffer.concat([Buffer.from([1]),crypto.randomBytes(15)])),alg,name,
    der(0x30,time(new Date(now.getTime()-86400000)),time(expiry)),name,
    publicKey.export({type:"spki",format:"der"}));
  const cert = der(0x30,tbs,alg,der(3,Buffer.from([0]),crypto.sign("sha256",tbs,key)));
  const certificate = new crypto.X509Certificate(cert);
  const encoded = {key:base64(key.export({type:"pkcs8",format:"der"})),cert:base64(cert)};
  fs.writeFileSync(file,JSON.stringify(encoded),{flag:"wx",mode:0o600});
  return {key,certificate,id:fingerprint(cert)};
}

function certificateOf(encoded) {
  const cert = new crypto.X509Certificate(encoded);
  if (cert.publicKey.asymmetricKeyType !== "ec" || cert.publicKey.asymmetricKeyDetails.namedCurve !== "prime256v1" ||
      !cert.verify(cert.publicKey) || Date.parse(cert.validFrom) > Date.now() || Date.parse(cert.validTo) < Date.now()) throw Error("无效设备证书");
  return cert;
}

function sharedKey(identity, cert) {
  return digest(Buffer.concat([Buffer.from("LanShare discovery v1"),crypto.diffieHellman({
    privateKey:identity.key,publicKey:certificateOf(cert).publicKey,
  })]));
}

function commit(id,nonce) { return fingerprint("LanShare commit v1:"+id+":"+nonce); }

function codeFor(id,first,second,one,two) {
  const hash = digest("LanShare pair v1:"+id+":"+first+":"+second+":"+one+":"+two);
  return String(hash.readUInt32BE(0)%1000000).padStart(6,"0");
}

function frame(socket,value,done) {
  const body = json(value);
  const header = Buffer.alloc(4);
  header.writeUInt32BE(body.length);
  socket.write(Buffer.concat([header,body]),done);
}

function readBytes(socket,length) {
  return new Promise((resolve,reject) => {
    const cleanup = () => {
      socket.off("readable",read); socket.off("end",ended); socket.off("close",ended); socket.off("error",failed);
    };
    const failed = error => { cleanup(); reject(error); };
    const ended = () => failed(Error("连接已结束"));
    function read() {
      const bytes = socket.read(length);
      if (bytes !== null) { cleanup(); resolve(bytes); }
    }
    socket.on("readable",read); socket.once("end",ended); socket.once("close",ended); socket.once("error",failed);
    if (socket.destroyed || socket.readableEnded) return ended();
    read();
  });
}
async function readFrame(socket) {
  const size = (await readBytes(socket,4)).readUInt32BE();
  if (size < 2 || size > 16384) throw Error("连接数据无效");
  return JSON.parse((await readBytes(socket,size)).toString("utf8"));
}

function localSubnet(ip, adapter) {
  const number = address => address.split(".").reduce((value,part) => (value << 8) | Number(part),0);
  return net.isIPv4(ip) && (number(ip) & number(adapter.netmask)) === (number(adapter.address) & number(adapter.netmask));
}

function broadcastAddress(adapter) {
  const ip = adapter.address.split(".").map(Number);
  const mask = adapter.netmask.split(".").map(Number);
  return ip.map((value,i) => value | (255 ^ mask[i])).join(".");
}

class Discovery {
  constructor(directory, name, roles) {
    this.name = name;
    this.roles = roles;
    this.identity = makeIdentity(directory);
    this.file = path.join(directory,"device-trust.json");
    this.trust = new Map();
    this.blocked = new Map();
    this.mode = "trusted";
    try {
      const saved = JSON.parse(fs.readFileSync(this.file,"utf8"));
      if (saved.visibility === "hidden") this.mode = "hidden";
      for (const list of ["trust","blocked"]) for (const record of saved[list] || []) {
        if (hex(record.id) && fingerprint(certificateOf(from64(record.cert)).raw) === record.id) this[list].set(record.id,record);
      }
    } catch (error) {
      if (error.code !== "ENOENT") throw error;
    }
    this.nearbyEnabled = false;
    this.until = 0;
    this.devices = new Map();
    this.grants = new Map();
    this.pair = null;
    this.sockets = new Set();
    this.requests = new Map();
    this.timer = setInterval(() => this.tick(),2400);
    this.timer.unref();
  }

  saveLists() {
    const file = this.file+"."+random()+".tmp";
    try {
      fs.writeFileSync(file,JSON.stringify({visibility:this.mode === "hidden" ? "hidden" : "trusted",trust:[...this.trust.values()],blocked:[...this.blocked.values()]}),{flag:"wx",mode:0o600});
      fs.renameSync(file,this.file);
    } finally { if (fs.existsSync(file)) fs.unlinkSync(file); }
  }
  manage(id,action) {
    const previous = this.trust.get(id) || this.devices.get(id) || this.blocked.get(id);
    if (!previous) return;
    if (action === "unblock") this.blocked.delete(id);
    else {
      this.trust.delete(id);
      if (action === "block") {
        this.blocked.set(id,previous);
        this.devices.delete(id);
        for (const [key,grant] of this.grants) if (grant.peer === id) this.grants.delete(key);
        for (const socket of this.sockets) if (socket.peerId === id) socket.destroy();
      }
    }
    this.saveLists();
  }

  async start(adapter) {
    if (!adapter) return;
    if (this.adapter?.address === adapter.address && this.tlsServer && this.udp) return;
    this.stopNetwork();
    this.adapter = adapter;
    const options = {key:this.identity.key.export({type:"pkcs8",format:"pem"}),cert:this.identity.certificate.toString(),
      requestCert:true,rejectUnauthorized:false,minVersion:"TLSv1.2",handshakeTimeout:5000};
    const server = tls.createServer(options,socket => {
      socket.on("error",() => {});
      this.sockets.add(socket);
      socket.once("close",() => this.sockets.delete(socket));
      if (this.sockets.size > 36) return socket.destroy();
      this.incoming(socket).catch(() => socket.destroy());
    });
    server.on("tlsClientError",() => {});
    server.maxConnections=48;
    this.tlsServer = server;
    // IP joins use the TCP counterpart of the UDP discovery port.
    await new Promise((resolve,reject) => {
      const listening = () => { server.off("error",failed); resolve(); };
      const failed = error => {
        server.off("listening",listening);
        if (error.code !== "EADDRINUSE") return reject(error);
        // Keep QR and nearby pairing usable if another instance owns the IP port.
        server.once("error",reject);
        server.listen(0,adapter.address,resolve);
      };
      server.once("error",failed);
      server.listen(port,adapter.address,listening);
    });
    server.on("error",() => {});
    const udp = dgram.createSocket({type:"udp4",reuseAddr:true});
    this.udp = udp;
    udp.on("message",(bytes,remote) => this.receive(bytes,remote));
    udp.on("error",() => {});
    await new Promise((resolve,reject) => { udp.once("error",reject); udp.bind(port,"0.0.0.0",resolve); });
    udp.setBroadcast(true);
    this.tick();
  }
  stopNetwork() {
    if (this.pair) this.pair.socket?.destroy();
    for (const socket of this.sockets) socket.destroy();
    for (const listener of [this.udp,this.tlsServer]) if (listener) try { listener.close(); } catch {}
    this.udp = null;
    this.tlsServer = null;
    this.devices.clear();
    this.grants.clear();
  }
  close() { clearInterval(this.timer); this.stopNetwork(); }

  makeDiscoverable(enabled) {
    if (!enabled) return this.endHosting(true);
    this.nearbyEnabled = true;
    this.until = Date.now()+300000;
    this.tick();
  }
  setTrustedDiscovery(enabled) {
    this.mode = enabled ? "trusted" : "hidden";
    this.saveLists();
    this.tick();
  }
  publicNow() { return Date.now() < this.until; }

  endHosting(nearbyOnly = false) {
    this.nearbyEnabled = false;
    this.until = 0;
    if (this.pair && !this.pair.initiator && !(nearbyOnly && this.pair.byIp)) this.pair.socket.destroy();
  }
  snapshot() {
    const devices = [...this.devices.values()].filter(device => !this.blocked.has(device.id));
    return {
      mode:this.publicNow() ? "public" : this.nearbyEnabled && this.mode === "trusted" ? "trusted" : "off",
      visibility:this.mode, until:this.until, ready:Boolean(this.tlsServer && this.udp),
      trusted:[...this.trust.values()].map(item => ({id:item.id,name:item.name,kind:item.kind,ip:item.ip,online:false,...devices.find(d => d.id === item.id)}))
        .map(({cert,lastSeen,port,...item}) => item),
      others:devices.filter(item => !this.trust.has(item.id)).map(({cert,lastSeen,port,...item}) => item),
      blocked:[...this.blocked.values()].map(({id,name,kind,ip}) => ({id,name,kind,ip})),
      ipReady:this.tlsServer?.listening && this.tlsServer.address().port === port,
      connecting:this.pair?.peer.id || this.pair?.peer.ip,
      pairing:this.pair?.code && !this.pair.automatic ? {id:this.pair.id,peer:this.pair.peer.name,ip:this.pair.peer.ip,kind:this.pair.peer.kind,
        code:this.pair.code,until:this.pair.until,confirmed:this.pair.confirmed,trust:this.pair.remember} : null,
    };
  }
  tick() {
    const now = Date.now();
    if (this.until && now >= this.until) this.until = 0;
    for (const [id,record] of this.devices) if (now-record.lastSeen > 11000) this.devices.delete(id);
    for (const [id,when] of this.requests) if (now-when > 120000) this.requests.delete(id);
    for (const [id,grant] of this.grants) if (!grant.valid()) this.grants.delete(id);
    if (!this.nearbyEnabled || !this.udp || !this.tlsServer?.listening || !this.roles.hosting(this.adapter.address)) return;
    const value = {id:this.identity.id,name:this.name() || "我的电脑",kind:"computer",port:this.tlsServer.address().port,time:now,cert:base64(this.identity.certificate.raw)};
    const payload = json(value);
    const send = packet => {try {this.udp.send(json(packet),port,broadcastAddress(this.adapter));} catch {}};
    if (this.publicNow()) send({v:2,type:"public",payload:base64(payload),signature:base64(crypto.sign("sha256",payload,this.identity.key))});
    if (this.mode === "hidden") return;
    for (const [id,peer] of this.trust) {
      try {
        const nonce = crypto.randomBytes(12);
        const cipher = crypto.createCipheriv("aes-256-gcm",sharedKey(this.identity,from64(peer.cert)),nonce);
        const encrypted = Buffer.concat([cipher.update(payload),cipher.final(),cipher.getAuthTag()]);
        send({v:2,type:"private",from:this.identity.id,to:id,nonce:base64(nonce),body:base64(encrypted)});
      } catch {}
    }
  }
  receive(bytes,remote) {
    if (bytes.length > 6000 || !this.adapter || !localSubnet(remote.address,this.adapter)) return;
    try {
      const packet = JSON.parse(bytes.toString("utf8"));
      if (packet.v !== 2) return;
      let payload;
      if (packet.type === "private") {
        if (packet.to !== this.identity.id || this.blocked.has(packet.from)) return;
        const peer = this.trust.get(packet.from);
        if (!peer) return;
        const encrypted = from64(packet.body);
        const decipher = crypto.createDecipheriv("aes-256-gcm",sharedKey(this.identity,from64(peer.cert)),from64(packet.nonce));
        decipher.setAuthTag(encrypted.subarray(-16));
        payload = Buffer.concat([decipher.update(encrypted.subarray(0,-16)),decipher.final()]);
        if (JSON.parse(payload).id !== packet.from) return;
      } else if (packet.type === "public") {
        payload = from64(packet.payload);
        const candidate = JSON.parse(payload);
        if (this.blocked.has(candidate.id)) return;
        if (!crypto.verify("sha256",payload,certificateOf(from64(candidate.cert)).publicKey,from64(packet.signature))) return;
      } else return;
      const item = JSON.parse(payload);
      if (!hex(item.id) || item.id === this.identity.id || this.blocked.has(item.id) ||
          fingerprint(certificateOf(from64(item.cert)).raw) !== item.id ||
          !["computer","phone"].includes(item.kind) || typeof item.name !== "string" || item.name.length > 80 ||
          !Number.isInteger(item.port) || item.port < 1 || item.port > 65535 ||
          !Number.isFinite(item.time) || Math.abs(Date.now()-item.time)>30000) return;
      if (!this.devices.has(item.id) && this.devices.size >= 256) return;
      this.devices.set(item.id,{id:item.id,name:item.name,kind:item.kind,cert:item.cert,ip:remote.address,port:item.port,lastSeen:Date.now(),online:true});
    } catch {}
  }

  peer(socket) {
    const cert = certificateOf(socket.getPeerCertificate().raw);
    const id = fingerprint(cert.raw);
    const ip = socket.remoteAddress.replace(/^::ffff:/,"");
    if (!this.adapter || !localSubnet(ip,this.adapter) || this.blocked.has(id)) throw Error("设备未获授权");
    socket.peerId = id;
    return {id,cert:base64(cert.raw),ip};
  }
  connect(peer) {
    const socket = tls.connect({host:peer.ip,port:peer.port,key:this.identity.key.export({type:"pkcs8",format:"pem"}),
      localAddress:this.adapter.address,cert:this.identity.certificate.toString(),rejectUnauthorized:false,minVersion:"TLSv1.2"});
    socket.on("error",() => {});
    this.sockets.add(socket); socket.once("close",() => this.sockets.delete(socket));
    return socket;
  }
  async authenticate(socket, peer) {
    socket.setTimeout(6000,() => socket.destroy());
    await new Promise((resolve,reject) => {
      socket.once("secureConnect",resolve);
      socket.once("error",reject);
      socket.once("close",() => reject(Error("连接失败")));
    });
    const actual = this.peer(socket);
    if (peer.id !== undefined && actual.id !== peer.id) throw Error("设备身份已变化");
    return actual;
  }
  async openTransport(peer,grant) {
    const socket = this.connect(peer);
    try {
      await this.authenticate(socket,peer);
      frame(socket,{op:"data",grant});
      if ((await readFrame(socket)).op !== "ready") throw Error("分享未获授权");
      socket.setTimeout(0);
      return socket;
    } catch (error) { socket.destroy(); throw error; }
  }
  async outgoing(id, ip = "") {
    if (this.pair) throw Error("正在连接其他设备");
    if (ip && (!this.adapter || !localSubnet(ip,this.adapter))) throw Error("设备不在同一局域网");
    const peer = ip ? {ip,port,name:ip,kind:"computer"} : this.devices.get(id);
    if (!peer || this.blocked.has(id)) throw Error("设备不在线");
    const socket = this.connect(peer);
    const pair = {id:random(),socket,peer,initiator:true,byIp:Boolean(ip),until:Date.now()+timeout,confirmed:false,remember:false};
    this.pair = pair;
    try {
      const actual = await this.authenticate(socket,peer);
      if (ip) Object.assign(peer,actual);
      socket.setTimeout(70000);
      await this.pairing(pair);
    } finally {
      socket.destroy();
      if (this.pair === pair) this.pair = null;
    }
  }
  async incoming(socket) {
    socket.setTimeout(70000,() => socket.destroy());
    const peer = this.peer(socket);
    const first = await readFrame(socket);
    if (first.op === "data") return this.tunnel(socket,peer.id,first.grant);
    const byIp = first.byIp === true && socket.localPort === port;
    if (first.op !== "pair" || first.flow !== 2 || this.pair || !this.roles.hosting(this.adapter.address) ||
        (!byIp && (!this.nearbyEnabled || (!this.publicNow() && (this.mode === "hidden" || !this.trust.has(peer.id))))) || !hex(first.id) || !hex(first.commit) ||
        !["phone","computer"].includes(first.kind) || typeof first.name !== "string" || first.name.length > 80) throw Error("连接请求不允许");
    const last = this.requests.get(peer.ip) || 0;
    if (Date.now()-last < 2500) throw Error("请求过于频繁");
    this.requests.set(peer.ip,Date.now());
    const pair = {id:first.id,socket,peer:{...peer,kind:first.kind,name:first.name},initiator:false,byIp,until:Date.now()+timeout,confirmed:false,remember:false};
    this.pair = pair;
    try { await this.pairing(pair,first); }
    finally { socket.destroy(); if (this.pair === pair) this.pair = null; }
  }
  async pairing(pair,first) {
    const {socket,id,peer,initiator} = pair;
    const nonce = random();
    const trusted = this.trust.has(peer.id);
    if (initiator) {
      frame(socket,{op:"pair",flow:2,id,commit:commit(id,nonce),trusted,byIp:pair.byIp,name:this.name() || "我的电脑",kind:"computer",port:this.tlsServer.address().port});
      first = await readFrame(socket);
      if (first.op !== "challenge" || first.flow !== 2 || first.id !== id || !hex(first.commit)) throw Error("连接验证无效");
      if (pair.byIp) {
        if (!["phone","computer"].includes(first.kind) || typeof first.name !== "string" || first.name.length > 80) throw Error("分享设备信息无效");
        peer.name = first.name;
        peer.kind = first.kind;
      }
      frame(socket,{op:"reveal",nonce});
    } else {
      frame(socket,{op:"challenge",flow:2,id,commit:commit(id,nonce),trusted,port:this.tlsServer.address().port,
        ...(pair.byIp ? {name:this.name() || "我的电脑",kind:"computer"} : {})});
    }
    const reveal = await readFrame(socket);
    if (reveal.op !== "reveal" || !hex(reveal.nonce) || commit(id,reveal.nonce) !== first.commit) throw Error("连接验证无效");
    if (!initiator) frame(socket,{op:"reveal",nonce});
    pair.code = codeFor(id,initiator ? this.identity.id : peer.id,initiator ? peer.id : this.identity.id,
      initiator ? nonce : reveal.nonce,initiator ? reveal.nonce : nonce);
    if (trusted && first.trusted === true) { pair.automatic = true; this.confirm(id,true); }
    const remote = await readFrame(socket);
    if (remote.op !== "confirm") throw Error("对方取消连接");
    while (!pair.confirmed && Date.now()<pair.until && !socket.destroyed) await delay(100);
    if (!pair.confirmed || socket.destroyed) throw Error("连接验证已超时");
    if (initiator) {
      const share = await readFrame(socket);
      if (share.op !== "share" || !hex(share.grant) || !/^http:\/\/127\.0\.0\.1:\d{1,5}\/s\/[a-f0-9]{48}$/.test(share.url)) throw Error("分享地址无效");
      this.roles.openClient(new URL(share.url),peer,() => this.openTransport(peer,share.grant));
      await new Promise((resolve,reject) => frame(socket,{op:"ack"},error => error ? reject(error) : resolve()));
    } else {
      const share = this.roles.openHost(this.adapter.address);
      const grant = random();
      this.grants.set(grant,{peer:peer.id,...share});
      try {
        frame(socket,{op:"share",grant,url:share.url});
        if ((await readFrame(socket)).op !== "ack") throw Error("连接未完成");
      } catch (error) { this.grants.delete(grant); throw error; }
    }
    if (pair.remember) { this.trust.set(peer.id,peer); this.saveLists(); }
  }
  confirm(id,remember) {
    const pair = this.pair;
    if (!pair || pair.id !== id || pair.confirmed || Date.now() >= pair.until || !pair.code) throw Error("验证已失效");
    pair.confirmed = true; pair.remember = Boolean(remember);
    frame(pair.socket,{op:"confirm"});
  }
  cancel(id,block=false) {
    const pair = this.pair;
    if (!pair || pair.id !== id) return;
    if (block) {this.blocked.set(pair.peer.id,pair.peer);this.trust.delete(pair.peer.id);this.devices.delete(pair.peer.id);this.saveLists();}
    pair.socket.destroy();
  }
  async tunnel(socket,peer,grantId) {
    const grant = this.grants.get(grantId);
    if (!grant || grant.peer !== peer || !grant.valid()) throw Error("分享未获授权");
    const url = new URL(grant.url);
    const upstream = net.connect(Number(url.port),url.hostname);
    upstream.on("error",() => socket.destroy());
    socket.on("close",() => upstream.destroy());
    upstream.on("close",() => socket.destroy());
    await new Promise((resolve,reject) => {upstream.once("connect",resolve);upstream.once("error",reject);});
    grant.identify?.(upstream,peer,socket.remoteAddress.replace(/^::ffff:/,""));
    frame(socket,{op:"ready"});
    socket.setTimeout(0);
    socket.pipe(upstream);upstream.pipe(socket);
  }
}

module.exports = {Discovery,makeIdentity,codeFor,commit,sharedKey,localSubnet};
