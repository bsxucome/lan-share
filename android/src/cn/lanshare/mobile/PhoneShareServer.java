package cn.lanshare.mobile;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

final class PhoneShareServer implements AutoCloseable {
    private static final int CHUNK = 4 * 1024 * 1024;
    private static final String[] ASSETS = {"index.html", "app.js", "app.css", "qr.js", "icon.svg"};
    private static final String[] TYPES = {"text/html", "text/javascript", "text/css", "text/javascript", "image/svg+xml"};
    private final Context app;
    private final ContentResolver resolver;
    private final InetAddress address;
    private final int prefixLength;
    private final boolean wifi;
    private final ServerSocket listener;
    private final String host;
    private final boolean secure;
    private ServerSocket qrListener;
    private ServerSocket browserListener;
    private String browserHost;
    private final Map<String,BrowserRequest> browserTickets = new LinkedHashMap<>();
    private BrowserRequest latestRequest;
    private long nextRequestTime;

    static final class BrowserRequest {
        final String ip;
        final String code = String.format(java.util.Locale.ROOT,"%06d",new java.security.SecureRandom().nextInt(900000)+100000);
        final long until = android.os.SystemClock.elapsedRealtime()+60000;
        Boolean allowed;
        BrowserRequest(String ip) { this.ip = ip; }
    }
    private String qrHost;
    private final Map<Integer,PeerIdentity> securePeers = new ConcurrentHashMap<>();
    private final String prefix = "/s/" + randomId() + randomId().substring(0, 16);
    private final Map<String, Entry> files = new LinkedHashMap<>();
    private final Map<String, Entry> uploads = new LinkedHashMap<>();
    private final Map<String, Message> messages = new LinkedHashMap<>();
    private int unreadHostMessages;
    private int unreadHostFiles;
    private final Map<String, Integer> messageSenders = new LinkedHashMap<>();
    private final Map<String, Peer> peers = new LinkedHashMap<>();
    private int nextMessageSender = 1;
    private final Set<Socket> sockets = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final ThreadPoolExecutor clients = new ThreadPoolExecutor(0, 12, 30, TimeUnit.SECONDS,
            new SynchronousQueue<>());
    private volatile boolean active = true;
    private volatile long lastSeen;
    private volatile String peer = "对方设备";
    private static final class PeerIdentity {
        final String id,ip;
        PeerIdentity(String id,String ip){this.id=id;this.ip=ip;}
    }

    static final class Peer {
        final String name, ip, kind;
        final long lastSeen;
        Peer(String name, String ip, String kind) { this.name = name; this.ip = ip; this.kind = kind; lastSeen = System.currentTimeMillis(); }
    }

    static final class Message {
        final String id = randomId();
        final String owner;
        final String text;
        final String ip;
        final int sender;
        final String name;

        Message(String owner, int sender, String name, String text, String ip) {
            this.owner = owner;
            this.sender = sender;
            this.name = name;
            this.text = text;
            this.ip = ip;
        }

        boolean fromHost() { return "host".equals(owner); }
    }

    static final class Entry {
        final String id = randomId();
        final String name;
        final long size;
        final boolean outgoing;
        final File stage;
        volatile Uri file;
        volatile long offset;
        volatile String status;

        Entry(String name, long size, boolean outgoing, Uri file, File stage) {
            this.name = name;
            this.size = size;
            this.outgoing = outgoing;
            this.file = file;
            this.stage = stage;
            status = outgoing ? "ready" : "paused";
        }
    }

    PhoneShareServer(Context context, InetAddress address, int prefixLength, boolean wifi) throws IOException {
        this(context,address,prefixLength,wifi,false);
    }

