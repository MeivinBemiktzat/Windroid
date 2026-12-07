package com.windroid.stub;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/**
 * The only component of a per-program launcher APK. Tapping the app-drawer icon forwards to
 * Windroid, which looks the program up by this stub's (unique) package name and runs it.
 */
public class LaunchActivity extends Activity {
    private static final String ACTION_RUN_PROGRAM = "com.windroid.action.RUN_PROGRAM";
    private static final String WINDROID_PACKAGE = "com.windroid";
    private static final String RUN_PROGRAM_ACTIVITY = "com.windroid.ui.RunProgramActivity";
    private static final String EXTRA_STUB_PACKAGE = "stub_package";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent intent = new Intent(ACTION_RUN_PROGRAM);
        intent.setClassName(WINDROID_PACKAGE, RUN_PROGRAM_ACTIVITY);
        intent.putExtra(EXTRA_STUB_PACKAGE, getPackageName());
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Windroid אינה מותקנת", Toast.LENGTH_LONG).show();
        }
        finish();
    }
}
