package com.fateh.autoclicker;

import android.content.Context;
import android.content.SharedPreferences;

/** Keys and access for saved settings, picked points and the recorded macro. */
final class Prefs {
    static final String REPEATS = "repeats";
    static final String TIMEOUT = "timeout";
    static final String DELAY = "delay";
    static final String TOLERANCE = "tolerance";
    static final String SMART_WAIT = "smart_wait";   // macro: wait for the recorded color before each tap
    static final String LOOP_DELAY = "loop_delay";   // macro: pause between two repetitions
    static final String MACRO = "macro";             // macro: recorded steps as JSON
    static final String MODE = "mode";               // 0 = macro recorder, 1 = two-button mode

    // Point i: x_i, y_i, c_i (color sampled when picked). i = "1", "2", "g"
    static String x(String id) { return "x_" + id; }
    static String y(String id) { return "y_" + id; }
    static String c(String id) { return "c_" + id; }

    static SharedPreferences get(Context ctx) {
        return ctx.getSharedPreferences("autoclicker", Context.MODE_PRIVATE);
    }

    private Prefs() {}
}