    PhoneShareServer(Context context, InetAddress address, int prefixLength, boolean wifi, boolean secure) throws IOException {
        app = context.getApplicationContext();
        resolver = app.getContentResolver();
        this.address = address;
        this.prefixLength = prefixLength;
        this.wifi = wifi;
        this.secure = secure;
        listener = new ServerSocket();
        InetAddress bound = secure ? InetAddress.getByName("127.0.0.1") : address;
        listener.bind(secure ? new InetSocketAddress(bound,0) : new InetSocketAddress(0), 16);
        host = bound.getHostAddress() + ":" + listener.getLocalPort();
        startListener(listener,host);
        for (int port : new int[]{80,0}) {
            try {
                browserListener = new ServerSocket(port,16,address);
                browserHost = localIp() + ":" + browserListener.getLocalPort();
                startListener(browserListener,browserHost);
                break;
            } catch (IOException | SecurityException unavailable) {
                if (port == 0) android.util.Log.w("LanShare","无法开启浏览器加入",unavailable);
            }
        }
    }

    private void startListener(ServerSocket server,String expectedHost) {
        Thread thread = new Thread(() -> accept(server,expectedHost), "LanShare-Host");
        thread.setDaemon(true);
        thread.start();
    }

    synchronized void enableQr() throws IOException {
        if (!secure || qrListener != null) return;
        if (!active) throw new IOException("分享已结束");
        qrListener = new ServerSocket();
        try { qrListener.bind(new InetSocketAddress(address,0),16); }
        catch(IOException error){qrListener.close();qrListener=null;throw error;}
        qrHost = address.getHostAddress()+":"+qrListener.getLocalPort();
        startListener(qrListener,qrHost);
    }
    String url() { return "http://" + (qrHost == null ? host : qrHost) + prefix; }
    String internalUrl() { return "http://" + host + prefix; }
    boolean secureOnly() { return secure && qrHost == null; }
    boolean listening(){return !listener.isClosed();}
    void associate(int port,String id,String ip){securePeers.put(port,new PeerIdentity(id,ip));}
    boolean linked() { return active && lastSeen != 0 && System.currentTimeMillis() - lastSeen < 11000; }
    String peer() { return peer; }
    boolean isWifi() { return wifi; }
    String localIp() { return address.getHostAddress(); }

    synchronized List<Peer> connectedPeers() {
        if (!active) return Collections.emptyList();
        long now = System.currentTimeMillis();
        java.util.Iterator<Peer> records = peers.values().iterator();
        while (records.hasNext()) if (now - records.next().lastSeen >= 11000) records.remove();
        return new ArrayList<>(peers.values());
    }

    private synchronized int senderNumber(String owner) {
        if (!messageSenders.containsKey(owner)) messageSenders.put(owner, "host".equals(owner) ? 0 : nextMessageSender++);
        return messageSenders.get(owner);
    }

    private static String defaultPeerName(String kind, int sender) {
        String type;
        switch (kind) {
            case "computer": type = "电脑"; break;
            case "android-app":
            case "android-web": type = "安卓手机"; break;
            case "ios": type = "iOS 设备"; break;
            default: type = "设备"; break;
        }
        return String.format(java.util.Locale.ROOT,"%s %02d",type,sender);
    }

    private synchronized void recordPeer(Uri request, String ip, String userAgent,PeerIdentity securePeer) {
        if (!active) return;
        String client = request.getQueryParameter("client");
        String nickname = request.getQueryParameter("nickname");
        String kind = request.getQueryParameter("kind");
        if (kind == null || !kind.matches("android-app|android-web|ios|computer|browser")) {
            kind = userAgent != null && userAgent.contains("Android") ? "android-web" : userAgent != null && userAgent.contains("iPhone") ? "ios" : "browser";
        }
        if (client != null && client.matches("[a-f0-9]{24}")) {
            String owner = securePeer == null ? "client:" + client : "native:" + securePeer.id;
            int sender = senderNumber(owner);
            String name = validNickname(nickname) ? nickname.trim() : "";
            if (name.isEmpty()) name = defaultPeerName(kind,sender);
            peers.remove("legacy:" + ip);
            peers.put(owner,new Peer(name,ip,kind));
        } else {
            for (Map.Entry<String, Peer> item : peers.entrySet()) if (item.getKey().startsWith("client:") && item.getValue().ip.equals(ip)) return;
            peers.put("legacy:" + ip,new Peer(userAgent != null && userAgent.contains("Android") ? "另一台手机" : "对方设备",ip,kind));
        }
    }

