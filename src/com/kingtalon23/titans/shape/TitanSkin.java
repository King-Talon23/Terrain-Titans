package com.kingtalon23.titans.shape;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.core.TitanEngine;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class TitanSkin {
    public static final class Pick {
        public final List<String> names = new ArrayList<>();
        public final List<Double> cum = new ArrayList<>();
        double total;

        public void add(String n, double w) {
            if (w <= 0) return;
            names.add(n);
            total += w;
            cum.add(total);
        }

        public boolean isEmpty() {
            return names.isEmpty();
        }

        public String pick(double u) {
            if (names.isEmpty()) return null;
            double x = Math.max(0, Math.min(0.999999, u)) * total;
            for (int i = 0; i < cum.size(); i++) if (x < cum.get(i)) return names.get(i);
            return names.get(names.size() - 1);
        }
    }

    public String id, name, biome, zone;
    final Map<String, double[]> prefabInfo = new LinkedHashMap<>();
    public final Pick top = new Pick(),
            side = new Pick(),
            sub = new Pick(),
            core = new Pick(),
            neck = new Pick(),
            accent = new Pick(),
            cover = new Pick();
    final Pick belly = new Pick(), spine = new Pick(), spots = new Pick(), eye = new Pick();
    final Pick feather = new Pick(),
            ruff = new Pick(),
            bare = new Pick(),
            beak = new Pick(),
            iris = new Pick(),
            shaft = new Pick();
    public final Pick leg = new Pick(), band = new Pick(), tip = new Pick();
    final Pick skull = new Pick(), scute = new Pick(), maw = new Pick();
    boolean slides;

    String shaft(double u) {
        return (shaft.isEmpty() ? ruff : shaft).pick(u);
    }

    final Pick beach = new Pick(), reef = new Pick(), drift = new Pick();
    boolean isle;
    boolean sea;
    boolean air;
    public final Pick props = new Pick(), signature = new Pick();
    public double strata = 3,
            coverChance = 0.3,
            accentRadius = 1.0,
            propsPer100 = 2.0,
            propSpacing = 7;
    public int subDepth = 2, veins = 3;
    double noise = 1.0, terrace = 0, terraceDepth = 0;
    String vine;
    double vineCoverage;
    public Integer tint;
    public boolean corrupted;
    boolean liveTerrain;

    public static final Map<String, TitanSkin> ALL = new LinkedHashMap<>();
    private static final Map<String, TitanSkin> VOID_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static TitanSkin find(String id) {
        if (id == null || id.isEmpty()) return null;
        String key = id.toLowerCase(Locale.ROOT);
        TitanSkin direct = ALL.get(key);
        if (direct != null) return direct;
        if (key.endsWith("_void")) {
            TitanSkin base = ALL.get(key.substring(0, key.length() - 5));
            return base == null ? null : voidCorrupt(base);
        }
        return null;
    }

    private static JsonArray blockPairs(Object... kv) {
        JsonArray arr = new JsonArray();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            JsonArray pair = new JsonArray();
            pair.add((String) kv[i]);
            pair.add(((Number) kv[i + 1]).doubleValue());
            arr.add(pair);
        }
        return arr;
    }

    public static TitanSkin voidCorrupt(TitanSkin base) {
        if (base == null || base.corrupted) return base;
        return VOID_CACHE.computeIfAbsent(
                base.id,
                k -> {
                    JsonObject o = base.raw != null ? base.raw.deepCopy() : new JsonObject();
                    o.remove("coats");
                    o.addProperty("id", base.id + "_void");
                    o.addProperty("name", "Void " + base.name);
                    o.addProperty("tint", "#3E1C63");

                    JsonObject coreObj = new JsonObject();
                    coreObj.add(
                            "blocks",
                            blockPairs(
                                    "Rock_Basalt",
                                    6,
                                    "Rock_Basalt_Cobble",
                                    2.5,
                                    "Rock_Crystal_Void_Block",
                                    1.5));
                    o.add("core", coreObj);

                    JsonObject subObj = new JsonObject();
                    subObj.addProperty("depth", Math.max(2, base.subDepth));
                    subObj.add(
                            "blocks",
                            blockPairs(
                                    "Rock_Basalt",
                                    5.5,
                                    "Rock_Basalt_Cobble",
                                    3,
                                    "Rock_Crystal_Void_Block",
                                    1.5));
                    o.add("subsurface", subObj);

                    JsonObject sideObj =
                            o.has("side") && o.get("side").isJsonObject()
                                    ? o.getAsJsonObject("side")
                                    : new JsonObject();
                    JsonArray sideArr =
                            sideObj.has("blocks") && sideObj.get("blocks").isJsonArray()
                                    ? sideObj.getAsJsonArray("blocks")
                                    : new JsonArray();
                    for (JsonElement pair :
                            blockPairs(
                                    "Rock_Basalt",
                                    5,
                                    "Rock_Basalt_Cobble",
                                    2.5,
                                    "Rock_Crystal_Void_Block",
                                    1.8)) sideArr.add(pair);
                    sideObj.add("blocks", sideArr);
                    o.add("side", sideObj);

                    JsonObject accObj = new JsonObject();
                    accObj.addProperty("veins", Math.max(7, base.veins + 4));
                    accObj.addProperty("radius", Math.max(1.5, base.accentRadius + 0.45));
                    accObj.add(
                            "blocks",
                            blockPairs(
                                    "Rock_Crystal_Void_Block", 6, "Rock_Crystal_Purple_Block", 4));
                    o.add("accent", accObj);

                    JsonObject eyeObj = new JsonObject();
                    eyeObj.add(
                            "blocks",
                            blockPairs(
                                    "Rock_Crystal_Void_Block",
                                    6.5,
                                    "Rock_Crystal_Purple_Block",
                                    3.5));
                    if (!base.eye.isEmpty()) o.add("eye", eyeObj.deepCopy());
                    if (!base.iris.isEmpty()) o.add("iris", eyeObj.deepCopy());
                    if (!base.spots.isEmpty()) o.add("spots", eyeObj.deepCopy());
                    if (!base.tip.isEmpty()) o.add("tip", eyeObj.deepCopy());

                    JsonObject vines = new JsonObject();
                    vines.addProperty("block", "Plant_Liana_Void");
                    vines.addProperty("coverage", Math.max(0.28, base.vineCoverage));
                    o.add("vines", vines);

                    TitanSkin v = parse(o);
                    v.corrupted = true;
                    return v;
                });
    }

    JsonObject raw;
    public String coatName = "";
    private final Map<Integer, TitanSkin> coats = new java.util.HashMap<>();

    int coatCount() {
        return raw != null && raw.has("coats") ? raw.getAsJsonArray("coats").size() : 0;
    }

    TitanSkin coat(long seed) {
        int n = coatCount();
        if (n == 0) return this;
        long h = (seed + 0xC0A7L) * 0x9E3779B97F4A7C15L;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        int i = (int) Math.floorMod(h, (long) n);
        synchronized (coats) {
            return coats.computeIfAbsent(
                    i,
                    j -> {
                        JsonObject o = raw.deepCopy(),
                                c = raw.getAsJsonArray("coats").get(j).getAsJsonObject();
                        o.remove("coats");
                        for (Map.Entry<String, JsonElement> e : c.entrySet())
                            if (!e.getKey().equals("name")) o.add(e.getKey(), e.getValue());
                        TitanSkin s = parse(o);
                        s.coatName = c.has("name") ? c.get("name").getAsString() : "coat " + j;
                        return s;
                    });
        }
    }

    static TitanSkin parse(Reader r) {
        return parse(JsonParser.parseReader(r).getAsJsonObject());
    }

    static TitanSkin parse(JsonObject o) {
        TitanSkin s = new TitanSkin();
        s.raw = o;
        s.id = str(o, "id", "skin");
        s.name = str(o, "name", s.id);
        s.biome = str(o, "biome", "");
        s.zone = str(o, "zone", "1");
        blocks(o, "top", s.top);
        blocks(o, "side", s.side);
        blocks(o, "subsurface", s.sub);
        blocks(o, "core", s.core);
        blocks(o, "neck", s.neck);
        blocks(o, "accent", s.accent);
        blocks(o, "cover", s.cover);
        blocks(o, "belly", s.belly);
        blocks(o, "spine", s.spine);
        blocks(o, "spots", s.spots);
        blocks(o, "eye", s.eye);
        blocks(o, "beach", s.beach);
        blocks(o, "reef", s.reef);
        blocks(o, "drift", s.drift);
        s.isle = !s.beach.isEmpty();
        s.sea = !s.belly.isEmpty() && !s.isle;
        blocks(o, "feather", s.feather);
        blocks(o, "ruff", s.ruff);
        blocks(o, "bare", s.bare);
        blocks(o, "beak", s.beak);
        blocks(o, "iris", s.iris);
        blocks(o, "shaft", s.shaft);
        s.air = !s.feather.isEmpty();
        blocks(o, "leg", s.leg);
        blocks(o, "band", s.band);
        blocks(o, "tip", s.tip);
        blocks(o, "skull", s.skull);
        blocks(o, "scute", s.scute);
        blocks(o, "maw", s.maw);
        s.slides = !s.skull.isEmpty();
        s.strata = num(o, "side", "strata", s.strata);
        s.subDepth = (int) num(o, "subsurface", "depth", s.subDepth);
        s.veins = (int) num(o, "accent", "veins", s.veins);
        s.accentRadius = num(o, "accent", "radius", s.accentRadius);
        s.coverChance = num(o, "cover", "chance", s.coverChance);
        s.propsPer100 = num(o, "props", "per100", s.propsPer100);
        s.propSpacing = num(o, "props", "spacing", s.propSpacing);
        list(o, "props", "prefabs", s.props);
        list(o, "signature", "prefabs", s.signature);
        info(o, "props", s);
        info(o, "signature", s);
        if (o.has("vines") && o.get("vines").isJsonObject()) {
            s.vine = str(o.getAsJsonObject("vines"), "block", null);
            s.vineCoverage = num(o, "vines", "coverage", 0.1);
        }
        String tint = str(o, "tint", null);
        if (tint != null) s.tint = 0xFF000000 | Integer.parseInt(tint.replace("#", ""), 16);
        s.noise = num(o, "shape", "noise", s.noise);
        s.terrace = num(o, "shape", "terrace", s.terrace);
        s.terraceDepth = num(o, "shape", "terraceDepth", s.terraceDepth);
        if (s.core.isEmpty()) throw new IllegalArgumentException(s.id + ": core blocks missing");
        return s;
    }

    public static void loadAll() {
        ALL.clear();
        try (InputStream in = TitanSkin.class.getResourceAsStream("/titans/skins/index.json")) {
            if (in == null) {
                TitanEngine.log("skins/index.json missing from the jar");
                return;
            }
            JsonArray ids =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonArray();
            for (JsonElement e : ids) {
                String id = e.getAsString();
                try (InputStream f =
                        TitanSkin.class.getResourceAsStream("/titans/skins/" + id + ".json")) {
                    if (f == null) {
                        TitanEngine.log("skin " + id + ": file missing");
                        continue;
                    }
                    TitanSkin s = parse(new InputStreamReader(f, StandardCharsets.UTF_8));
                    ALL.put(s.id.toLowerCase(Locale.ROOT), s);
                } catch (Exception ex) {
                    TitanEngine.log("skin " + id + " failed: " + ex);
                }
            }
            TitanEngine.log("skins loaded: " + ALL.keySet());
        } catch (Exception ex) {
            TitanEngine.log("skins failed to load: " + ex);
        }
    }

    private static String str(JsonObject o, String k, String d) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : d;
    }

    private static double num(JsonObject o, String sec, String k, double d) {
        if (!o.has(sec) || !o.get(sec).isJsonObject()) return d;
        JsonObject s = o.getAsJsonObject(sec);
        return MoveLibrary.num(s, k, d);
    }

    private static void info(JsonObject o, String sec, TitanSkin s) {
        if (!o.has(sec) || !o.getAsJsonObject(sec).has("prefabs")) return;
        for (JsonElement e : o.getAsJsonObject(sec).getAsJsonArray("prefabs")) {
            if (!e.isJsonArray()) continue;
            JsonArray a = e.getAsJsonArray();
            s.prefabInfo.put(
                    sec + ":" + a.get(0).getAsString(),
                    new double[] {
                        a.size() > 2 ? a.get(2).getAsDouble() : 0,
                        a.size() > 3 ? a.get(3).getAsDouble() : 0
                    });
        }
    }

    public double[] prefab(String sec, String path) {
        return prefabInfo.getOrDefault(sec + ":" + path, new double[] {0, 0});
    }

    private static void blocks(JsonObject o, String sec, Pick into) {
        list(o, sec, "blocks", into);
    }

    private static void list(JsonObject o, String sec, String key, Pick into) {
        if (!o.has(sec) || !o.get(sec).isJsonObject()) return;
        JsonObject s = o.getAsJsonObject(sec);
        if (!s.has(key) || !s.get(key).isJsonArray()) return;
        for (JsonElement e : s.getAsJsonArray(key)) {
            if (e.isJsonArray())
                into.add(
                        e.getAsJsonArray().get(0).getAsString(),
                        e.getAsJsonArray().size() > 1
                                ? e.getAsJsonArray().get(1).getAsDouble()
                                : 1);
            else into.add(e.getAsString(), 1);
        }
    }
}
