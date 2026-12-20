package com.fateh.autoclicker;

import android.content.Context;
import android.content.SharedPreferences;

/** Keys and access for saved settings and picked points. */
final class Prefs {
    static final String REPEATS = "repeats";
    static final String TIMEOUT = "timeout";
    static final String DELAY = "delay";
    static final String TOLERANCE = "tolerance";

    // Point i: x_i, y_i, c_i (color sampled when picked). i = "1", "2", "g"
    static String x(String id) { return "x_" + id; }
    static String y(String id) { return "y_" + id; }
    static String c(String id) { return "c_" + id; }

    static SharedPreferences get(Context ctx) {
        return ctx.getSharedPreferences("autoclicker", Context.MODE_PRIVATE);
    }

    private Prefs() {}
}