    private synchronized void removePeer(Uri request, String ip, PeerIdentity securePeer) throws BadRequest {
        String client = request.getQueryParameter("client");
        if (client == null || !client.matches("[a-f0-9]{24}")) throw new BadRequest(400, "连接身份无效");
        String owner = securePeer == null ? "client:" + client : "native:" + securePeer.id;
        Peer device = peers.get(owner);
        if (securePeer != null || device != null && device.ip.equals(ip)) peers.remove(owner);
        if (peers.isEmpty()) lastSeen = 0;
    }

    synchronized List<Entry> entries() {
        List<Entry> records = new ArrayList<>(files.values());
        Collections.reverse(records);
        return records;
    }

    synchronized List<Message> messages() { return new ArrayList<>(messages.values()); }

    synchronized int unreadHostMessages() { return unreadHostMessages; }

    synchronized void markHostMessagesRead() { unreadHostMessages = 0; }

    synchronized int unreadHostFiles() { return unreadHostFiles; }

    synchronized void markHostFilesRead() { unreadHostFiles = 0; }

    static String nickname(Context context) {
        return context.getSharedPreferences("message-identity", Context.MODE_PRIVATE).getString("nickname", "");
    }

    static void saveNickname(Context context, String nickname) {
        context.getSharedPreferences("message-identity", Context.MODE_PRIVATE).edit().putString("nickname", nickname.trim()).apply();
    }

    static boolean validNickname(String nickname) {
        if (nickname == null || nickname.length() > 24) return false;
        for (int i = 0; i < nickname.length(); i++) if (Character.isISOControl(nickname.charAt(i))) return false;
        return true;
    }

    static String clientId(Context context) {
        android.content.SharedPreferences preferences = context.getSharedPreferences("message-identity", Context.MODE_PRIVATE);
        String id = preferences.getString("client", "");
        if (!id.matches("[a-f0-9]{24}")) {
            id = randomId().substring(0, 24);
            preferences.edit().putString("client", id).apply();
        }
        return id;
    }

    synchronized void sendText(String text) throws IOException {
        String name=nickname(app);if(secure&&name.isEmpty())name=android.os.Build.MODEL;
        try { addMessage("host", randomId().substring(0, 24), text, address.getHostAddress(), name); }
        catch (BadRequest error) { throw new IOException(error.getMessage()); }
    }

    private synchronized Message addMessage(String owner, String id, String text, String ip, String nickname) throws BadRequest {
        if (!active) throw new BadRequest(410, "分享已结束");
        if (!id.matches("[a-f0-9]{24}") || text == null || text.trim().isEmpty() || text.length() > 4000)
            throw new BadRequest(400, "请输入不超过 4000 字的文本消息");
        String key = owner + ":" + id;
        Message existing = messages.get(key);
        if (existing != null) {
            if (!existing.text.equals(text)) throw new BadRequest(409, "消息编号已使用");
            return existing;
        }
        if (messages.size() >= 1000) throw new BadRequest(429, "本次分享的消息已满，请重新开启分享");
        if (!validNickname(nickname)) throw new BadRequest(400, "设备昵称无效");
        int sender = senderNumber(owner);
        String name = nickname.trim();
        if (name.isEmpty()) name = sender == 0 ? "分享手机" : String.format(java.util.Locale.ROOT, "设备 %02d", sender);
        Message message = new Message(owner, sender, name, text, ip);
        messages.put(key, message);
        if (!message.fromHost()) unreadHostMessages++;
        return message;
    }

