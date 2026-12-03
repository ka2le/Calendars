package dev.kalle.calendars;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Platform-only test host, running in the test APK rather than the provider's process. */
public class WidgetHostCheckActivity extends Activity {
    private AppWidgetHost host;
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        host = new AppWidgetHost(this, 67333);
        SharedPreferences prefs = getSharedPreferences("widget-host", MODE_PRIVATE);
        if (getIntent().getBooleanExtra("cleanup", false)) {
            host.deleteHost();
            prefs.edit().clear().apply();
            finish();
            return;
        }
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        int id = prefs.getInt("id", -1);
        if (id == -1 || manager.getAppWidgetInfo(id) == null) {
            id = host.allocateAppWidgetId();
            if (!manager.bindAppWidgetIdIfAllowed(id,
                new ComponentName("dev.kalle.calendars", "dev.kalle.calendars.DateWidgetProvider"))) {
                throw new IllegalStateException("Grant widget binding to dev.kalle.calendars.test first");
            }
            prefs.edit().putInt("id", id).apply();
        }
        host.startListening();
        int width = getIntent().getIntExtra("width", 96);
        int height = getIntent().getIntExtra("height", 112);
        boolean compare = getIntent().getBooleanExtra("compare", false);
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
        AppWidgetHostView widget = host.createView(this, id, info);
        float density = getResources().getDisplayMetrics().density;
        float contentWidth = width - (widget.getPaddingLeft() + widget.getPaddingRight()) / density;
        float contentHeight = height - (widget.getPaddingTop() + widget.getPaddingBottom()) / density;
        Bundle options = new Bundle();
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, (int) contentWidth);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, (int) contentWidth);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, (int) contentHeight);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, (int) contentHeight);
        if (Build.VERSION.SDK_INT >= 31) {
            ArrayList<SizeF> sizes = new ArrayList<>();
            sizes.add(new SizeF(contentWidth, contentHeight));
            options.putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, sizes);
        }
        widget.updateAppWidgetOptions(options);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(0xff292c32);
        TextView heading = new TextView(this);
        heading.setText(compare ? "Today widget                         App shortcut" : "1 × 1 · Today");
        heading.setTextColor(Color.WHITE);
        heading.setGravity(Gravity.CENTER);
        heading.setTextSize(16);
        heading.setPadding(0, 0, 0, 32);
        root.addView(heading);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        row.addView(widget, new LinearLayout.LayoutParams(dp(width), dp(height)));
        if (compare) {
            List<ResolveInfo> entries = getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER).setPackage("dev.kalle.calendars"), 0);
            if (entries.size() != 1) throw new IllegalStateException("Expected one launcher alias");
            ResolveInfo entry = entries.get(0);
            LinearLayout reference = new LinearLayout(this);
            reference.setOrientation(LinearLayout.VERTICAL);
            reference.setGravity(Gravity.CENTER);
            ImageView image = new ImageView(this);
            image.setImageDrawable(entry.loadIcon(getPackageManager()));
            image.setContentDescription("App shortcut reference icon");
            reference.addView(image, new LinearLayout.LayoutParams(dp(64), dp(64)));
            TextView label = new TextView(this);
            label.setText(entry.loadLabel(getPackageManager()));
            label.setTextSize(13);
            label.setIncludeFontPadding(false);
            label.setGravity(Gravity.CENTER);
            label.setTextColor(Color.WHITE);
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(-1,
                dp(16 * getResources().getConfiguration().fontScale));
            labelParams.topMargin = dp(4);
            reference.addView(label, labelParams);
            row.addView(reference, new LinearLayout.LayoutParams(dp(width), dp(height)));
        }
        root.addView(row);
        setContentView(root);
    }

    @Override public void onDestroy() {
        if (host != null) host.stopListening();
        super.onDestroy();
    }
}
