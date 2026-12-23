package com.kingtalon23.titans.combat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanSpecies;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class MoveLibrary {
    enum Space {
        START,
        REST,
        BODY,
        TARGET,
        ARC,
        JOINTS,
        GRIP,
        AIM,
        THROUGH,
        HOME
    }

    static final int STOP = 0, PASS = 1, HIT = 2;

    record Key(double t, int how, Space space, double[] v) {}

    record Event(double t, String what) {}

    public static final class Toss {
        String style;
        public boolean two, loose, flatSpin;
        double gravity, raise;
        double radius, depth, low, high, slow, fast, turns, gap;
        int pieces, crumbs, skips;
        double cock, go;
    }

    public static final class Move {
        public String name;
        public double end, lock, strikeFrom, strikeTo, power = 2, hitFrom = 9e9, hitTo = -1;
        public double near, far, angle, radius;
        double leanPitch, leanDrop, leanAhead, leanYaw;
        public double cooldown, weight = 1;
        public Toss toss;
        boolean made;
        double hold = 9e9;
        final List<Key> body = new ArrayList<>(),
                arm = new ArrayList<>(),
                other = new ArrayList<>(),
                load = new ArrayList<>();
        final List<Key> neck = new ArrayList<>(), legs = new ArrayList<>();
        public final List<Key> tail = new ArrayList<>(), wings = new ArrayList<>();
        final List<Key> scythes = new ArrayList<>();
        final List<Key> reach = new ArrayList<>(), jaws = new ArrayList<>();
        final Map<String, Double> with = new HashMap<>();

        public double with(String name, double d) {
            return with.getOrDefault(name, d);
        }

        final List<Event> events = new ArrayList<>();

        double warp(double t) {
            if (t <= strikeFrom || t >= strikeTo) return t;
            return strikeFrom
                    + (strikeTo - strikeFrom)
                            * Math.pow((t - strikeFrom) / (strikeTo - strikeFrom), power);
        }

        public boolean usesArm() {
            return !arm.isEmpty();
        }
    }

    static final Map<String, Move> all = new LinkedHashMap<>();
    private static final Map<String, Map<String, Move>> sets = new HashMap<>();

    public static Map<String, Move> of(TitanSpecies k) {
        return k == TitanSpecies.GOLEM ? all : sets.getOrDefault(k.id(), Map.of());
    }

    static JsonObject rules = new JsonObject();

    static final Map<String, Move> gestures = new LinkedHashMap<>();

    public static void load() {
        gestures.clear();
        try (InputStream in = MoveLibrary.class.getResourceAsStream("/titans/gestures.json")) {
            if (in != null)
                read(
                        JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                                .getAsJsonObject(),
                        gestures);
            for (Move m : gestures.values()) {
                m.hitFrom = 98;
                m.hitTo = 99;
            }
        } catch (Exception e) {
            TitanEngine.log("gestures.json failed to load (" + e + "); Titans only stand about");
            gestures.clear();
        }
        try (InputStream in = MoveLibrary.class.getResourceAsStream("/titans/attacks.json")) {
            if (in == null) {
                TitanEngine.log("attacks.json missing from the jar; Titans cannot attack");
                return;
            }
            parse(new InputStreamReader(in, StandardCharsets.UTF_8));
            TitanEngine.log("attacks: " + all.keySet());
        } catch (Exception e) {
            TitanEngine.log("attacks.json failed to load (" + e + "); Titans cannot attack");
            all.clear();
        }
        for (TitanSpecies k : TitanSpecies.all())
            if (k != TitanSpecies.GOLEM) {
                String file =
                        switch (k.id()) {
                            case "hedgehog", "sandmole", "porcupine", "frostbear", "sloth" ->
                                    "bear";
                            case "dragon" -> "volcano";
                            case "ashhound" -> "lynx";
                            case "orebeetle", "cindercrab" -> "crab";
                            case "ambertick", "hivemother", "deeproot" -> "spider";
                            case "sewercroc" -> "tortoise";
                            case "lavaeel" -> "snake";
                            case "mineshaftwurm" -> "worm";
                            case "driftwing" -> "vulture";
                            case "geodedrifter" -> "moth";
                            case "greatroot" -> "redwood";
                            default -> k.id();
                        };
                InputStream raw =
                        MoveLibrary.class.getResourceAsStream("/titans/moves/" + k.id() + ".json");
                if (raw == null)
                    raw = MoveLibrary.class.getResourceAsStream("/titans/moves/" + file + ".json");
                try (InputStream in = raw) {
                    if (in == null) {
                        TitanEngine.log(
                                "moves/"
                                        + k.id()
                                        + ".json is missing from the jar; a "
                                        + k.title()
                                        + " only has what it makes up");
                        continue;
                    }
                    JsonObject o =
                            JsonParser.parseReader(
                                            new InputStreamReader(in, StandardCharsets.UTF_8))
                                    .getAsJsonObject();
                    Map<String, Move> m = new LinkedHashMap<>();
                    read(o, m);
                    sets.put(k.id(), m);
                    if (o.has("rules"))
                        for (Map.Entry<String, JsonElement> g :
                                o.getAsJsonObject("rules").entrySet()) {
                            if (!rules.has(g.getKey())) rules.add(g.getKey(), new JsonObject());
                            for (Map.Entry<String, JsonElement> e :
                                    g.getValue().getAsJsonObject().entrySet())
                                if (!rules.getAsJsonObject(g.getKey()).has(e.getKey()))
                                    rules.getAsJsonObject(g.getKey()).add(e.getKey(), e.getValue());
                        }
                    TitanEngine.log(
                            k.id()
                                    + (m.isEmpty()
                                            ? " has no attacks of its own"
                                            : " attacks: " + m.keySet()));
                } catch (Exception e) {
                    TitanEngine.log("moves/" + k.id() + ".json failed to load (" + e + ")");
                }
            }
    }

    static void parse(Reader in) {
        JsonObject o = JsonParser.parseReader(in).getAsJsonObject();
        all.clear();
        rules = o.has("rules") ? o.getAsJsonObject("rules") : new JsonObject();
        read(o, all);
    }

    private static void read(JsonObject o, Map<String, Move> all) {
        if (!o.has("moves")) return;
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("moves").entrySet()) {
            JsonObject j = e.getValue().getAsJsonObject();
            Move m = new Move();
            m.name = e.getKey();
            m.end = num(j, "end", 0);
            m.lock = num(j, "lock", 0);
            if (j.has("strike")) {
                double[] s = list(j.getAsJsonArray("strike"));
                m.strikeFrom = s[0];
                m.strikeTo = s[1];
                m.power = s[2];
            }
            if (j.has("hits")) {
                double[] s = list(j.getAsJsonArray("hits"));
                m.hitFrom = s[0];
                m.hitTo = s[1];
            }
            JsonObject use = j.getAsJsonObject("use"), lean = j.getAsJsonObject("lean");
            m.near = num(use, "near", 0);
            m.far = num(use, "far", 0);
            m.angle = num(use, "angle", 180);
            m.radius = num(use, "radius", 0);
            m.cooldown = num(use, "cooldown", 0);
            m.weight = num(use, "weight", 1);
            m.leanPitch = num(lean, "pitch", 0);
            m.leanDrop = num(lean, "drop", 0);
            m.leanAhead = num(lean, "ahead", 0);
            m.leanYaw = num(lean, "yaw", 0);
            for (JsonElement k : array(j, "body")) {
                JsonObject q = k.getAsJsonObject();
                double[] h = q.has("head") ? list(q.getAsJsonArray("head")) : new double[2];
                m.body.add(
                        new Key(
                                num(q, "t", 0),
                                how(q),
                                Space.BODY,
                                new double[] {
                                    num(q, "pitch", 0),
                                    num(q, "yaw", 0),
                                    num(q, "roll", 0),
                                    num(q, "up", 0),
                                    num(q, "ahead", 0),
                                    num(q, "side", 0),
                                    num(q, "lean", 0),
                                    h[0],
                                    h[1]
                                }));
            }
            arm(j, "arm", m.arm);
            arm(j, "other", m.other);
            arm(j, "reach", m.reach);
            for (JsonElement k : array(j, "jaws")) {
                JsonObject q = k.getAsJsonObject();
                m.jaws.add(
                        new Key(
                                num(q, "t", 0),
                                how(q),
                                Space.BODY,
                                new double[] {num(q, "open", 0)}));
            }
            for (JsonElement k : array(j, "load")) {
                JsonObject q = k.getAsJsonObject();
                double[] v = q.has("at") ? list(q.getAsJsonArray("at")) : new double[3];
                m.load.add(
                        new Key(
                                num(q, "t", 0),
                                how(q),
                                Space.BODY,
                                new double[] {v[0], v[1], v[2], num(q, "tilt", 0)}));
            }
            if (j.has("throw")) {
                JsonObject q = j.getAsJsonObject("throw");
                Toss x = m.toss = new Toss();
                x.style = m.name.substring(m.name.indexOf('.') + 1);
                x.two = num(q, "hands", 2) > 1;
                x.loose = num(q, "loose", 0) > 0;
                x.flatSpin = num(q, "disc", 0) > 0;
                x.radius = num(q, "radius", 7.2);
                x.depth = num(q, "depth", 9);
                x.pieces = (int) num(q, "pieces", 4);
                x.crumbs = (int) num(q, "crumbs", 4);
                x.skips = (int) num(q, "skips", 0);
                double[] a = list(q.getAsJsonArray("angle"));
                x.low = a[0];
                x.high = a[1];
                x.raise = Math.max(x.high, num(q, "raise", x.high));
                x.gravity = num(q, "gravity", rule("slab", "gravity", 48));
                x.fast = num(q, "fast", 45);
                x.slow = num(q, "slow", 0);
                x.gap = num(q, "gap", 8);
                x.turns = num(q, "turns", 6);
                x.cock = m.load.get(m.load.size() - 2).t;
                x.go = m.load.get(m.load.size() - 1).t;
            }
            for (JsonElement k : array(j, "tail")) {
                JsonObject q = k.getAsJsonObject();
                double[] v = new double[6],
                        b = q.has("up") ? list(q.getAsJsonArray("up")) : new double[4];
                System.arraycopy(b, 0, v, 0, 4);
                v[4] = num(q, "side", 0);
                v[5] = num(q, "aim", 0);
                m.tail.add(new Key(num(q, "t", 0), how(q), Space.BODY, v));
            }
            for (JsonElement k : array(j, "wings")) {
                JsonObject q = k.getAsJsonObject();
                m.wings.add(
                        new Key(
                                num(q, "t", 0),
                                how(q),
                                Space.BODY,
                                new double[] {
                                    num(q, "near", 0),
                                    num(q, "far", 0),
                                    num(q, "open", 0),
                                    num(q, "other", 0),
                                    num(q, "aim", 0),
                                    num(q, "sweep", 0),
                                    num(q, "tuck", 0)
                                }));
            }
            for (JsonElement k : array(j, "neck")) {
                JsonObject q = k.getAsJsonObject();
                double[] b = q.has("bend") ? list(q.getAsJsonArray("bend")) : new double[3];
                m.neck.add(
                        new Key(
                                num(q, "t", 0),
                                how(q),
                                Space.BODY,
                                new double[] {
                                    b[0], b[1], b[2], num(q, "side", 0), num(q, "aim", 0)
                                }));
            }
            for (JsonElement k : array(j, "scythes")) {
                JsonObject q = k.getAsJsonObject();
                m.scythes.add(
                        new Key(
                                num(q, "t", 0),
                                how(q),
                                Space.BODY,
                                new double[] {
                                    num(q, "raise", 0),
                                    num(q, "cock", 0),
                                    num(q, "strike", 0),
                                    num(q, "reach", 0),
                                    num(q, "hold", 0)
                                }));
            }
            for (JsonElement k : array(j, "legs")) {
                JsonObject q = k.getAsJsonObject();
                m.legs.add(
                        new Key(
                                num(q, "t", 0),
                                how(q),
                                Space.BODY,
                                new double[] {num(q, "claws", 0)}));
            }
            if (j.has("with"))
                for (Map.Entry<String, JsonElement> n : j.getAsJsonObject("with").entrySet())
                    m.with.put(n.getKey(), num(n.getValue()));
            for (JsonElement k : array(j, "events"))
                m.events.add(
                        new Event(
                                num(k.getAsJsonObject(), "t", 0),
                                k.getAsJsonObject().get("do").getAsString()));
            for (List<Key> t :
                    List.of(
                            m.body, m.arm, m.other, m.load, m.tail, m.wings, m.neck, m.legs,
                            m.reach, m.jaws))
                for (int i = 1; i < t.size(); i++)
                    if (t.get(i).t <= t.get(i - 1).t)
                        throw new IllegalArgumentException(
                                m.name + ": keys out of order at " + t.get(i).t);
            all.put(m.name, m);
        }
    }

    private static void arm(JsonObject j, String name, List<Key> into) {
        for (JsonElement k : array(j, name)) {
            JsonObject q = k.getAsJsonObject();
            if (q.has("upper")) {
                double[] u = list(q.getAsJsonArray("upper")), l = list(q.getAsJsonArray("lower"));
                into.add(
                        new Key(
                                num(q, "t", 0),
                                how(q),
                                Space.JOINTS,
                                new double[] {u[0], u[1], u[2], l[0], l[1], l[2]}));
                continue;
            }
            Space s = Space.valueOf(q.get("space").getAsString().toUpperCase(Locale.ROOT));
            double[] v = q.has("at") ? list(q.getAsJsonArray("at")) : new double[3];
            into.add(
                    new Key(
                            num(q, "t", 0),
                            how(q),
                            s,
                            new double[] {v[0], v[1], v[2], num(q, "swivel", 0)}));
        }
    }

    private static int how(JsonObject q) {
        if (!q.has("go")) return STOP;
        return switch (q.get("go").getAsString()) {
            case "pass" -> PASS;
            case "hit" -> HIT;
            default -> throw new IllegalArgumentException("go: " + q.get("go"));
        };
    }

    private static JsonArray array(JsonObject o, String k) {
        return o.has(k) ? o.getAsJsonArray(k) : new JsonArray();
    }

    private static double[] list(JsonArray a) {
        double[] v = new double[a.size()];
        for (int i = 0; i < v.length; i++) v[i] = num(a.get(i));
        return v;
    }

    public static double num(JsonObject o, String k, double d) {
        return o != null && o.has(k) ? num(o.get(k)) : d;
    }

    public static boolean scalar(com.google.gson.JsonElement e) {
        return e.isJsonPrimitive()
                && (e.getAsJsonPrimitive().isNumber() || e.getAsJsonPrimitive().isBoolean());
    }

    public static double num(com.google.gson.JsonElement e) {
        return e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean()
                ? (e.getAsBoolean() ? 1 : 0)
                : e.getAsDouble();
    }

    public static double of(String group, String move, double d) {
        int i = move.indexOf('.');
        return rule(group, move, i < 0 ? d : rule(group, move.substring(0, i), d));
    }

    static List<Move> throwing() {
        List<Move> l = new ArrayList<>();
        for (Move m : all.values()) if (m.toss != null) l.add(m);
        return l;
    }

    public static double rule(String group, String name, double d) {
        return rules.has(group) ? num(rules.getAsJsonObject(group), name, d) : d;
    }

    private MoveLibrary() {}
}