    private JSONObject messageView(Message message, String owner) throws JSONException {
        return new JSONObject().put("id", message.id).put("text", message.text).put("ip", message.ip)
                .put("sender", message.sender).put("name", message.name)
                .put("own", message.owner.equals(owner));
    }

    private synchronized JSONObject messageState(String owner) throws JSONException, BadRequest {
        if (!active) throw new BadRequest(410, "分享已结束");
        JSONArray values = new JSONArray();
        for (Message message : messages.values()) values.put(messageView(message, owner));
        return new JSONObject().put("messages", values);
    }

    synchronized void offer(Uri source, String name, long size) throws IOException {
        if (!active) throw new IOException("分享已结束");
        Entry file = new Entry(name, size, true, source, null);
        files.put(file.id, file);
    }

    String browserAddress() { return browserHost; }

    synchronized BrowserRequest pendingBrowser() {
        if (!active || latestRequest == null || latestRequest.allowed != null ||
                latestRequest.until <= android.os.SystemClock.elapsedRealtime()) return null;
        return latestRequest;
    }

    synchronized void decideBrowser(BrowserRequest request,boolean allow) {
        if (request == pendingBrowser()) request.allowed = allow;
    }

    private synchronized void browserStatus(OutputStream out,String ip,String ticket,boolean create)
            throws IOException,JSONException {
        long now = android.os.SystemClock.elapsedRealtime();
        java.util.Iterator<BrowserRequest> entries = browserTickets.values().iterator();
        while (entries.hasNext()) if (entries.next().until <= now) entries.remove();
        BrowserRequest item = browserTickets.get(ticket);
        if (item == null && create) {
            if (pendingBrowser()!=null || browserTickets.size()>=32 || now<nextRequestTime) {
                respond(out,429,"分享方正在处理其他申请，请稍后再试");
                return;
            }
            nextRequestTime = now + 2000;
            item = new BrowserRequest(ip);
            browserTickets.put(ticket,item);
            latestRequest = item;
        }
        if (item == null || !ip.equals(item.ip)) respond(out,410,"申请已过期，请重新申请");
        else if (Boolean.FALSE.equals(item.allowed)) respond(out,403,"分享方已拒绝本次申请");
        else if (Boolean.TRUE.equals(item.allowed)) {
            enableQr();
            sendJson(out,200,new JSONObject().put("url",url()));
        } else sendJson(out,200,new JSONObject().put("code",item.code));
    }

    private void browserEntry(OutputStream out,String ip,String method,String route,String ticket)
            throws IOException,JSONException {
        if (!active) { respond(out,410,"分享已结束"); return; }
        if ("/join".equals(route) && ticket!=null && ticket.matches("[a-f0-9]{32}") &&
                ("POST".equals(method) || "GET".equals(method))) {
            browserStatus(out,ip,ticket,"POST".equals(method));
            return;
        }
        if ("GET".equals(method) && ("/".equals(route) || "/app.css".equals(route) || "/join.js".equals(route))) {
            String file = "/".equals(route) ? "join.html" : route.substring(1);
            String type = file.endsWith(".html") ? "text/html" : file.endsWith(".js") ? "text/javascript" : "text/css";
            try (InputStream body = app.getAssets().open("lan-web-" + file)) {
                ByteArrayOutputStream content = new ByteArrayOutputStream();
                copy(body,content);
                write(out,200,type+"; charset=utf-8",Collections.emptyMap(),content.toByteArray(),false);
            }
            return;
        }
        respond(out,404,"无效的加入请求");
    }

    private void accept(ServerSocket server,String expectedHost) {
        while (!server.isClosed()) {
            try {
                Socket socket = server.accept();
                sockets.add(socket);
                try { clients.execute(() -> serve(socket,expectedHost)); }
                catch (RejectedExecutionException stopped) { closeSocket(socket); sockets.remove(socket); }
            } catch (IOException stopped) { return; }
        }
    }

