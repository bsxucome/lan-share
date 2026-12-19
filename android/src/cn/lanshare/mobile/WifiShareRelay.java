package cn.lanshare.mobile;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import javax.net.SocketFactory;

/** Streams one share through sockets on its selected Wi-Fi network. */
final class WifiShareRelay implements AutoCloseable {
    private static final int MAX_HEADER_BYTES = 16384;
    private static final int MAX_REQUEST_BODY = 4 * 1024 * 1024;
    private final ServerSocket listener;
    private final SocketFactory wifiSockets;
    private final Upstream secureUpstream;
    private final InetSocketAddress remote;
    private final String remoteHost;
    private final String remotePath;
    private final String localHost;
    private final String localPath = "/s/" + UUID.randomUUID().toString().replace("-", "")
            + UUID.randomUUID().toString().replace("-", "");
    private final ThreadPoolExecutor clients = new ThreadPoolExecutor(
            0, 12, 30, TimeUnit.SECONDS, new SynchronousQueue<>());
    private final Set<Socket> connections = new HashSet<>();

    interface Upstream { Socket open() throws IOException; }

    WifiShareRelay(URL share, SocketFactory wifiSockets) throws IOException {
        this(share,wifiSockets,null);
    }

    WifiShareRelay(URL share, Upstream secureUpstream) throws IOException {
        this(share,null,secureUpstream);
    }

    private WifiShareRelay(URL share, SocketFactory wifiSockets, Upstream secureUpstream) throws IOException {
        this.wifiSockets = wifiSockets;
        this.secureUpstream = secureUpstream;
        remote = new InetSocketAddress(InetAddress.getByName(share.getHost()), share.getPort());
        remoteHost = share.getAuthority();
        remotePath = share.getPath();
        listener = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
        localHost = "127.0.0.1:" + listener.getLocalPort();
        Thread accept = new Thread(this::acceptClients, "LanShare-Wifi");
        accept.setDaemon(true);
        accept.start();
    }

    String url() { return "http://" + localHost + localPath; }

    private void acceptClients() {
        while (!listener.isClosed()) {
            try {
                Socket socket = track(listener.accept());
                try {
                    clients.execute(() -> forward(socket));
                } catch (RejectedExecutionException ignored) {
                    untrack(socket);
                    closeSocket(socket);
                }
            } catch (IOException ignored) {
                break;
            }
        }
    }

    private Socket track(Socket socket) throws IOException {
        synchronized (connections) {
            if (!listener.isClosed()) {
                connections.add(socket);
                return socket;
            }
        }
        closeSocket(socket);
        throw new IOException("Share connection closed");
    }

    private void untrack(Socket socket) {
        synchronized (connections) { connections.remove(socket); }
    }

