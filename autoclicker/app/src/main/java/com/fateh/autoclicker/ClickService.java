package com.fateh.autoclicker;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.annotation.SuppressLint;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.hardware.HardwareBuffer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Accessibility service that:
 *  - shows a small floating panel ([1] [2] [✓] [▶] [✕]),
 *  - lets the user pick button 1, button 2 and the "green" success point,
 *  - runs the loop: wait button 1 -> tap -> wait button 2 -> tap ->
 *    green = success (counted) / button 1 back without green = retry.
 */
public class ClickService extends AccessibilityService {

    static volatile ClickService instance;

    private static final String P1 = "1", P2 = "2", PG = "g";
    private static final int MAX_CONSECUTIVE_FAILS = 30;
    private static final long MIN_SHOT_INTERVAL_MS = 340; // system limit is ~333 ms

    private WindowManager wm;
    private Handler main;
    private final ExecutorService shotExecutor = Executors.newSingleThreadExecutor();

    private LinearLayout panel;
    private WindowManager.LayoutParams panelLp;
    private TextView status;
    private TextView startBtn;
    private View picker;

    private volatile boolean running;
    private Thread worker;
    private long lastShot;

    // ---------------------------------------------------------------- lifecycle

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        main = new Handler(Looper.getMainLooper());
        showPanel();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override
    public void onInterrupt() {
        stopLoop();
    }

    @Override
    public void onDestroy() {
        stopLoop();
        removeView(picker);
        removeView(panel);
        picker = null;
        panel = null;
        shotExecutor.shutdownNow();
        instance = null;
        super.onDestroy();
    }

    // ---------------------------------------------------------------- panel UI

