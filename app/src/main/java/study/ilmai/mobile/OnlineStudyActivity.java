package study.ilmai.mobile;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.browser.customtabs.CustomTabsClient;
import androidx.browser.customtabs.CustomTabsIntent;
import androidx.browser.customtabs.CustomTabsServiceConnection;
import androidx.browser.customtabs.CustomTabsSession;
import androidx.browser.trusted.TrustedWebActivityIntentBuilder;

/**
 * Launch the shared web UI in the user's browser. The browser owns cookies,
 * OAuth, permissions, downloads and navigation; the native app neither injects
 * credentials nor reads the web session. Until Digital Asset Links is configured,
 * the browser shows its address bar instead of falsely asserting trust.
 */
public final class OnlineStudyActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private CustomTabsServiceConnection connection;
    private boolean bound, opening, destroyed;
    private int generation;
    private Button open;
    private TextView status;
    private Uri target;
    private String browserPackage;
    private final Runnable timeout = () -> fallback();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String url = StudyWebPolicy.url(BuildConfig.STUDY_WEB_ORIGIN, BuildConfig.DEBUG, getIntent().getAction());
        target = url.isEmpty() ? null : Uri.parse(url);
        render();
        if (state == null && target != null) main.post(this::launchOnline);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        cancelLaunch();
        String url = StudyWebPolicy.url(BuildConfig.STUDY_WEB_ORIGIN, BuildConfig.DEBUG, intent.getAction());
        target = url.isEmpty() ? null : Uri.parse(url);
        if (target != null) launchOnline();
    }

    private int dp(int size) {
        return Math.round(size * getResources().getDisplayMetrics().density);
    }

    private void render() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER);
        body.setPadding(dp(24), dp(24), dp(24), dp(24));
        body.setBackgroundColor(0xff111021);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.web_brand_logo);
        logo.setContentDescription(getString(R.string.study_online_title));
        body.addView(logo, new LinearLayout.LayoutParams(dp(84), dp(84)));
        TextView title = new TextView(this);
        title.setText(R.string.study_online_title);
        title.setTextSize(28);
        title.setTextColor(0xfff7f4ff);
        title.setGravity(Gravity.CENTER);
        body.addView(title);
        status = new TextView(this);
        status.setText(target == null ? R.string.study_release_unconfigured : R.string.study_online_description);
        status.setTextColor(0xffd7ccee);
        status.setTextSize(16);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(14), 0, dp(18));
        body.addView(status);
        open = new Button(this);
        open.setText(R.string.study_online_open);
        open.setEnabled(target != null);
        open.setOnClickListener(v -> launchOnline());
        body.addView(open, new LinearLayout.LayoutParams(-1, -2));
        Button nativeTools = new Button(this);
        nativeTools.setText(R.string.study_native_open);
        nativeTools.setOnClickListener(v -> {
            cancelLaunch();
            startActivity(new Intent(this, MainActivity.class));
        });
        body.addView(nativeTools, new LinearLayout.LayoutParams(-1, -2));
        Button membership = new Button(this);
        membership.setText("Study membership · Google Play");
        membership.setOnClickListener(v -> {
            cancelLaunch();
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(PlayBillingPolicy.MEMBERSHIP_LINK), this, MainActivity.class);
            startActivity(intent);
        });
        body.addView(membership, new LinearLayout.LayoutParams(-1, -2));
        TextView note = new TextView(this);
        note.setText(R.string.study_online_offline);
        note.setGravity(Gravity.CENTER);
        note.setTextColor(0xffd7ccee);
        body.addView(note);
        setContentView(body);
    }

    private void launchOnline() {
        if (target == null || opening || destroyed) return;
        opening = true;
        int launchGeneration = ++generation;
        open.setEnabled(false);
        status.setText(R.string.study_online_preparing);
        try {
            browserPackage = CustomTabsClient.getPackageName(this, null);
            if (browserPackage == null) { fallback(); return; }
            connection = new CustomTabsServiceConnection() {
                @Override public void onCustomTabsServiceConnected(ComponentName name, CustomTabsClient client) {
                    if (!opening || destroyed || generation != launchGeneration) return;
                    try {
                        client.warmup(0);
                        CustomTabsSession session = client.newSession(null);
                        if (session == null) { fallback(); return; }
                        new TrustedWebActivityIntentBuilder(target).build(session)
                            .launchTrustedWebActivity(OnlineStudyActivity.this);
                        cancelLaunch();
                    } catch (RuntimeException error) {
                        fallback();
                    }
                }
                @Override public void onServiceDisconnected(ComponentName name) {
                    if (opening && generation == launchGeneration) fallback();
                }
            };
            bound = CustomTabsClient.bindCustomTabsService(this, browserPackage, connection);
            if (bound) main.postDelayed(timeout, 1800);
            else fallback();
        } catch (RuntimeException error) {
            fallback();
        }
    }

    private void fallback() {
        if (!opening || destroyed) return;
        boolean launched = false;
        try {
            CustomTabsIntent tab = new CustomTabsIntent.Builder().setShowTitle(true).build();
            if (browserPackage != null) tab.intent.setPackage(browserPackage);
            tab.launchUrl(this, target);
            launched = true;
        } catch (RuntimeException unavailable) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, target).addCategory(Intent.CATEGORY_BROWSABLE));
                launched = true;
            } catch (RuntimeException noBrowser) {
                // Preserve a useful native route; never redirect to an untrusted site.
            }
        }
        cancelLaunch();
        if (!launched) status.setText(R.string.study_browser_unavailable);
    }

    private void cancelLaunch() {
        main.removeCallbacks(timeout);
        opening = false;
        generation++;
        if (bound && connection != null) {
            try { unbindService(connection); } catch (IllegalArgumentException ignored) {}
        }
        bound = false;
        connection = null;
        if (open != null) open.setEnabled(target != null);
        if (status != null && target != null) status.setText(R.string.study_online_description);
    }

    @Override protected void onDestroy() {
        destroyed = true;
        cancelLaunch();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
