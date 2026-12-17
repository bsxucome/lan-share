package cn.lanshare.mobile;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

public final class ReceivedFileProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    private File local(Uri uri) {
        if (uri.getPathSegments().size() != 1) throw new IllegalArgumentException("Invalid file");
        try {
            File directory = PhoneShareStorage.folder().getCanonicalFile();
            File file = new File(directory, uri.getLastPathSegment()).getCanonicalFile();
            if (!directory.equals(file.getParentFile()) || !file.isFile()) throw new IOException();
            return file;
        } catch (IOException missing) { throw new IllegalArgumentException("File not available", missing); }
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Only read access is available");
        try { return ParcelFileDescriptor.open(local(uri), ParcelFileDescriptor.MODE_READ_ONLY); }
        catch (IllegalArgumentException invalid) { throw new FileNotFoundException("File not available"); }
    }

    @Override public String getType(Uri uri) { return PhoneShareStorage.mime(local(uri).getName()); }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        File file = local(uri);
        String[] columns = projection == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        MatrixCursor result = new MatrixCursor(columns, 1);
        MatrixCursor.RowBuilder row = result.newRow();
        for (String column : columns) {
            if (OpenableColumns.DISPLAY_NAME.equals(column)) row.add(file.getName());
            else if (OpenableColumns.SIZE.equals(column)) row.add(file.length());
            else row.add(null);
        }
        return result;
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
}