    @SuppressLint("ClickableViewAccessibility")
    void showPanel() {
        if (main == null) return;
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post(this::showPanel);
            return;
        }
        if (panel != null) {
            panel.setVisibility(View.VISIBLE);
            return;
        }

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xDD222222);
        bg.setCornerRadius(dp(10));
        panel.setBackground(bg);
        panel.setPadding(dp(4), dp(4), dp(4), dp(4));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);

        TextView handle = chip("≡", 0xFF555555);
        TextView b1 = chip("1", 0xFF1565C0);
        TextView b2 = chip("2", 0xFF6A1B9A);
        TextView bg_ = chip("✓", 0xFF2E7D32);
        startBtn = chip("▶", 0xFFEF6C00);
        TextView close = chip("✕", 0xFF8B0000);
        row.addView(handle);
        row.addView(b1);
        row.addView(b2);
        row.addView(bg_);
        row.addView(startBtn);
        row.addView(close);
        panel.addView(row);

        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(12);
        status.setPadding(dp(4), dp(2), dp(4), dp(2));
        status.setText(pointsSummary());
        panel.addView(status);

        b1.setOnClickListener(v -> pick(P1, "المس مكان الزر الأول"));
        b2.setOnClickListener(v -> pick(P2, "المس مكان الزر الثاني (لازم يكون ظاهر)"));
        bg_.setOnClickListener(v -> pick(PG, "المس المكان اللي يطلع فيه الأخضر"));
        startBtn.setOnClickListener(v -> {
            if (running) stopLoop(); else startLoop();
        });
        close.setOnClickListener(v -> {
            stopLoop();
            panel.setVisibility(View.GONE);
        });

        panelLp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        panelLp.gravity = Gravity.TOP | Gravity.START;
        panelLp.x = dp(8);
        panelLp.y = dp(120);

        // Drag the panel with the ≡ handle.
        handle.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy;
            int ox, oy;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        sx = e.getRawX();
                        sy = e.getRawY();
                        ox = panelLp.x;
                        oy = panelLp.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        panelLp.x = ox + (int) (e.getRawX() - sx);
                        panelLp.y = oy + (int) (e.getRawY() - sy);
                        wm.updateViewLayout(panel, panelLp);
                        return true;
                }
                return false;
            }
        });

        wm.addView(panel, panelLp);
    }

    private TextView chip(String text, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(18);
        t.setGravity(Gravity.CENTER);
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(8));
        t.setBackground(d);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(42), dp(42));
        lp.setMargins(dp(2), dp(2), dp(2), dp(2));
        t.setLayoutParams(lp);
        return t;
    }

    private void setStatus(String s) {
        main.post(() -> {
            if (status != null) status.setText(s);
        });
    }

    private void toast(String s) {
        main.post(() -> Toast.makeText(this, s, Toast.LENGTH_LONG).show());
    }

    private String pointsSummary() {
        SharedPreferences sp = Prefs.get(this);
        return "1:" + (sp.contains(Prefs.x(P1)) ? "✔" : "—")
                + "  2:" + (sp.contains(Prefs.x(P2)) ? "✔" : "—")
                + "  أخضر:" + (sp.contains(Prefs.x(PG)) ? "✔" : "—")
                + "  | " + sp.getInt(Prefs.REPEATS, 100) + " مرة";
    }

    // ---------------------------------------------------------------- picking points

    @SuppressLint("ClickableViewAccessibility")
    private void pick(String id, String hint) {
        if (running) {
            toast("وقّف أولا ■");
            return;
        }
        if (picker != null) return;

        TextView v = new TextView(this);
        v.setText(hint);
        v.setTextColor(Color.WHITE);
        v.setTextSize(20);
        v.setGravity(Gravity.CENTER);
        v.setBackgroundColor(0x44000000);
        picker = v;

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;

        v.setOnTouchListener((view, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                final int x = Math.round(e.getRawX());
                final int y = Math.round(e.getRawY());
                removeView(picker);
                picker = null;
                panel.setVisibility(View.INVISIBLE);
                new Thread(() -> capturePoint(id, x, y)).start();
            }
            return true;
        });

        panel.setVisibility(View.INVISIBLE);
        wm.addView(v, lp);
    }

    /** Runs off the main thread: screenshot without overlays and store the color under the point. */
    private void capturePoint(String id, int x, int y) {
        int color = 0;
        try {
            Thread.sleep(400); // let the overlay disappear
            Bitmap bmp = shot();
            if (bmp != null) {
                color = sample(bmp, x, y);
                bmp.recycle();
            } else {
                toast("ما قدرتش ناخذ صورة الشاشة");
            }
        } catch (InterruptedException ignored) {
        }
        Prefs.get(this).edit()
                .putInt(Prefs.x(id), x)
                .putInt(Prefs.y(id), y)
                .putInt(Prefs.c(id), color)
                .apply();
        final int c = color;
        main.post(() -> {
            if (panel != null) panel.setVisibility(View.VISIBLE);
            status.setText("تم " + id + " (" + x + "," + y + ") لون #"
                    + String.format("%06X", c & 0xFFFFFF) + "\n" + pointsSummary());
        });
    }

    // ---------------------------------------------------------------- main loop

    private void startLoop() {
        SharedPreferences sp = Prefs.get(this);
        if (!sp.contains(Prefs.x(P1)) || !sp.contains(Prefs.x(P2))) {
            toast("اختار مكان الزر 1 والزر 2 أولا");
            return;
        }
        running = true;
        startBtn.setText("■");
        worker = new Thread(this::loop, "clicker");
        worker.start();
    }

    private void stopLoop() {
        running = false;
        Thread w = worker;
        if (w != null) w.interrupt();
        worker = null;
        if (main != null) main.post(() -> {
            if (startBtn != null) startBtn.setText("▶");
        });
    }

    private static final class Pt {
        final int x, y, color;
        Pt(int x, int y, int color) { this.x = x; this.y = y; this.color = color; }
    }

    private Pt load(SharedPreferences sp, String id) {
        if (!sp.contains(Prefs.x(id))) return null;
        return new Pt(sp.getInt(Prefs.x(id), 0), sp.getInt(Prefs.y(id), 0), sp.getInt(Prefs.c(id), 0));
    }

    private void loop() {
        SharedPreferences sp = Prefs.get(this);
        final Pt p1 = load(sp, P1);
        final Pt p2 = load(sp, P2);
        final Pt pg = load(sp, PG);
        final int target = sp.getInt(Prefs.REPEATS, 100);
        final long timeout = sp.getInt(Prefs.TIMEOUT, 15000);
        final long delay = sp.getInt(Prefs.DELAY, 400);
        final int tol = sp.getInt(Prefs.TOLERANCE, 40);

        int done = 0, fails = 0, consecutiveFails = 0;
        try {
            while (running && done < target) {
                String head = "✔ " + done + "/" + target + "  ✖ " + fails + "\n";

                // 1) wait until button 1 is visible, then tap it
                setStatus(head + "نستنى الزر 1…");
                waitUntil(timeout, b -> matches(sample(b, p1.x, p1.y), p1.color, tol));
                if (!running) break;
                tap(p1.x, p1.y);
                Thread.sleep(delay);

                // 2) wait until button 2 appears, then tap it
                setStatus(head + "نستنى الزر 2…");
                boolean b2 = waitUntil(timeout, b -> matches(sample(b, p2.x, p2.y), p2.color, tol));
                if (!running) break;
                if (!b2) {
                    fails++;
                    if (++consecutiveFails >= MAX_CONSECUTIVE_FAILS) break;
                    continue; // start over from button 1
                }
                tap(p2.x, p2.y);
                Thread.sleep(delay);

                // 3) green = success, button 1 back without green = retry
                setStatus(head + "نستنى النتيجة…");
                int result = waitResult(timeout, p1, p2, pg, tol);
                if (!running) break;
                if (result == RESULT_GREEN || (pg == null && result == RESULT_BACK)) {
                    done++;
                    consecutiveFails = 0;
                } else {
                    fails++;
                    if (++consecutiveFails >= MAX_CONSECUTIVE_FAILS) break;
                }
            }
        } catch (InterruptedException ignored) {
        }

        final String msg;
        if (done >= target) msg = "خلاص! كمل " + done + " مرة ✅";
        else if (consecutiveFails >= MAX_CONSECUTIVE_FAILS)
            msg = "توقف: " + consecutiveFails + " محاولة فاشلة متتالية. عاود اختار الأزرار أو كبّر السماحية";
        else msg = "توقف. ✔ " + done + "  ✖ " + fails;
        setStatus(msg);
        if (done >= target || consecutiveFails >= MAX_CONSECUTIVE_FAILS) toast(msg);
        running = false;
        main.post(() -> {
            if (startBtn != null) startBtn.setText("▶");
        });
    }

    private static final int RESULT_TIMEOUT = 0, RESULT_GREEN = 1, RESULT_BACK = 2;

    private int waitResult(long timeout, Pt p1, Pt p2, Pt pg, int tol) throws InterruptedException {
        long end = SystemClock.uptimeMillis() + timeout;
        int backSeen = 0;
        while (running && SystemClock.uptimeMillis() < end) {
            Bitmap b = shot();
            if (b == null) continue;
            boolean green = pg != null && isGreen(sample(b, pg.x, pg.y));
            boolean samePlace = p1.x == p2.x && p1.y == p2.y;
            boolean back = matches(sample(b, p1.x, p1.y), p1.color, tol)
                    && (samePlace || !matches(sample(b, p2.x, p2.y), p2.color, tol));
            b.recycle();
            if (green) return RESULT_GREEN;
            // need two screenshots in a row to be sure the button really came back
            if (back) {
                if (++backSeen >= 2) return RESULT_BACK;
            } else {
                backSeen = 0;
            }
        }
        return RESULT_TIMEOUT;
    }

    private interface Check { boolean ok(Bitmap b); }

    private boolean waitUntil(long timeout, Check check) throws InterruptedException {
        long end = SystemClock.uptimeMillis() + timeout;
        while (running && SystemClock.uptimeMillis() < end) {
            Bitmap b = shot();
            if (b == null) continue;
            boolean ok = check.ok(b);
            b.recycle();
            if (ok) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- screen + gestures

    /** Blocking screenshot of the default display as a software bitmap, or null. */
    private Bitmap shot() throws InterruptedException {
        for (int attempt = 0; attempt < 3; attempt++) {
            long wait = MIN_SHOT_INTERVAL_MS - (SystemClock.uptimeMillis() - lastShot);
            if (wait > 0) Thread.sleep(wait);
            final Bitmap[] out = new Bitmap[1];
            final CountDownLatch latch = new CountDownLatch(1);
            lastShot = SystemClock.uptimeMillis();
            takeScreenshot(Display.DEFAULT_DISPLAY, shotExecutor, new TakeScreenshotCallback() {
                @Override
                public void onSuccess(ScreenshotResult r) {
                    HardwareBuffer hb = r.getHardwareBuffer();
                    try {
                        Bitmap hw = Bitmap.wrapHardwareBuffer(hb, r.getColorSpace());
                        if (hw != null) {
                            out[0] = hw.copy(Bitmap.Config.ARGB_8888, false);
                            hw.recycle();
                        }
                    } finally {
                        hb.close();
                        latch.countDown();
                    }
                }

                @Override
                public void onFailure(int errorCode) {
                    latch.countDown();
                }
            });
            latch.await(3, TimeUnit.SECONDS);
            if (out[0] != null) return out[0];
        }
        return null;
    }

    private void tap(int x, int y) throws InterruptedException {
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 60))
                .build();
        final CountDownLatch latch = new CountDownLatch(1);
        boolean sent = dispatchGesture(g, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription d) { latch.countDown(); }

            @Override
            public void onCancelled(GestureDescription d) { latch.countDown(); }
        }, main);
        if (sent) latch.await(2, TimeUnit.SECONDS);
    }

    // ---------------------------------------------------------------- color helpers

    /** Average color of a 5x5 square around (x, y). */
    private static int sample(Bitmap b, int x, int y) {
        int r = 0, g = 0, bl = 0, n = 0;
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                int px = x + dx, py = y + dy;
                if (px < 0 || py < 0 || px >= b.getWidth() || py >= b.getHeight()) continue;
                int c = b.getPixel(px, py);
                r += Color.red(c);
                g += Color.green(c);
                bl += Color.blue(c);
                n++;
            }
        }
        if (n == 0) return 0;
        return Color.rgb(r / n, g / n, bl / n);
    }

    private static boolean matches(int a, int b, int tol) {
        return Math.abs(Color.red(a) - Color.red(b)) <= tol
                && Math.abs(Color.green(a) - Color.green(b)) <= tol
                && Math.abs(Color.blue(a) - Color.blue(b)) <= tol;
    }

    private static boolean isGreen(int c) {
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        return hsv[0] >= 70 && hsv[0] <= 170 && hsv[1] >= 0.35f && hsv[2] >= 0.30f;
    }

    // ---------------------------------------------------------------- misc

    private void removeView(View v) {
        if (v == null || wm == null) return;
        try {
            wm.removeView(v);
        } catch (Exception ignored) {
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
