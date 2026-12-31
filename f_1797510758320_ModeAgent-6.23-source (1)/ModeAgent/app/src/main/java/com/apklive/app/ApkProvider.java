package com.apklive.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/** مزوّد بسيط بيقدّم ملفات التطبيق للمSharing — بديل FileProvider بدون مكتبات. */
public class ApkProvider extends ContentProvider {

    public static final String AUTHORITY = "com.apklive.app.apk";

    public static File dir(Context c) {
        File d = new File(c.getCacheDir(), "apks");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    @Override
    public boolean onCreate() { return true; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        // المسار لازم يبقى جوه مجلد المزوّد بس — مينفعش ../ يطلع من المجلد.
        String seg = uri.getLastPathSegment();
        if (seg == null || seg.isEmpty()
                || seg.contains("/") || seg.contains("\\") || seg.contains("..")) {
            throw new FileNotFoundException("bad path");
        }
        File f = new File(dir(getContext()), seg);
        if (!f.exists()) throw new FileNotFoundException("not found: " + seg);
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    /** نوع الملف من امتداده — مش APK دايمًا (PDF مثلًا). */
    @Override
    public String getType(Uri uri) {
        String seg = uri.getLastPathSegment();
        if (seg == null) return "application/octet-stream";
        return FileTools.mime(seg);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) { return null; }

    @Override
    public Uri insert(Uri uri, ContentValues values) { return null; }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