    private void serve(Socket socket,String expectedHost) {
        try (Socket client = socket) {
            client.setSoTimeout(20000);
            if (!client.getInetAddress().isLoopbackAddress()
                    && (!client.getLocalAddress().equals(address)
                    || !sameSubnet(client.getInetAddress().getAddress(), address.getAddress(), prefixLength))) return;
            InputStream input = new BufferedInputStream(client.getInputStream());
            OutputStream output = new BufferedOutputStream(client.getOutputStream());
            String line = WifiShareRelay.readLine(input, 16384);
            if (line == null) return;
            String[] request = line.split(" ", -1);
            if (request.length != 3 || !("HTTP/1.1".equals(request[2]) || "HTTP/1.0".equals(request[2]))) return;
            Map<String, String> headers = WifiShareRelay.readHeaders(input, 16384 - line.length() - 2);
            // Browsers normally omit :80 in Host even when the user types it.
            boolean defaultHost = expectedHost.equals(browserHost) && expectedHost.endsWith(":80") && localIp().equals(headers.get("host"));
            if ((!expectedHost.equals(headers.get("host")) && !defaultHost) || headers.containsKey("transfer-encoding")) {
                respond(output, 403, "仅允许局域网设备访问");
                return;
            }
            String method = request[0];
            String route = request[1].split("\\?", 2)[0];
            PeerIdentity securePeer = client.getInetAddress().isLoopbackAddress() ? securePeers.get(client.getPort()) : null;
            String peerIp = securePeer == null ? client.getInetAddress().getHostAddress() : securePeer.ip;
            if (expectedHost.equals(browserHost)) {
                browserEntry(output,peerIp,method,route,headers.get("x-join-ticket"));
                return;
            }
            int asset = asset(route);
            if (asset >= 0 && ("GET".equals(method) || "HEAD".equals(method))) {
                try (InputStream body = app.getAssets().open("lan-web-" + ASSETS[asset])) {
                    ByteArrayOutputStream content = new ByteArrayOutputStream();
                    copy(body, content);
                    write(output, 200, TYPES[asset] + "; charset=utf-8", Collections.emptyMap(),
                            content.toByteArray(), "HEAD".equals(method));
                }
                return;
            }
            if (!route.startsWith(prefix + "/api/")) {
                respond(output, 404, "连接码已失效");
                return;
            }
            String operation = route.substring((prefix + "/api").length());
            if ("/state".equals(operation) && "GET".equals(method)) {
                if (active) {
                    lastSeen = System.currentTimeMillis();
                    String ua = headers.get("user-agent");
                    if (ua != null) peer = ua.contains("Android") || ua.contains("iPhone") ? "另一台手机" : "对方设备";
                    recordPeer(Uri.parse(request[1]),peerIp,ua,securePeer);
                }
                sendJson(output, 200, state());
                return;
            }
            if (!active) {
                respond(output, 410, "分享已结束");
                return;
            }
            try {
                if ("/leave".equals(operation) && "POST".equals(method)) {
                    removePeer(Uri.parse(request[1]), peerIp, securePeer);
                    sendJson(output, 200, new JSONObject().put("left", true));
                    return;
                }
                if ("/messages".equals(operation) && ("GET".equals(method) || "POST".equals(method))) {
                    String key = Uri.parse(request[1]).getQueryParameter("client");
                    if (key == null || !key.matches("[a-f0-9]{24}")) throw new BadRequest(400, "消息身份无效");
                    String owner = securePeer == null ? "client:" + key : "native:" + securePeer.id;
                    if ("GET".equals(method)) sendJson(output, 200, messageState(owner));
                    else {
                        int count = bodySize(headers, 65536);
                        ByteArrayOutputStream body = new ByteArrayOutputStream(count);
                        copy(input, body, count);
                        JSONObject data = new JSONObject(body.toString("UTF-8"));
                        Object text = data.opt("text");
                        if (!(text instanceof String)) throw new BadRequest(400, "消息格式无效");
                        Object nickname = data.opt("nickname");
                        if (nickname != null && !(nickname instanceof String)) throw new BadRequest(400, "设备昵称无效");
                        Message message = addMessage(owner, data.optString("id", ""), (String) text,
                                peerIp, nickname == null ? "" : (String) nickname);
                        sendJson(output, 200, new JSONObject().put("message", messageView(message, owner)));
                    }
                    return;
                }
                if ("/upload".equals(operation) && "POST".equals(method)) {
                    int count = bodySize(headers, 65536);
                    ByteArrayOutputStream body = new ByteArrayOutputStream(count);
                    copy(input, body, count);
                    sendJson(output, 200, view(reserve(new JSONObject(body.toString("UTF-8")))));
                    return;
                }
                String[] path = operation.split("/");
                Entry entry;
                synchronized (this) { entry = path.length == 3 ? files.get(path[2]) : null; }
                if (entry != null && !entry.outgoing && "upload".equals(path[1]) && "PUT".equals(method)) {
                    acceptChunk(entry, input, output, headers);
                    return;
                }
                if (entry != null && entry.outgoing && "download".equals(path[1])
                        && ("GET".equals(method) || "HEAD".equals(method))) {
                    download(entry, method, headers, output);
                    return;
                }
                respond(output, 404, "找不到文件");
            } catch (BadRequest error) {
                respond(output, error.status, error.getMessage());
            } catch (JSONException error) {
                respond(output, 400, "文件信息无效");
            }
        } catch (IOException | RuntimeException ignored) {
            // Client cancellation closes only this request.
        } catch (JSONException ignored) {
        } finally {
            sockets.remove(socket);
            securePeers.remove(socket.getPort());
        }
    }

