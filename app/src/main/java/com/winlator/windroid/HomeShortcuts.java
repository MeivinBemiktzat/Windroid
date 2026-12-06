package com.winlator.windroid;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;

import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;

import com.winlator.LaunchActivity;
import com.winlator.R;
import com.winlator.core.AppUtils;

/**
 * Windroid: pins a Windows program to the Android home screen, so it starts
 * like a regular Android app (icon on the launcher, one tap to run).
 */
public final class HomeShortcuts {
    private HomeShortcuts() {}

    /**
     * @param shortcutPath path of a Winlator .desktop shortcut, or null
     * @param execPath     unix path of an .exe/.lnk/.bat/.msi inside the container, or null
     */
    public static void pin(Context context, int containerId, String shortcutPath, String execPath, String label, Bitmap icon) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            AppUtils.showToast(context, R.string.pin_shortcut_not_supported);
            return;
        }

        Intent intent = new Intent(context, LaunchActivity.class);
        intent.setAction(LaunchActivity.ACTION_LAUNCH);
        intent.putExtra("container_id", containerId);
        if (shortcutPath != null) intent.putExtra("shortcut_path", shortcutPath);
        if (execPath != null) intent.putExtra("exec_path", execPath);

        String target = shortcutPath != null ? shortcutPath : String.valueOf(execPath);
        String id = "windroid-" + containerId + "-" + Integer.toHexString(target.hashCode());

        IconCompat iconCompat;
        if (icon != null) {
            iconCompat = IconCompat.createWithBitmap(Bitmap.createScaledBitmap(icon, 192, 192, true));
        }
        else iconCompat = IconCompat.createWithResource(context, R.mipmap.ic_launcher);

        String shortLabel = label == null || label.isEmpty() ? context.getString(R.string.app_name) : label;
        ShortcutInfoCompat info = new ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(shortLabel.length() > 24 ? shortLabel.substring(0, 24) : shortLabel)
            .setLongLabel(shortLabel)
            .setIcon(iconCompat)
            .setIntent(intent)
            .build();

        if (ShortcutManagerCompat.requestPinShortcut(context, info, null)) {
            AppUtils.showToast(context, R.string.pin_shortcut_requested);
        }
        else AppUtils.showToast(context, R.string.pin_shortcut_not_supported);
    }

    public static boolean isLaunchable(String fileName) {
        String name = fileName.toLowerCase(java.util.Locale.ENGLISH);
        return name.endsWith(".exe") || name.endsWith(".msi") || name.endsWith(".lnk") ||
               name.endsWith(".bat") || name.endsWith(".cmd") || name.endsWith(".com");
    }
}
