package com.winlator;

import android.Manifest;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;

import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.container.Drive;
import com.winlator.core.AppUtils;
import com.winlator.core.FileUtils;
import com.winlator.core.LocaleHelper;
import com.winlator.core.PreloaderDialog;
import com.winlator.windroid.HomeShortcuts;
import com.winlator.xenvironment.RootFS;
import com.winlator.xenvironment.RootFSInstaller;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.Executors;

/**
 * Windroid entry point for running a Windows program directly:
 *  - "Open with Windroid" on an .exe / .msi / .bat / .lnk from any file manager, browser or share sheet;
 *  - a program pinned to the Android home screen (see {@link HomeShortcuts}).
 *
 * The program is started in the default container; if the user has no container yet, one is
 * created automatically, so a first-time user only has to tap the file.
 */
public class LaunchActivity extends AppCompatActivity {
    public static final String ACTION_LAUNCH = "com.windroid.action.LAUNCH";
    public static final String PREF_DEFAULT_CONTAINER = "windroid_default_container_id";
    public static final String EXTRA_STANDALONE = "windroid_standalone";
    private static final String INBOX_DIR = ".wine/drive_c/Windroid/Inbox";

    private final PreloaderDialog preloaderDialog = new PreloaderDialog(this);
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.setSystemLocale(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppUtils.setActivityTheme(this);
        super.onCreate(savedInstanceState);

        if (!isSetupComplete()) {
            AppUtils.showToast(this, R.string.windroid_finish_setup_first);
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
            return;
        }

        Intent intent = getIntent();
        String action = intent.getAction();

        if (ACTION_LAUNCH.equals(action)) {
            launchPinned(intent);
        }
        else if (Intent.ACTION_VIEW.equals(action) || Intent.ACTION_SEND.equals(action)) {
            Uri uri = Intent.ACTION_SEND.equals(action) ? intent.getParcelableExtra(Intent.EXTRA_STREAM) : intent.getData();
            if (uri == null) {
                finish();
                return;
            }
            launchUri(uri);
        }
        else finish();
    }

    private boolean isSetupComplete() {
        boolean hasStorage = ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        RootFS rootFS = RootFS.find(this);
        return hasStorage && rootFS.isValid() && rootFS.getVersion() >= RootFSInstaller.LATEST_VERSION;
    }

    private void launchPinned(Intent intent) {
        ContainerManager manager = new ContainerManager(this);
        Container container = manager.getContainerById(intent.getIntExtra("container_id", 0));
        String shortcutPath = intent.getStringExtra("shortcut_path");
        String execPath = intent.getStringExtra("exec_path");
        String target = shortcutPath != null ? shortcutPath : execPath;

        if (container == null || target == null || !new File(target).exists()) {
            AppUtils.showToast(this, R.string.windroid_program_not_found);
            finish();
            return;
        }
        startProgram(container, shortcutPath, execPath);
    }

    private void launchUri(final Uri uri) {
        final String displayName = queryDisplayName(uri);
        if (!HomeShortcuts.isLaunchable(displayName)) {
            AppUtils.showToast(this, R.string.windroid_unsupported_file);
            finish();
            return;
        }

        preloaderDialog.show(R.string.windroid_preparing_program);
        obtainDefaultContainer((container) -> {
            if (container == null) {
                preloaderDialog.close();
                AppUtils.showToast(this, R.string.windroid_unable_to_create_container);
                finish();
                return;
            }

            Executors.newSingleThreadExecutor().execute(() -> {
                String path = resolveProgramPath(uri, displayName, container);
                handler.post(() -> {
                    preloaderDialog.close();
                    if (path == null) {
                        AppUtils.showToast(this, R.string.windroid_program_not_found);
                        finish();
                    }
                    else startProgram(container, null, path);
                });
            });
        });
    }