    private synchronized Entry reserve(JSONObject meta) throws IOException, JSONException, BadRequest {
        if (!active) throw new BadRequest(410, "分享已结束");
        String key = meta.getString("key");
        long size = meta.getLong("size");
        if (size < 0 || !key.matches("[A-Za-z0-9_-]{12,100}")) throw new BadRequest(400, "文件信息无效");
        String name = PhoneShareStorage.safeName(meta.getString("name"));
        String identity = key + ":" + size + ":" + name;
        Entry entry = uploads.get(identity);
        if (entry != null) return entry;
        entry = new Entry(name, size, false, null, File.createTempFile("sharing-", ".part", app.getCacheDir()));
        uploads.put(identity, entry);
        files.put(entry.id, entry);
        unreadHostFiles++;
        return entry;
    }

    private void acceptChunk(Entry entry, InputStream input, OutputStream output,
            Map<String, String> headers) throws IOException, JSONException, BadRequest {
        int length = bodySize(headers, CHUNK);
        byte[] chunk = new byte[length];
        int at = 0;
        while (at < length) {
            int n = input.read(chunk, at, length - at);
            if (n < 0) throw new EOFException();
            at += n;
        }
        synchronized (entry) {
            if (!active) throw new BadRequest(410, "分享已结束");
            if ("done".equals(entry.status)) { sendJson(output, 200, view(entry)); return; }
            if (number(headers.get("x-file-offset")) != entry.offset) {
                sendJson(output, 409, new JSONObject().put("offset", entry.offset).put("error", "传输位置已更新"));
                return;
            }
            long remaining = entry.size - entry.offset;
            if (length > remaining || (length == 0 && remaining != 0)) {
                throw new BadRequest(400, "文件块大小无效");
            }
            try {
                try (RandomAccessFile out = new RandomAccessFile(entry.stage, "rw")) {
                    out.seek(entry.offset);
                    out.write(chunk);
                }
                long next = entry.offset + length;
                if (next == entry.size) {
                    entry.file = PhoneShareStorage.publish(app, entry.stage, entry.name);
                    entry.stage.delete();
                    entry.status = "done";
                } else {
                    entry.status = "active";
                }
                entry.offset = next;
            } catch (IOException | RuntimeException failure) {
                entry.status = "paused";
                throw new BadRequest(507, "手机无法保存文件，请检查可用空间");
            }
            sendJson(output, 200, view(entry));
        }
    }

