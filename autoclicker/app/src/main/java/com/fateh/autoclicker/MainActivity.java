package com.fateh.autoclicker;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Settings screen: repeats, timings, color tolerance, smart wait,
 * and a shortcut to enable the accessibility service.
 */
public class MainActivity extends Activity {

    private EditText repeats, timeout, delay, tolerance, loopDelay;
    private CheckBox smartWait;
    private TextView serviceState, macroInfo;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        root.setPadding(p, p, p, p);

        TextView title = new TextView(this);
        title.setText("Auto Clicker");
        title.setTextSize(26);
        title.setTextColor(Color.BLACK);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        root.addView(section("🔴 وضع التسجيل والإعادة (ماكرو)"));
        root.addView(text(
                "1) فعّل الخدمة من الزر تحت.\n" +
                "2) في اللوحة العائمة اضغط [⏺] باش يبدا التسجيل.\n" +
                "3) اخدم عادي: كل ضغطة، ضغطة طويلة ولا سحبة تتسجل وتوصل للتطبيق.\n" +
                "4) اضغط [■] باش توقف التسجيل.\n" +
                "5) اضغط [▶] ويعاود واش درت بنفس الترتيب والتوقيت، عدد المرات اللي تختارو.\n" +
                "\"الانتظار الذكي\": قبل كل ضغطة يستنى حتى تولي الشاشة كيما كانت " +
                "وقت سجلت (نفس اللون تحت الصبع)، يعني إذا التطبيق بطا ما يضيعش."));

        root.addView(section("🔵 وضع الزرين (1 و 2 والأخضر)"));
        root.addView(text(
                "اضغط [⇄] في اللوحة باش تبدّل للوضع هذا:\n" +
                "[1] مكان الزر الأول، [2] مكان الزر الثاني، [✓] مكان الأخضر، [▶] بدا.\n" +
                "إذا شاف الأخضر يحسبها، إذا رجع الزر 1 بلا أخضر يعاود."));

        root.addView(text("حط اللوحة بعيد على الأزرار، تقدر تجرّها من ≡."));

        serviceState = new TextView(this);
        serviceState.setTextSize(16);
        serviceState.setPadding(0, dp(8), 0, 0);
        root.addView(serviceState);

        macroInfo = new TextView(this);
        root.addView(macroInfo);

        Button enable = new Button(this);
        enable.setText("تفعيل الخدمة (Accessibility)");
        enable.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        root.addView(enable);

        SharedPreferences sp = Prefs.get(this);
        repeats = field(root, "عدد مرات التكرار (مثلا 100 / 500 / 2000)",
                sp.getInt(Prefs.REPEATS, 100));
        loopDelay = field(root, "ماكرو: استراحة بين كل تكرار (ميلي ثانية)",
                sp.getInt(Prefs.LOOP_DELAY, 500));

        smartWait = new CheckBox(this);
        smartWait.setText("ماكرو: الانتظار الذكي (يستنى الشاشة قبل كل ضغطة)");
        smartWait.setChecked(sp.getBoolean(Prefs.SMART_WAIT, true));
        root.addView(smartWait);

        timeout = field(root, "أقصى وقت انتظار لكل خطوة (ميلي ثانية)",
                sp.getInt(Prefs.TIMEOUT, 15000));
        delay = field(root, "وضع الزرين: تأخير بعد كل ضغطة (ميلي ثانية)",
                sp.getInt(Prefs.DELAY, 400));
        tolerance = field(root, "سماحية اللون 5-120 (كبّرها إذا ما يتعرفش على الشاشة)",
                sp.getInt(Prefs.TOLERANCE, 40));

        Button save = new Button(this);
        save.setText("حفظ الإعدادات");
        save.setOnClickListener(v -> save());
        root.addView(save);

        Button showPanel = new Button(this);
        showPanel.setText("إظهار اللوحة العائمة");
        showPanel.setOnClickListener(v -> {
            save();
            ClickService s = ClickService.instance;
            if (s == null) {
                Toast.makeText(this, "فعّل الخدمة أولا", Toast.LENGTH_LONG).show();
            } else {
                s.showPanel();
                moveTaskToBack(true);
            }
        });
        root.addView(showPanel);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean on = ClickService.instance != null;
        serviceState.setText(on ? "الخدمة: مفعّلة ✅" : "الخدمة: غير مفعّلة ❌");
        serviceState.setTextColor(on ? 0xFF2E7D32 : 0xFFC62828);
        int n = Macro.load(this).size();
        macroInfo.setText(n == 0 ? "ماكاش تسجيل محفوظ" : "التسجيل المحفوظ: " + n + " خطوة");
    }

    private void save() {
        Prefs.get(this).edit()
                .putInt(Prefs.REPEATS, clamp(num(repeats, 100), 1, 1_000_000))
                .putInt(Prefs.LOOP_DELAY, clamp(num(loopDelay, 500), 0, 3_600_000))
                .putBoolean(Prefs.SMART_WAIT, smartWait.isChecked())
                .putInt(Prefs.TIMEOUT, clamp(num(timeout, 15000), 1000, 600_000))
                .putInt(Prefs.DELAY, clamp(num(delay, 400), 0, 60_000))
                .putInt(Prefs.TOLERANCE, clamp(num(tolerance, 40), 5, 120))
                .apply();
        Toast.makeText(this, "تم الحفظ", Toast.LENGTH_SHORT).show();
    }

    private TextView section(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(18);
        t.setTextColor(Color.BLACK);
        t.setPadding(0, dp(12), 0, dp(4));
        return t;
    }

    private TextView text(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(15);
        return t;
    }

    private EditText field(LinearLayout root, String label, int value) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setPadding(0, dp(10), 0, 0);
        root.addView(t);
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setText(String.valueOf(value));
        root.addView(e);
        return e;
    }

    private static int num(EditText e, int def) {
        try {
            return Integer.parseInt(e.getText().toString().trim());
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
