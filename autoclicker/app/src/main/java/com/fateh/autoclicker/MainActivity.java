package com.fateh.autoclicker;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Settings screen: number of repeats, timings, color tolerance,
 * and a shortcut to enable the accessibility service.
 */
public class MainActivity extends Activity {

    private EditText repeats, timeout, delay, tolerance;
    private TextView serviceState;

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

        TextView help = new TextView(this);
        help.setTextSize(15);
        help.setPadding(0, dp(12), 0, dp(12));
        help.setText(
                "1) فعّل الخدمة من زر \"تفعيل الخدمة\" (Accessibility).\n" +
                "2) تطلع لوحة صغيرة فوق الشاشة. حلّ اللعبة/التطبيق.\n" +
                "3) اضغط [1] ثم المس مكان الزر الأول (لازم يكون ظاهر).\n" +
                "4) اضغط الزر الأول بيدك حتى يطلع الزر الثاني، ثم اضغط [2] والمس مكانه.\n" +
                "5) اضغط [✓] والمس المكان اللي يطلع فيه الأخضر عند النجاح.\n" +
                "6) اضغط [▶] للبدء، [■] للتوقيف.\n\n" +
                "كل دورة: يستنى الزر 1 → يضغطه → يستنى الزر 2 → يضغطه → " +
                "إذا شاف الأخضر يحسبها ناجحة، إذا رجع الزر 1 بلا أخضر يعاود بلا ما يحسب.\n" +
                "حط اللوحة بعيد على الأزرار (تقدر تجرّها من ≡).");
        root.addView(help);

        serviceState = new TextView(this);
        serviceState.setTextSize(16);
        root.addView(serviceState);

        Button enable = new Button(this);
        enable.setText("تفعيل الخدمة (Accessibility)");
        enable.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        root.addView(enable);

        SharedPreferences sp = Prefs.get(this);
        repeats = field(root, "عدد المرات الناجحة (مثلا 100 / 500 / 2000)",
                sp.getInt(Prefs.REPEATS, 100));
        timeout = field(root, "أقصى وقت انتظار لكل خطوة (ميلي ثانية)",
                sp.getInt(Prefs.TIMEOUT, 15000));
        delay = field(root, "تأخير بعد كل ضغطة (ميلي ثانية)",
                sp.getInt(Prefs.DELAY, 400));
        tolerance = field(root, "سماحية اللون 5-120 (كبّرها إذا ما يتعرفش على الزر)",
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
    }

    private void save() {
        Prefs.get(this).edit()
                .putInt(Prefs.REPEATS, clamp(num(repeats, 100), 1, 1_000_000))
                .putInt(Prefs.TIMEOUT, clamp(num(timeout, 15000), 1000, 600_000))
                .putInt(Prefs.DELAY, clamp(num(delay, 400), 0, 60_000))
                .putInt(Prefs.TOLERANCE, clamp(num(tolerance, 40), 5, 120))
                .apply();
        Toast.makeText(this, "تم الحفظ", Toast.LENGTH_SHORT).show();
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
