package com.monetcarlos.monetsu.dhizukucompat;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;

public final class DhizukuCompatProvider extends ContentProvider {
    static final String MANAGER = "com.monetcarlos.monetsu";

    static boolean trustedManager(Context context) {
        return context.getPackageManager().checkSignatures(context.getPackageName(), MANAGER)
                == PackageManager.SIGNATURE_MATCH;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Context context = getContext();
        if (!"client".equals(method) || extras == null || context == null || !trustedManager(context)) return null;
        String caller = getCallingPackage();
        int uid = Binder.getCallingUid();
        var callback = extras.getBinder("client");
        if (caller == null || callback == null) return null;
        Bundle request = new Bundle();
        request.putString("caller_package", caller);
        request.putInt("caller_uid", uid);
        request.putBinder("client", callback);
        long identity = Binder.clearCallingIdentity();
        try {
            return context.getContentResolver().call(Uri.parse("content://" + MANAGER + ".dhizuku_server.provider"),
                    "compat_client", null, request);
        } catch (IllegalArgumentException | SecurityException ignored) {
            return null;
        } finally {
            Binder.restoreCallingIdentity(identity);
        }
    }

    @Override public Cursor query(Uri uri, String[] columns, String selection, String[] arguments, String order) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] arguments) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] arguments) { return 0; }
}
