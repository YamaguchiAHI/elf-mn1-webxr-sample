package com.ahi.webeye;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * 「共有」→「MN1 Browser で開く」: takes the first web address of the shared text and opens it in
 * the browser, starting the app if it is not running (the address then goes in as the intent extra
 * "url", which the app reads as it starts).
 */
public class ShareActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent in = getIntent();
        String url = in != null ? UrlPolicy.firstUrl(in.getStringExtra(Intent.EXTRA_TEXT)) : null;
        if (url != null) {
            WebBrowser running = WebBrowser.instance;
            Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
            if (launch != null) {
                if (running == null) launch.putExtra("url", url);
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launch);   // the app's task to the front (no second copy of it)
            }
            if (running != null) running.load(url);
        }
        finish();
    }
}
