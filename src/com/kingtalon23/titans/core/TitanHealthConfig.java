package com.kingtalon23.titans.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public final class TitanHealthConfig {
    static float defaultHp = 100f;
    static float healDelaySeconds = 60f;
    static float healPerSecond = 0.1f;
    static final Map<String, Float> exact = new LinkedHashMap<>();
    static final Map<String, Float> contains = new LinkedHashMap<>();
    static final Map<String, Float> prefix = new LinkedHashMap<>();
    public static final Map<String, Float> classes = new LinkedHashMap<>();
    static volatile String className = "titan";

    public record Size(
            double height,
            int core,
            String block,
            double golemScale,
            float pool,
            int drops,
            String drop) {}

    public static final Map<String, Size> sizes = new LinkedHashMap<>();

    static {
        sizes.put(
                "elite", new Size(0, 1, "Titan_Core_Elite", 0, 300, 3, "Ingredient_Crystal_Green"));
        sizes.put(
                "brute",
                new Size(20, 2, "Titan_Core_Brute", 0.6, 600, 6, "Ingredient_Crystal_Cyan"));
        sizes.put(
                "titan",
                new Size(38, 3, "Titan_Core_Titan", 1, 1100, 12, "Ingredient_Crystal_Blue"));
        sizes.put(
                "colossus",
                new Size(68, 5, "Titan_Core_Colossus", 1.5, 2200, 25, "Ingredient_Crystal_Red"));
        sizes.put(
                "primordial",
                new Size(95, 7, "Titan_Core_Primordial", 2, 4000, 50, "Ingredient_Crystal_Yellow"));
    }

    public static String classFor(double height) {
        String best = null;
        for (Map.Entry<String, Size> e : sizes.entrySet())
            if (best == null || height >= e.getValue().height) best = e.getKey();
        return best;
    }

    public static Size size(String cls) {
        return sizes.getOrDefault(cls, sizes.get("titan"));
    }

    static final Map<String, Float> weaponType = new LinkedHashMap<>();
    static final Map<String, Float> weaponTier = new LinkedHashMap<>();
    static float weaponDefault = 20f;

    public static float weaponHp(String itemId) {
        if (itemId == null || itemId.equals("hand")) return weaponDefault / 2f;
        Float own = weapon.get(itemId);
        if (own != null) return own;
        String id = itemId.toLowerCase(Locale.ROOT);
        float base = weaponDefault, tier = 1f;
        for (Map.Entry<String, Float> e : weaponType.entrySet())
            if (id.contains(e.getKey().toLowerCase(Locale.ROOT))) {
                base = e.getValue();
                break;
            }
        for (Map.Entry<String, Float> e : weaponTier.entrySet())
            if (id.contains(e.getKey().toLowerCase(Locale.ROOT))) {
                tier = e.getValue();
                break;
            }
        return base * tier;
    }

    public static final Map<String, Float> weapon = new LinkedHashMap<>(),
            slice = new LinkedHashMap<>(),
            cut = new LinkedHashMap<>(),
            speed = new LinkedHashMap<>();

    static int cuts(String itemId) {
        return itemId == null
                ? 1
                : Math.max(1, Math.min(8, Math.round(cut.getOrDefault(itemId, 1f))));
    }

    private static final Map<String, Float> tear = new LinkedHashMap<>();

    static double tear(String what, double or) {
        Float f = tear.get(what);
        return f == null ? or : f;
    }

    static int slices(String itemId) {
        return Math.max(1, Math.min(24, Math.round(slice.getOrDefault(itemId, 7f))));
    }

    public static String heart(String cls) {
        return "Titan_Heart_" + Character.toUpperCase(cls.charAt(0)) + cls.substring(1);
    }

    public static void load() {
        classes.put("elite", 0.6f);
        classes.put("brute", 1f);
        classes.put("titan", 1.6f);
        classes.put("colossus", 2.6f);
        classes.put("primordial", 4.2f);
        try (InputStream in = TitanHealthConfig.class.getResourceAsStream("/titans/health.json")) {
            if (in == null) {
                TitanEngine.log("health.json missing from the jar; using built-in defaults");
                builtIn();
                return;
            }
            JsonObject o =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonObject();
            if (o.has("default")) defaultHp = o.get("default").getAsFloat();
            if (o.has("weaponDefault")) weaponDefault = o.get("weaponDefault").getAsFloat();
            if (o.has("healDelaySeconds"))
                healDelaySeconds = Math.max(0, o.get("healDelaySeconds").getAsFloat());
            if (o.has("healPerSecond"))
                healPerSecond = Math.max(0, o.get("healPerSecond").getAsFloat());
            TitanEngine.log(
                    "healing: "
                            + healDelaySeconds
                            + " s after a Titan's last hit, "
                            + healPerSecond
                            + " health/s");
            read(o, "weapon", weapon);
            read(o, "slice", slice);
            read(o, "tear", tear);
            read(o, "cut", cut);
            read(o, "speed", speed);
            read(o, "weaponType", weaponType);
            read(o, "weaponTier", weaponTier);
            TitanEngine.log(
                    "weapon table: default="
                            + weaponDefault
                            + " own="
                            + weapon
                            + " types="
                            + weaponType
                            + " tiers="
                            + weaponTier);
            read(o, "exact", exact);
            read(o, "contains", contains);
            read(o, "prefix", prefix);
            read(o, "classes", classes);
            if (o.has("sizes"))
                for (Map.Entry<String, Size> e : sizes.entrySet()) {
                    if (!o.getAsJsonObject("sizes").has(e.getKey())) continue;
                    JsonObject s = o.getAsJsonObject("sizes").getAsJsonObject(e.getKey());
                    Size z = e.getValue();
                    e.setValue(
                            new Size(
                                    s.has("height") ? s.get("height").getAsDouble() : z.height,
                                    s.has("core")
                                            ? Math.max(1, Math.min(15, s.get("core").getAsInt()))
                                            : z.core,
                                    s.has("block") ? s.get("block").getAsString() : z.block,
                                    s.has("golemScale")
                                            ? s.get("golemScale").getAsDouble()
                                            : z.golemScale,
                                    s.has("pool")
                                            ? Math.max(1, s.get("pool").getAsFloat())
                                            : z.pool,
                                    s.has("drops")
                                            ? Math.max(0, s.get("drops").getAsInt())
                                            : z.drops,
                                    s.has("drop") ? s.get("drop").getAsString() : z.drop));
                }
            TitanEngine.log(
                    "health table: default="
                            + defaultHp
                            + " exact="
                            + exact
                            + " contains="
                            + contains
                            + " prefix="
                            + prefix
                            + " classes="
                            + classes
                            + " sizes="
                            + sizes);
        } catch (Exception e) {
            TitanEngine.log("health.json failed to load (" + e + "); using built-in defaults");
            builtIn();
        }
    }

    private static void builtIn() {
        defaultHp = 100f;
        contains.put("Crystal", 25f);
        for (Size s : sizes.values()) exact.put(s.block, 190f);
        prefix.put("Plant_", 20f);
        prefix.put("Soil_", 40f);
        prefix.put("Wood_", 70f);
        prefix.put("Rock_Basalt", 140f);
        prefix.put("Rock_Volcanic", 140f);
    }

    private static void read(JsonObject o, String key, Map<String, Float> into) {
        if (!o.has(key) || !o.get(key).isJsonObject()) return;
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject(key).entrySet())
            into.put(e.getKey(), e.getValue().getAsFloat());
    }

    public static float tableHp(String id) {
        if (id == null) return defaultHp;
        Float v = exact.get(id);
        if (v != null) return v;
        for (Map.Entry<String, Float> e : contains.entrySet())
            if (id.contains(e.getKey())) return e.getValue();
        String best = null;
        for (String p : prefix.keySet())
            if (id.startsWith(p) && (best == null || p.length() > best.length())) best = p;
        return best != null ? prefix.get(best) : defaultHp;
    }

    static float multiplier() {
        return classes.getOrDefault(className, 1f);
    }

    static float effectiveHp(String id) {
        return tableHp(id) * multiplier();
    }

    static boolean setClass(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (!classes.containsKey(n)) return false;
        className = n;
        return true;
    }

    private TitanHealthConfig() {}
}