    private void download(Entry entry, String method, Map<String, String> request,
            OutputStream output) throws IOException, BadRequest {
        String etag = "\"" + entry.id + "\"";
        String range = request.get("if-range") == null || etag.equals(request.get("if-range"))
                ? request.get("range") : null;
        long start = 0, end = entry.size - 1;
        Map<String, String> headers = new LinkedHashMap<>();
        if (range != null) {
            java.util.regex.Matcher parsed = java.util.regex.Pattern.compile("bytes=([0-9]*)-([0-9]*)").matcher(range);
            boolean valid = parsed.matches() && entry.size > 0;
            if (valid) {
                if (parsed.group(1).isEmpty()) {
                    long suffix = number(parsed.group(2));
                    valid = suffix > 0;
                    start = Math.max(0, entry.size - Math.max(0, suffix));
                } else {
                    start = number(parsed.group(1));
                    if (!parsed.group(2).isEmpty()) end = Math.min(end, number(parsed.group(2)));
                    valid = start >= 0 && start <= end;
                }
            }
            if (!valid) {
                headers.put("Content-Range", "bytes */" + entry.size);
                write(output, 416, "application/octet-stream", headers, new byte[0], true);
                return;
            }
            headers.put("Content-Range", "bytes " + start + "-" + end + "/" + entry.size);
        }
        long length = end - start + 1;
        headers.put("Accept-Ranges", "bytes");
        headers.put("ETag", etag);
        headers.put("Content-Disposition", "attachment; filename=\"file\"; filename*=UTF-8''"
                + URLEncoder.encode(entry.name, "UTF-8").replace("+", "%20"));
        try (InputStream source = resolver.openInputStream(entry.file)) {
            if (source == null) throw new BadRequest(404, "源文件已不可用");
            if ("HEAD".equals(method)) {
                head(output, range == null ? 200 : 206, "application/octet-stream", headers, length);
                return;
            }
            for (long skipped = 0; skipped < start; ) {
                long count = source.skip(start - skipped);
                if (count == 0) { if (source.read() < 0) throw new BadRequest(404, "源文件已改变"); count = 1; }
                skipped += count;
            }
            head(output, range == null ? 200 : 206, "application/octet-stream", headers, length);
            boolean completed = false;
            if (!"done".equals(entry.status)) entry.status = "active";
            try {
                byte[] buffer = new byte[65536];
                for (long sent = 0; sent < length; ) {
                    int got = source.read(buffer, 0, (int) Math.min(buffer.length, length - sent));
                    if (got < 0) throw new EOFException();
                    output.write(buffer, 0, got);
                    sent += got;
                    entry.offset = Math.max(entry.offset, start + sent);
                }
                output.flush();
                completed = end == entry.size - 1;
            } finally {
                if (completed) entry.status = "done";
                else if (!"done".equals(entry.status)) entry.status = "paused";
            }
        } catch (java.io.FileNotFoundException missing) {
            throw new BadRequest(404, "源文件已不可用");
        }
    }

    private synchronized JSONObject state() throws JSONException {
        JSONArray rows = new JSONArray();
        for (Entry file : entries()) rows.put(view(file));
        String hostName = nickname(app).trim();
        if (hostName.isEmpty()) hostName = android.os.Build.MODEL;
        return new JSONObject().put("active", active).put("linked", linked()).put("peer", "另一台手机").put("files", rows)
                .put("hostName", hostName.isEmpty() ? "安卓手机" : hostName)
                .put("hostIp", address.getHostAddress())
                .put("messageCount", active ? messages.size() : 0);
    }

    private JSONObject view(Entry file) throws JSONException {
        return new JSONObject().put("id", file.id).put("name", file.name).put("size", file.size)
                .put("kind", file.outgoing ? "out" : "in").put("offset", file.offset).put("status", file.status);
    }

