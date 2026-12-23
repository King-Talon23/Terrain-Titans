package com.kingtalon23.titans.shape;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.core.TitanEngine;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

public final class CaveSkin {
    public String id, name, zone, biome;
    public final TitanSkin.Pick rock = new TitanSkin.Pick(),
            wet = new TitanSkin.Pick(),
            deep = new TitanSkin.Pick(),
            flesh = new TitanSkin.Pick(),
            rib = new TitanSkin.Pick(),
            tooth = new TitanSkin.Pick();
    final TitanSkin.Pick growth = new TitanSkin.Pick(),
            sprout = new TitanSkin.Pick(),
            glow = new TitanSkin.Pick(),
            bed = new TitanSkin.Pick(),
            cover = new TitanSkin.Pick();
    public String tip = "Rock_Stone_Stalactite_Large",
            tipSmall = "Rock_Stone_Stalactite_Small",
            pool = "Poison_Source",
            oreRock = "Stone";
    double coverChance = 0.08;

    public static final Map<String, CaveSkin> ALL = new LinkedHashMap<>();

    static CaveSkin parse(Reader r) {
        JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
        CaveSkin s = new CaveSkin();
        s.id = str(o, "id", "cave");
        s.name = str(o, "name", s.id);
        s.zone = str(o, "zone", "1");
        s.biome = str(o, "biome", "");
        pick(o, "rock", s.rock);
        pick(o, "wet", s.wet);
        pick(o, "deep", s.deep);
        pick(o, "flesh", s.flesh);
        pick(o, "rib", s.rib);
        pick(o, "tooth", s.tooth);
        if (s.tooth.isEmpty()) pick(o, "rib", s.tooth);
        pick(o, "growth", s.growth);
        pick(o, "sprout", s.sprout);
        pick(o, "glow", s.glow);
        pick(o, "bed", s.bed);
        pick(o, "cover", s.cover);
        s.tip = str(o, "tip", s.tip);
        s.tipSmall = str(o, "tipSmall", s.tipSmall);
        s.pool = str(o, "pool", s.pool);
        s.oreRock = str(o, "oreRock", s.oreRock);
        if (o.has("coverChance")) s.coverChance = o.get("coverChance").getAsDouble();
        return s;
    }

    static String family(String rock) {
        for (String f :
                new String[] {
                    "Rock_Sandstone",
                    "Rock_Volcanic",
                    "Rock_Basalt",
                    "Rock_Calcite",
                    "Rock_Chalk",
                    "Rock_Aqua",
                    "Rock_Ice",
                    "Rock_Stone"
                }) if (rock.startsWith(f)) return f;
        return null;
    }

    public static void loadAll() {
        ALL.clear();
        try (InputStream in = CaveSkin.class.getResourceAsStream("/titans/caves/index.json")) {
            if (in == null) {
                TitanEngine.log("caves/index.json missing");
                return;
            }
            for (JsonElement e :
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonArray()) {
                try (InputStream f =
                        CaveSkin.class.getResourceAsStream(
                                "/titans/caves/" + e.getAsString() + ".json")) {
                    if (f == null) continue;
                    CaveSkin s = parse(new InputStreamReader(f, StandardCharsets.UTF_8));
                    ALL.put(s.id, s);
                }
            }
        } catch (Exception ex) {
            TitanEngine.log("cave skins: " + ex);
        }
    }

    private static String str(JsonObject o, String k, String d) {
        return o.has(k) ? o.get(k).getAsString() : d;
    }

    private static void pick(JsonObject o, String k, TitanSkin.Pick p) {
        if (!o.has(k)) return;
        JsonElement e = o.get(k);
        if (e.isJsonPrimitive()) {
            p.add(e.getAsString(), 1);
            return;
        }
        for (JsonElement x : (JsonArray) e) {
            JsonArray a = x.getAsJsonArray();
            p.add(a.get(0).getAsString(), a.get(1).getAsDouble());
        }
    }
}