    private void forward(Socket socket) {
        Socket remoteSocket = null;
        try (Socket client = socket) {
            client.setSoTimeout(15000);
            InputStream request = new BufferedInputStream(client.getInputStream());
            OutputStream response = client.getOutputStream();
            String requestLine = readLine(request, MAX_HEADER_BYTES);
            if (requestLine == null) return;
            String[] firstLine = requestLine.split(" ", -1);
            if (firstLine.length != 3 || !("HTTP/1.1".equals(firstLine[2]) || "HTTP/1.0".equals(firstLine[2]))) {
                reject(response, "400 Bad Request");
                return;
            }
            String method = firstLine[0];
            String path = upstreamPath(firstLine[1]);
            if (path == null || !("GET".equals(method) || "HEAD".equals(method)
                    || "POST".equals(method) || "PUT".equals(method))) {
                reject(response, "404 Not Found");
                return;
            }
            Map<String, String> headers = readHeaders(request, MAX_HEADER_BYTES - requestLine.length() - 2);
            if (!localHost.equals(headers.get("host")) || headers.containsKey("transfer-encoding")) {
                reject(response, "400 Bad Request");
                return;
            }
            int length = Integer.parseInt(headers.getOrDefault("content-length", "0"));
            if (length < 0 || length > MAX_REQUEST_BODY) {
                reject(response, "413 Content Too Large");
                return;
            }
            boolean responded = false;
            remoteSocket = track(secureUpstream == null ? wifiSockets.createSocket() : secureUpstream.open());
            try (Socket upstream = remoteSocket) {
                if (secureUpstream == null) upstream.connect(remote, 3500);
                upstream.setSoTimeout(30000);
                OutputStream outgoing = upstream.getOutputStream();
                StringBuilder head = new StringBuilder(method).append(' ').append(path)
                        .append(" HTTP/1.1\r\nHost: ").append(remoteHost).append("\r\nConnection: close\r\n");
                for (String name : new String[]{"content-length", "content-type", "range", "if-range", "x-file-offset"}) {
                    if (headers.containsKey(name)) head.append(name).append(": ").append(headers.get(name)).append("\r\n");
                }
                outgoing.write((head + "\r\n").getBytes(StandardCharsets.ISO_8859_1));
                byte[] buffer = new byte[32768];
                for (int remaining = length; remaining > 0; ) {
                    int count = request.read(buffer, 0, Math.min(remaining, buffer.length));
                    if (count < 0) throw new EOFException();
                    outgoing.write(buffer, 0, count);
                    remaining -= count;
                }
                InputStream incoming = upstream.getInputStream();
                for (int count; (count = incoming.read(buffer)) != -1; ) {
                    responded = true;
                    response.write(buffer, 0, count);
                }
            } catch (IOException ignored) {
                if (!responded) reject(response, "502 Bad Gateway");
                return;
            }
            if (!responded) reject(response, "502 Bad Gateway");
        } catch (IOException | NumberFormatException ignored) {
            // A canceled WebView request or download needs no reply.
        } finally {
            untrack(socket);
            if (remoteSocket != null) untrack(remoteSocket);
        }
    }

    private String upstreamPath(String path) {
        if (path.equals(localPath) || path.startsWith(localPath + "/api/")) {
            return remotePath + path.substring(localPath.length());
        }
        switch (path) {
            case "/app.js": case "/app.css": case "/icon.svg": case "/qr.js": return path;
            default: return null;
        }
    }

    static Map<String, String> readHeaders(InputStream input, int remaining) throws IOException {
        Map<String, String> headers = new LinkedHashMap<>();
        for (;;) {
            String line = readLine(input, remaining);
            if (line == null) throw new EOFException();
            if (line.isEmpty()) return headers;
            remaining -= line.length() + 2;
            int colon = line.indexOf(':');
            if (colon < 1) throw new IOException("Invalid header");
            String name = line.substring(0, colon).toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).trim();
            if (headers.put(name, value) != null) throw new IOException("Repeated header");
        }
    }

    static String readLine(InputStream input, int max) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int ch; (ch = input.read()) != -1; ) {
            if (ch == '\r') {
                if (input.read() != '\n') throw new IOException("Invalid line ending");
                return bytes.toString("ISO-8859-1");
            }
            if (ch < ' ' && ch != '\t' || bytes.size() >= max) throw new IOException("Invalid HTTP header");
            bytes.write(ch);
        }
        return null;
    }

    private static void reject(OutputStream response, String status) throws IOException {
        response.write(("HTTP/1.1 " + status + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
    }

    private static void closeSocket(Socket socket) {
        try { socket.close(); } catch (IOException ignored) {}
    }

    @Override public void close() {
        try { listener.close(); } catch (IOException ignored) {}
        clients.shutdown();
        Set<Socket> active;
        synchronized (connections) {
            active = new HashSet<>(connections);
            connections.clear();
        }
        if (active.isEmpty()) return;
        Thread disconnect = new Thread(() -> active.forEach(WifiShareRelay::closeSocket), "LanShare-Disconnect");
        disconnect.setDaemon(true);
        disconnect.start();
    }
}
