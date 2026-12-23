package com.kingtalon23.titans.behavior;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Vector3i;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public final class TitanNatureConfig {
    static JsonObject rules = new JsonObject();

    public static void load() {
        try (InputStream in = TitanNatureConfig.class.getResourceAsStream("/titans/natures.json")) {
            if (in == null) {
                TitanEngine.log("natures.json missing from the jar; every kind hostile");
                return;
            }
            rules =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonObject();
        } catch (Exception e) {
            TitanEngine.log("natures.json failed to load (" + e + "); every kind hostile");
        }
    }

    public static String of(TitanSpecies k) {
        JsonObject m = rules.has("kinds") ? rules.getAsJsonObject("kinds") : null;
        return m != null && m.has(k.id()) ? m.get(k.id()).getAsString() : "peaceful";
    }

    static String of(TitanPart root) {
        if (root != null && root.corrupted) return "hostile";
        TitanShape g = root == null || root.walker == null ? null : root.walker.shape;
        return g != null ? of(g.kind) : "peaceful";
    }

    public static boolean peaceful(TitanPart root) {
        if (root != null && root.corrupted) return false;
        TitanShape g = root == null || root.walker == null ? null : root.walker.shape;
        return g != null && of(g.kind).equals("peaceful");
    }

    public static double island(String key, double d) {
        JsonObject o = rules.has("island") ? rules.getAsJsonObject("island") : null;
        return MoveLibrary.num(o, key, d);
    }

    private static double n(String key, double d) {
        JsonObject o = rules.has("peaceful") ? rules.getAsJsonObject("peaceful") : null;
        return MoveLibrary.num(o, key, d);
    }

    public static boolean shrugs(TitanPart p, int x, int y, int z, double hp) {
        TitanPart root = TitanEngine.root(p);
        if (!peaceful(root)) return false;
        double s = root.walker.shape.scale;
        if (hp / (TitanMind.n("flinch", "full", 250) * s * s * root.multiplier())
                >= n("hard", 0.25)) return false;
        double near = n("heart", 6) * s;
        for (TitanPart q : TitanEngine.parts)
            if (TitanEngine.root(q) == root && q == p)
                for (Vector3i c : q.heart)
                    if (Math.abs(c.x - x) <= near
                            && Math.abs(c.y - y) <= near
                            && Math.abs(c.z - z) <= near) return false;
        return true;
    }

    public static double warn(TitanSpecies k, String key, double d) {
        JsonObject o = rules.has("warns") ? rules.getAsJsonObject("warns") : null;
        if (o == null || !o.has(k.id())) return d;
        JsonObject m = o.getAsJsonObject(k.id());
        return MoveLibrary.num(m, key, d);
    }

    public static java.util.List<String> feints(TitanSpecies k) {
        JsonObject o = rules.has("warns") ? rules.getAsJsonObject("warns") : null;
        java.util.List<String> l = new java.util.ArrayList<>();
        if (o != null && o.has(k.id()) && o.getAsJsonObject(k.id()).has("blows"))
            for (var e : o.getAsJsonObject(k.id()).getAsJsonArray("blows")) l.add(e.getAsString());
        return l;
    }

    private TitanNatureConfig() {}
}
