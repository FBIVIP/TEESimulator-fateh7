package com.fateh.autoclicker;

import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.graphics.Path;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** A recorded macro: an ordered list of touches (tap, long press or swipe). */
final class Macro {

    static final class Step {
        /** Pause after the previous step ended, as recorded. */
        long waitBefore;
        /** How long the finger stayed on the screen. */
        long duration;
        /** Finger path: x, y pairs in screen pixels. */
        final List<float[]> points = new ArrayList<>();
        /** Screen color under the finger just before the touch (for smart wait). */
        volatile boolean hasColor;
        volatile int color;

        float startX() { return points.get(0)[0]; }
        float startY() { return points.get(0)[1]; }

        void addPoint(float x, float y) {
            if (!points.isEmpty()) {
                float[] last = points.get(points.size() - 1);
                float dx = x - last[0], dy = y - last[1];
                if (dx * dx + dy * dy < 36) return; // ignore jitter under 6 px
            }
            if (points.size() < 1000) points.add(new float[]{Math.max(0, x), Math.max(0, y)});
        }

        GestureDescription toGesture() {
            Path path = new Path();
            float[] first = points.get(0);
            path.moveTo(first[0], first[1]);
            for (int i = 1; i < points.size(); i++) {
                path.lineTo(points.get(i)[0], points.get(i)[1]);
            }
            long max = GestureDescription.getMaxGestureDuration();
            long d = Math.max(40, Math.min(duration, max));
            return new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(path, 0, d))
                    .build();
        }
    }

    static void save(Context ctx, List<Step> steps) {
        JSONArray arr = new JSONArray();
        try {
            for (Step s : steps) {
                JSONObject o = new JSONObject();
                o.put("w", s.waitBefore);
                o.put("d", s.duration);
                o.put("hc", s.hasColor);
                o.put("c", s.color);
                JSONArray pts = new JSONArray();
                for (float[] p : s.points) {
                    pts.put((double) p[0]);
                    pts.put((double) p[1]);
                }
                o.put("p", pts);
                arr.put(o);
            }
        } catch (JSONException ignored) {
        }
        Prefs.get(ctx).edit().putString(Prefs.MACRO, arr.toString()).apply();
    }

    static List<Step> load(Context ctx) {
        List<Step> out = new ArrayList<>();
        String json = Prefs.get(ctx).getString(Prefs.MACRO, "[]");
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Step s = new Step();
                s.waitBefore = o.getLong("w");
                s.duration = o.getLong("d");
                s.hasColor = o.getBoolean("hc");
                s.color = o.getInt("c");
                JSONArray pts = o.getJSONArray("p");
                for (int k = 0; k + 1 < pts.length(); k += 2) {
                    s.points.add(new float[]{(float) pts.getDouble(k), (float) pts.getDouble(k + 1)});
                }
                if (!s.points.isEmpty()) out.add(s);
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    private Macro() {}
}