    private void startProgram(Container container, String shortcutPath, String execPath) {
        Intent intent = new Intent(this, XServerDisplayActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.putExtra("container_id", container.id);
        intent.putExtra(EXTRA_STANDALONE, true);
        if (shortcutPath != null) intent.putExtra("shortcut_path", shortcutPath);
        else intent.putExtra("exec_path", execPath);
        startActivity(intent);
        finish();
    }

    // ---------------------------------------------------------------- containers

    private interface ContainerCallback {
        void call(Container container);
    }

    private void obtainDefaultContainer(ContainerCallback callback) {
        ContainerManager manager = new ContainerManager(this);
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(this);
        Container container = manager.getContainerById(preferences.getInt(PREF_DEFAULT_CONTAINER, 0));
        if (container == null && !manager.getContainers().isEmpty()) container = manager.getContainers().get(0);

        if (container != null) {
            manager.activateContainer(container);
            callback.call(container);
            return;
        }

        try {
            JSONObject data = new JSONObject();
            data.put("name", getString(R.string.app_name));
            data.put("drives", defaultDrives());
            manager.createContainerAsync(data, (newContainer) -> {
                if (newContainer != null) {
                    preferences.edit().putInt(PREF_DEFAULT_CONTAINER, newContainer.id).apply();
                    manager.activateContainer(newContainer);
                }
                callback.call(newContainer);
            });
        }
        catch (JSONException e) {
            callback.call(null);
        }
    }

    /** Default drives plus F: = the whole shared storage, so programs can be run in place. */
    public static String defaultDrives() {
        return Container.DEFAULT_DRIVES + "F:" + Environment.getExternalStorageDirectory().getPath();
    }

    // ---------------------------------------------------------------- files

    private String queryDisplayName(Uri uri) {
        String name = null;
        if (ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            try (Cursor cursor = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) name = cursor.getString(0);
            }
            catch (Exception e) {}
        }
        if (name == null) name = uri.getLastPathSegment();
        if (name == null) name = "program.exe";
        int slash = name.lastIndexOf('/');
        return slash >= 0 ? name.substring(slash + 1) : name;
    }

    /**
     * Prefer running the program in place (so that DLLs and data files next to it are found).
     * If its location is not visible to Wine, copy it into the container's C: drive.
     */
    private String resolveProgramPath(Uri uri, String displayName, Container container) {
        String direct = findDirectPath(uri);
        if (direct != null) {
            File file = new File(direct);
            if (file.isFile() && file.canRead() && isOnContainerDrive(file.getAbsolutePath(), container)) return file.getAbsolutePath();
        }

        File inbox = new File(container.getRootDir(), INBOX_DIR);
        if (!inbox.isDirectory() && !inbox.mkdirs()) return null;
        File dest = new File(inbox, displayName.replaceAll("[\\\\/:*?\"<>|]", "_"));

        try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(dest)) {
            if (in == null) return null;
            byte[] buffer = new byte[64 * 1024];
            int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
        }
        catch (Exception e) {
            FileUtils.delete(dest);
            return null;
        }
        return dest.getAbsolutePath();
    }

    private static boolean isOnContainerDrive(String path, Container container) {
        for (Drive drive : container.drivesIterator()) {
            String drivePath = drive.path.endsWith("/") ? drive.path : drive.path + "/";
            if (path.startsWith(drivePath)) return true;
        }
        return false;
    }

    private String findDirectPath(Uri uri) {
        String scheme = uri.getScheme();
        if (ContentResolver.SCHEME_FILE.equals(scheme)) return uri.getPath();
        if (!ContentResolver.SCHEME_CONTENT.equals(scheme)) return null;

        String storageRoot = Environment.getExternalStorageDirectory().getPath();
        try {
            if (DocumentsContract.isDocumentUri(this, uri)) {
                String docId = DocumentsContract.getDocumentId(uri);
                String authority = uri.getAuthority();
                if ("com.android.externalstorage.documents".equals(authority)) {
                    String[] parts = docId.split(":", 2);
                    if (parts.length == 2 && "primary".equalsIgnoreCase(parts[0])) return storageRoot + "/" + parts[1];
                }
                else if ("com.android.providers.downloads.documents".equals(authority) && docId.startsWith("raw:")) {
                    return docId.substring(4);
                }
            }
        }
        catch (Exception e) {}

        // Many file managers expose the real path inside their FileProvider URI.
        String path = uri.getPath();
        if (path != null) {
            int index = path.indexOf(storageRoot);
            if (index >= 0) return path.substring(index);
            index = path.indexOf("/sdcard/");
            if (index >= 0) return storageRoot + path.substring(index + 7);
        }
        return null;
    }
}
