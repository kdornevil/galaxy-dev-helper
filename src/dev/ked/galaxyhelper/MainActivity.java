package dev.ked.galaxyhelper;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.nsd.NsdManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final String TAG = "GalaxyDevHelper";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService sender = Executors.newSingleThreadExecutor();
    private final Runnable retry = this::retryReport;
    private WirelessAdbDiscovery discovery;
    private TextView portView;
    private TextView status;
    private int currentPort;
    private int reportGeneration;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(getColor(R.color.surface));
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            var safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(24), dp(24), dp(24));
        scroll.addView(content);

        TextView title = text(24, R.color.ink);
        title.setText("Galaxy Dev Helper");
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setAccessibilityHeading(true);
        add(content, title, 0);
        TextView awake = text(15, R.color.secondary);
        awake.setText("Screen stays awake while this app is visible.");
        add(content, awake, 4);

        View divider = new View(this);
        divider.setBackgroundColor(getColor(R.color.rule));
        LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(-1, dp(1));
        line.topMargin = dp(20);
        content.addView(divider, line);

        TextView label = text(15, R.color.secondary);
        label.setText("Wireless ADB port");
        add(content, label, 16);
        portView = text(42, R.color.ink);
        portView.setTypeface(Typeface.MONOSPACE);
        label.setLabelFor(portView.getId());
        add(content, portView, 2);

        status = text(16, R.color.ink);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(content, status, 6);

        add(content, settingsButton("Security and privacy", Settings.ACTION_SECURITY_SETTINGS), 16);
        add(content, settingsButton("Developer options", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), 8);
        setContentView(scroll);
    }

    @Override protected void onStart() {
        super.onStart();
        showPort(0);
        discovery = new WirelessAdbDiscovery(getSystemService(NsdManager.class), getMainExecutor(),
                this::showPort, () -> status.setText("Discovery couldn’t start. Reopen the app to retry."));
        discovery.start();
    }

    @Override protected void onStop() {
        reportGeneration++;
        main.removeCallbacks(retry);
        discovery.stop();
        super.onStop();
    }

    @Override protected void onDestroy() {
        sender.shutdownNow();
        super.onDestroy();
    }

    private void retryReport() {
        sendPort(currentPort);
    }

    private void showPort(int port) {
        currentPort = port;
        reportGeneration++;
        main.removeCallbacks(retry);
        portView.setText(port == 0 ? "—" : String.valueOf(port));
        if (port == 0) {
            status.setText("Waiting for Wireless debugging on Wi-Fi.");
        } else {
            status.setText("Sending to Mac mini…");
            sendPort(port);
        }
    }

    private void sendPort(int port) {
        int generation = reportGeneration;
        sender.execute(() -> {
            boolean delivered = postPort(port);
            main.post(() -> {
                if (generation != reportGeneration) return;
                if (delivered) {
                    status.setText("Port received by Mac mini.");
                } else {
                    status.setText("Mac mini hasn’t confirmed receipt. Retrying…");
                    main.postDelayed(retry, 4000);
                }
            });
        });
    }

    private boolean postPort(int port) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(getString(R.string.receiver_url));
            connection = (HttpURLConnection) url.openConnection(java.net.Proxy.NO_PROXY);
            connection.setRequestMethod("POST");
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(3000);
            connection.setRequestProperty("Authorization", "Bearer " + getString(R.string.receiver_token));
            connection.setRequestProperty("Content-Type", "application/json");
            byte[] body = ("{\"port\":" + port + "}").getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(body.length);
            connection.setDoOutput(true);
            try (var output = connection.getOutputStream()) {
                output.write(body);
            }
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_NO_CONTENT) Log.w(TAG, "Receiver returned HTTP " + code);
            return code == HttpURLConnection.HTTP_NO_CONTENT;
        } catch (IOException exception) {
            Log.w(TAG, "Port report failed: " + exception.getClass().getSimpleName());
            return false;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private TextView text(int size, int color) {
        TextView view = new TextView(this);
        view.setId(View.generateViewId());
        view.setTextSize(size);
        view.setTextColor(getColor(color));
        return view;
    }

    private Button settingsButton(String label, String action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setMinHeight(dp(48));
        button.setOnClickListener(view -> {
            try {
                startActivity(new Intent(action));
            } catch (ActivityNotFoundException exception) {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            }
        });
        return button;
    }

    private void add(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(top);
        parent.addView(child, params);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
