package com.tgwgroup.MiRearScreenSwitcher;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.util.Log;
import androidx.annotation.RequiresApi;
import io.flutter.FlutterInjector;
import io.flutter.plugin.common.MethodChannel;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

final class SupportCodeSaver {
    private static final int CREATE_DOCUMENT_REQUEST = 4102;
    private static final String PENDING_ASSET_STATE = "RearCharge.pendingSupportAsset";
    private static final String MIME_TYPE = "image/jpeg";
    private final Activity activity;
    private DocumentRequest pendingDocument;

    SupportCodeSaver(Activity activity) {
        this.activity = activity;
    }

    void restoreState(Bundle state) {
        String asset = state == null ? null : state.getString(PENDING_ASSET_STATE);
        if (asset != null) pendingDocument = new DocumentRequest(asset, null);
    }

    void saveState(Bundle state) {
        if (pendingDocument != null) state.putString(PENDING_ASSET_STATE, pendingDocument.asset);
    }

    void save(Object selection, MethodChannel.Result result) {
        if (!"wechat".equals(selection) && !"alipay".equals(selection)) {
            throw new IllegalArgumentException("Unknown support platform");
        }
        String filename = "RearCharge-" + selection + ".jpg";
        String asset = FlutterInjector.instance().flutterLoader()
                .getLookupKeyForAsset("assets/support/" + selection + ".jpg");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveInBackground(asset, filename, null, result);
            return;
        }

        if (pendingDocument != null) throw new IllegalStateException("A save is already in progress");
        Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(MIME_TYPE)
                .putExtra(Intent.EXTRA_TITLE, filename);
        pendingDocument = new DocumentRequest(asset, result);
        try {
            activity.startActivityForResult(picker, CREATE_DOCUMENT_REQUEST);
        } catch (RuntimeException error) {
            pendingDocument = null;
            throw error;
        }
    }

    void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != CREATE_DOCUMENT_REQUEST || pendingDocument == null) return;
        DocumentRequest request = pendingDocument;
        pendingDocument = null;
        if (resultCode != Activity.RESULT_OK) {
            if (request.result != null) request.result.success("cancelled");
            return;
        }
        Uri destination = data == null ? null : data.getData();
        if (destination == null || !ContentResolver.SCHEME_CONTENT.equals(destination.getScheme())) {
            if (request.result != null) {
                request.result.error("SUPPORT_SAVE_FAILED", "The document destination is unavailable", null);
            }
            return;
        }
        saveInBackground(request.asset, null, destination, request.result);
    }

    private void saveInBackground(String asset, String filename, Uri destination, MethodChannel.Result result) {
        Context app = activity.getApplicationContext();
        new Thread(() -> {
            try {
                if (destination != null) {
                    SupportCodeWrite.run(() -> copyAsset(app, asset, destination), () -> {
                        if (!DocumentsContract.deleteDocument(app.getContentResolver(), destination)) {
                            throw new IOException("The incomplete document could not be removed");
                        }
                    });
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    saveToGallery(app, asset, filename);
                } else {
                    throw new IOException("The gallery destination is unavailable");
                }
                if (result != null) {
                    activity.runOnUiThread(() -> result.success(destination == null ? "gallery" : "document"));
                }
            } catch (IOException | RuntimeException error) {
                Log.w("SupportCodeSaver", "Could not save the support image", error);
                if (result != null) {
                    activity.runOnUiThread(() -> result.error("SUPPORT_SAVE_FAILED", "Could not save the image", null));
                }
            }
        }, "RearCharge-SupportSave").start();
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private static void saveToGallery(Context context, String asset, String filename) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        ContentValues pending = new ContentValues();
        pending.put(MediaStore.Images.Media.DISPLAY_NAME, filename);
        pending.put(MediaStore.Images.Media.MIME_TYPE, MIME_TYPE);
        pending.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/RearCharge");
        pending.put(MediaStore.Images.Media.IS_PENDING, 1);
        Uri collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        Uri destination = resolver.insert(collection, pending);
        if (destination == null) throw new IOException("The gallery could not create the image");
        SupportCodeWrite.run(() -> {
            copyAsset(context, asset, destination);
            ContentValues published = new ContentValues();
            published.put(MediaStore.Images.Media.IS_PENDING, 0);
            if (resolver.update(destination, published, null, null) != 1) {
                throw new IOException("The saved image could not be published");
            }
        }, () -> resolver.delete(destination, null, null));
    }

    private static void copyAsset(Context context, String asset, Uri destination) throws IOException {
        try (InputStream input = context.getAssets().open(asset);
             OutputStream output = context.getContentResolver().openOutputStream(destination, "wt")) {
            if (output == null) throw new IOException("The destination could not be opened");
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        }
    }

    private static final class DocumentRequest {
        final String asset;
        final MethodChannel.Result result;

        DocumentRequest(String asset, MethodChannel.Result result) {
            this.asset = asset;
            this.result = result;
        }
    }
}
