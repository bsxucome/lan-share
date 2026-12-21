package cn.lanshare.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

@SuppressWarnings("deprecation")
final class AppUpdater {
    static final int INSTALL_PERMISSION = 47;
    private static final String API = "https://api.github.com/repos/bsxucome/lan-share/releases/latest";
    private static final String BASE = "https://github.com/bsxucome/lan-share/releases/download/";
    interface HomeState { boolean available(); }
    private final Activity activity;
    private final HomeState home;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private AlertDialog dialog;
    private boolean busy, closed;
    private File pending;

    AppUpdater(Activity activity, HomeState home) { this.activity = activity; this.home = home; }

    private static final class Release {
        String version, url, digest;
        long size;
    }

    private String currentVersion() throws PackageManager.NameNotFoundException {
        return activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0).versionName;
    }

    private static int versionCode(String value) throws IOException {
        if (!value.matches("[0-9]{1,3}\\.[0-9]{1,3}\\.[0-9]{1,3}")) throw new IOException("Invalid version");
        int code = 0;
        for (String part : value.split("\\.")) code = code * 1000 + Integer.parseInt(part);
        return code;
    }

    void check(boolean manual) {
        if (closed) return;
        if (busy) {
            if (manual) android.widget.Toast.makeText(activity, "正在检查更新，请稍候", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        busy = true;
        if (manual) message("检查更新", "正在检查…");
        worker.execute(() -> {
            try {
                String current = currentVersion();
                Release release = latest(current);
                activity.runOnUiThread(() -> {
                    busy = false;
                    if (closed || !home.available() || (manual && (dialog == null || !dialog.isShowing()))) return;
                    if (release == null) { if (manual) message("已是最新版本", "v" + current); return; }
                    dismiss();
                    dialog = new AlertDialog.Builder(activity).setTitle("发现新版本")
                        .setMessage("v" + current + " → v" + release.version)
                        .setNegativeButton("稍后", null).setPositiveButton("立即更新", (d, which) -> download(release)).show();
                });
            } catch (Exception error) { failure(manual, "无法检查更新，请确认网络连接后重试"); }
        });
    }

    private static HttpsURLConnection open(String address) throws IOException {
        URL url = new URL(address);
        for (int attempt = 0; attempt < 6; attempt++) {
            if (!"https".equals(url.getProtocol())) throw new IOException("HTTPS required");
            HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(20000);
            connection.setRequestProperty("User-Agent", "LanShare-Android");
            int status = connection.getResponseCode();
            if (status == 200) return connection;
            String next = connection.getHeaderField("Location");
            connection.disconnect();
            if (status < 300 || status >= 400 || next == null) throw new IOException("HTTP " + status);
            url = new URL(url, next);
        }
        throw new IOException("Too many redirects");
    }

    private static Release latest(String current) throws Exception {
        HttpsURLConnection connection = open(API);
        JSONObject info;
        try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > 2 * 1024 * 1024) throw new IOException("Response too large");
                output.write(buffer, 0, count);
            }
            info = new JSONObject(output.toString("UTF-8"));
        } finally { connection.disconnect(); }
        String tag = info.getString("tag_name");
        if (!tag.startsWith("v")) throw new IOException("Invalid tag");
        String version = tag.substring(1);
        if (info.optBoolean("draft") || info.optBoolean("prerelease") || versionCode(version) <= versionCode(current)) return null;
        String name = "LanShare-Android-v" + version + ".apk";
        String url = BASE + tag + "/" + name;
        JSONArray assets = info.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            long size = asset.optLong("size");
            String digest = asset.optString("digest");
            if (name.equals(asset.optString("name")) && url.equals(asset.optString("browser_download_url")) &&
                digest.matches("(?i)sha256:[0-9a-f]{64}") && size > 0 && size <= 50 * 1024 * 1024) {
                Release release = new Release();
                release.version = version; release.url = url; release.size = size; release.digest = digest.substring(7);
                return release;
            }
        }
        throw new IOException("Release asset missing");
    }

    private void download(Release release) {
        if (busy || closed || !home.available()) return;
        busy = true;
        dismiss();
        dialog = new AlertDialog.Builder(activity).setTitle("正在更新").setMessage("正在下载并校验安装包…")
            .setCancelable(false).show();
        worker.execute(() -> {
            File file = UpdateFileProvider.file(activity);
            try {
                File directory = file.getParentFile();
                if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Cannot create cache");
                MessageDigest hash = MessageDigest.getInstance("SHA-256");
                HttpsURLConnection connection = open(release.url);
                long length = 0;
                try (InputStream input = connection.getInputStream(); FileOutputStream output = new FileOutputStream(file)) {
                    byte[] buffer = new byte[65536];
                    int read;
                    while ((read = input.read(buffer)) != -1) {
                        length += read;
                        if (length > release.size) throw new IOException("Size mismatch");
                        hash.update(buffer, 0, read); output.write(buffer, 0, read);
                    }
                } finally { connection.disconnect(); }
                StringBuilder digest = new StringBuilder();
                for (byte value : hash.digest()) digest.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
                if (length != release.size || !release.digest.equalsIgnoreCase(digest.toString())) throw new IOException("Checksum mismatch");
                PackageManager manager = activity.getPackageManager();
                PackageInfo candidate = manager.getPackageArchiveInfo(file.getAbsolutePath(), PackageManager.GET_SIGNATURES);
                PackageInfo current = manager.getPackageInfo(activity.getPackageName(), PackageManager.GET_SIGNATURES);
                if (candidate == null || !activity.getPackageName().equals(candidate.packageName) ||
                    !release.version.equals(candidate.versionName) || candidate.versionCode <= current.versionCode ||
                    candidate.signatures == null || current.signatures == null ||
                    !new HashSet<>(Arrays.asList(candidate.signatures)).equals(new HashSet<>(Arrays.asList(current.signatures))))
                    throw new IOException("Package identity mismatch");
                activity.runOnUiThread(() -> {
                    busy = false;
                    if (closed) return;
                    dismiss(); pending = file;
                    launchInstaller();
                });
            } catch (Exception error) { file.delete(); failure(true, "下载或安装包校验失败，请重试"); }
        });
    }

    private void launchInstaller() {
        if (pending == null || !pending.isFile() || closed) return;
        try {
            if (Build.VERSION.SDK_INT >= 26 && !activity.getPackageManager().canRequestPackageInstalls()) {
                activity.startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName())), INSTALL_PERMISSION);
                return;
            }
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(UpdateFileProvider.uri(activity), "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(intent);
            pending = null;
        } catch (Exception error) { message("安装更新", "无法打开系统安装器，请检查安装权限。"); }
    }

    void permissionResult() {
        if (pending == null) return;
        if (Build.VERSION.SDK_INT >= 26 && !activity.getPackageManager().canRequestPackageInstalls()) {
            message("安装更新", "请允许安装更新后重试。"); pending = null;
        } else launchInstaller();
    }

    private void failure(boolean manual, String text) {
        activity.runOnUiThread(() -> { busy = false; if (!closed && manual) message("更新未完成", text); });
    }
    private void message(String title, String text) {
        if (closed || activity.isFinishing() || activity.isDestroyed()) return;
        dismiss(); dialog = new AlertDialog.Builder(activity).setTitle(title).setMessage(text).setPositiveButton("关闭", null).show();
    }
    private void dismiss() { if (dialog != null) { dialog.dismiss(); dialog = null; } }
    void close() { closed = true; worker.shutdownNow(); dismiss(); }
}