    private int asset(String route) {
        if (prefix.equals(route)) return 0;
        for (int i = 1; i < ASSETS.length; i++) if (route.equals("/" + ASSETS[i])) return i;
        return -1;
    }

    private static void respond(OutputStream out, int status, String message) throws IOException, JSONException {
        sendJson(out, status, new JSONObject().put("error", message));
    }

    private static void sendJson(OutputStream out, int status, JSONObject data) throws IOException {
        write(out, status, "application/json; charset=utf-8", Collections.emptyMap(),
                data.toString().getBytes(StandardCharsets.UTF_8), false);
    }

    private static void write(OutputStream out, int status, String type, Map<String, String> headers,
            byte[] content, boolean headOnly) throws IOException {
        head(out, status, type, headers, content.length);
        if (!headOnly) out.write(content);
        out.flush();
    }

    private static void head(OutputStream out, int status, String type, Map<String, String> headers,
            long length) throws IOException {
        StringBuilder response = new StringBuilder("HTTP/1.1 ").append(status).append(" Response\r\n")
                .append("Content-Type: ").append(type).append("\r\nContent-Length: ").append(length)
                .append("\r\nConnection: close\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\n")
                .append("X-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\n")
                .append("Content-Security-Policy: default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self'; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'\r\n");
        for (Map.Entry<String,String> e : headers.entrySet()) response.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
        out.write(response.append("\r\n").toString().getBytes(StandardCharsets.US_ASCII));
        out.flush();
    }

    private static int bodySize(Map<String, String> headers, int max) throws BadRequest {
        long count = number(headers.get("content-length"));
        if (count < 0 || count > max) throw new BadRequest(413, "文件块大小无效");
        return (int) count;
    }

    private static long number(String value) {
        try { return Long.parseLong(value); } catch (NumberFormatException invalid) { return -1; }
    }

    static long copy(InputStream in, OutputStream out) throws IOException {
        byte[] bytes = new byte[65536];
        long count = 0;
        for (int got; (got = in.read(bytes)) != -1; ) { out.write(bytes, 0, got); count += got; }
        return count;
    }

    private static void copy(InputStream in, OutputStream out, int length) throws IOException {
        byte[] bytes = new byte[16384];
        for (int remaining = length; remaining > 0; ) {
            int got = in.read(bytes, 0, Math.min(bytes.length, remaining));
            if (got < 0) throw new EOFException();
            out.write(bytes, 0, got);
            remaining -= got;
        }
    }

    private static boolean sameSubnet(byte[] left, byte[] right, int bits) {
        if (left.length != 4 || right.length != 4 || bits <= 0 || bits > 32) return false;
        for (int i = 0; bits > 0; i++, bits -= 8) {
            int mask = (0xff << (8 - Math.min(8, bits))) & 0xff;
            if (((left[i] ^ right[i]) & mask) != 0) return false;
        }
        return true;
    }

    private static String randomId() { return UUID.randomUUID().toString().replace("-", ""); }
    private static void closeSocket(Socket socket) { try { socket.close(); } catch (IOException ignored) {} }

    void stopAcceptingTransfers() {
        active = false;
        if (browserListener!=null) try { browserListener.close(); } catch(IOException ignored) {}
        for (Socket socket : sockets) closeSocket(socket);
    }

    void end() {
        stopAcceptingTransfers();
        synchronized (this) { messages.clear(); messageSenders.clear(); peers.clear(); }
        for (Entry entry : entries()) {
            if (entry.stage != null) synchronized (entry) {
                if (!"done".equals(entry.status)) entry.stage.delete();
            }
        }
    }

    @Override public void close() {
        end();
        try { listener.close(); } catch (IOException ignored) {}
        if(qrListener!=null)try{qrListener.close();}catch(IOException ignored){}
        clients.shutdown();
    }

    private static final class BadRequest extends Exception {
        final int status;
        BadRequest(int status, String message) { super(message); this.status = status; }
    }
}
