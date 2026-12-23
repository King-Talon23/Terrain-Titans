package com.kingtalon23.titans.core;

import java.util.LinkedHashMap;
import java.util.Map;

public final class PerformanceProfiler {
    private static final int EVERY = 1800;
    private static final Map<String, long[]> spent = new LinkedHashMap<>();
    private static int ticks, titans;

    static long lap(String what, long from) {
        long now = System.nanoTime();
        spent.computeIfAbsent(what, q -> new long[3])[2] += now - from;
        return now;
    }

    static void end(int awake) {
        for (long[] c : spent.values()) {
            if (awake > 0) {
                c[0] += c[2];
                c[1] = Math.max(c[1], c[2]);
            }
            c[2] = 0;
        }
        if (awake == 0) return;
        ticks++;
        titans += awake;
        if (ticks >= EVERY) {
            TitanEngine.log("COST " + line());
            reset();
        }
    }

    public static void reset() {
        spent.clear();
        ticks = titans = 0;
    }

    public static String line() {
        if (ticks == 0) return "no Titan has been up since the last count";
        StringBuilder b = new StringBuilder();
        double all = 0;
        for (Map.Entry<String, long[]> e : spent.entrySet()) {
            boolean part = e.getKey().startsWith("of that");
            if (!part) all += e.getValue()[0];
            b.append(
                    String.format(
                            "%s %s %.3f (at most %.1f)",
                            b.isEmpty() ? "" : ",",
                            e.getKey(),
                            e.getValue()[0] / 1e6 / ticks,
                            e.getValue()[1] / 1e6));
        }
        return String.format(
                "%.3f ms per Titan and tick, %.3f ms a tick in all, over %d ticks with %.1f Titans"
                        + " up |%s",
                all / 1e6 / titans, all / 1e6 / ticks, ticks, titans / (double) ticks, b);
    }

    private PerformanceProfiler() {}
}
