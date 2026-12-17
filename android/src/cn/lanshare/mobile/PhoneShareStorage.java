package cn.lanshare.mobile;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

final class PhoneShareStorage {
    private PhoneShareStorage() {}

    static String safeName(String value) {
        String name = value.replaceAll("[/\\\\:*?\"<>|\\p{Cntrl}]", "_").trim().replaceFirst("^[. ]+", "");
        if (name.length() > 160) name = name.substring(0, 160);
        return name.isEmpty() ? "文件" : name;
    }

    static String mime(String name) {
        int dot = name.lastIndexOf('.');
        String type = dot < 0 ? null : MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(name.substring(dot + 1).toLowerCase(Locale.ROOT));
        return type == null ? "application/octet-stream" : type;
    }

    static File folder() {
        return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "局域网分享");
    }

    static Uri publish(Context app, File stage, String name) throws IOException {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver resolver = app.getContentResolver();
            ContentValues item = new ContentValues();
            item.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            item.put(MediaStore.MediaColumns.MIME_TYPE, mime(name));
            item.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/局域网分享/");
            item.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri saved = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, item);
            if (saved == null) throw new IOException("No download destination");
            boolean finished = false;
            try {
                try (InputStream in = new FileInputStream(stage); OutputStream out = resolver.openOutputStream(saved)) {
                    if (out == null) throw new IOException("No download output");
                    PhoneShareServer.copy(in, out);
                }
                ContentValues publish = new ContentValues();
                publish.put(MediaStore.MediaColumns.IS_PENDING, 0);
                if (resolver.update(saved, publish, null, null) != 1) throw new IOException("Download unavailable");
                finished = true;
                return saved;
            } finally {
                if (!finished) resolver.delete(saved, null, null);
            }
        }
        File folder = folder();
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("No download folder");
        int dot = name.lastIndexOf('.');
        String stem = dot <= 0 ? name : name.substring(0, dot);
        String ext = dot <= 0 ? "" : name.substring(dot);
        File saved = new File(folder, name);
        for (int count = 2; !saved.createNewFile(); count++) {
            saved = new File(folder, stem + " (" + count + ")" + ext);
        }
        boolean completed = false;
        try {
            try (InputStream in = new FileInputStream(stage); OutputStream out = new FileOutputStream(saved)) {
                PhoneShareServer.copy(in, out);
            }
            completed = true;
        } finally {
            if (!completed) saved.delete();
        }
        return new Uri.Builder().scheme("content").authority(app.getPackageName() + ".received")
                .appendPath(saved.getName()).build();
    }

    static void offer(ContentResolver resolver, PhoneShareServer server, Uri uri) throws IOException {
        String name = uri.getLastPathSegment();
        long size = -1;
        try (Cursor info = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE},
                null, null, null)) {
            if (info != null && info.moveToFirst()) {
                if (!info.isNull(0)) name = info.getString(0);
                if (!info.isNull(1)) size = info.getLong(1);
            }
        }
        if (size < 0) {
            try (AssetFileDescriptor source = resolver.openAssetFileDescriptor(uri, "r")) {
                if (source != null) size = source.getLength();
            }
        }
        if (size < 0) {
            try (InputStream in = resolver.openInputStream(uri)) {
                if (in == null) throw new IOException("No readable source");
                size = 0;
                byte[] buffer = new byte[65536];
                for (int n; (n = in.read(buffer)) != -1; ) size += n;
            }
        }
        server.offer(uri, safeName(name == null ? "文件" : name), size);
    }
}
