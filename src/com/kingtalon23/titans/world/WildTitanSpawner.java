package com.kingtalon23.titans.world;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hypixel.hytale.builtin.hytalegenerator.plugin.Handle;
import com.hypixel.hytale.builtin.worldgen.biome.Biome;
import com.hypixel.hytale.builtin.worldgen.biome.CustomBiome;
import com.hypixel.hytale.builtin.worldgen.chunk.ChunkGenerator;
import com.hypixel.hytale.builtin.worldgen.chunk.ZoneBiomeResult;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.math.vector.Transform;
import com.hypixel.hytale.server.core.asset.type.environment.config.Environment;
import com.hypixel.hytale.server.core.modules.interaction.components.PlacedByInteractionComponent;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.EnvironmentSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.worldgen.IWorldGen;
import com.kingtalon23.titans.behavior.CaveLife;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.SerpentBody;
import com.kingtalon23.titans.body.SwimmerBody;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.persistence.ActiveTitanStore;
import com.kingtalon23.titans.shape.SerpentineShape;
import com.kingtalon23.titans.shape.TitanSkin;
import com.kingtalon23.titans.wake.HillFormation;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.wake.TitanLairBuilder;

import org.joml.Vector3d;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

public final class WildTitanSpawner {

    record Pick(TitanSpecies kind, TitanSkin skin, double share, int ground) {}

    record Rare(
            TitanSpecies kind,
            double share,
            String cls,
            Map<Integer, List<TitanSkin>> skins,
            @Nullable Pattern where,
            double open,
            double fromSpawn,
            @Nullable Pattern around) {
        boolean fits(Land land, List<double[]> spawns, int x, int z) {
            return why(land, spawns, x, z) == null;
        }

        @Nullable
        List<TitanSkin> skins(int zone, @Nullable String text) {
            List<TitanSkin> l = skins.get(zone);
            return l != null || skins.size() != 1 ? l : skins.values().iterator().next();
        }

        @Nullable
        String why(Land land, List<double[]> spawns, int x, int z) {
            for (double[] v : spawns)
                if (Math.hypot(v[0] - x, v[1] - z) < fromSpawn)
                    return String.format("within %.0f of a spawn", fromSpawn);
            if (where == null) return null;
            for (int j = 36; j >= 0; j--) {
                double a = j * Math.PI / 6 + (j / 12) * 0.26,
                        o = j == 36 ? 0 : open * (j / 12 + 1) / 3;
                String t = land.text((int) (x + Math.sin(a) * o), (int) (z + Math.cos(a) * o));
                Pattern p = o == 0 || around == null ? where : around;
                if (t == null || !p.matcher(t).find())
                    return o == 0 ? "the land is " + t : String.format("%s %.0f blocks off", t, o);
            }
            return null;
        }
    }

    record Rule(Pattern where, int zone, List<Pick> picks) {}

    static final Rule BARE = new Rule(Pattern.compile("(?!)"), 0, List.of());

    static boolean anyRare(Rules r, TitanSpecies k) {
        for (Rare e : r.rare) if (e.kind == k && e.where != null) return true;
        return false;
    }

    public static final class Rules {
        public boolean on;
        double spacing = 1000,
                fromSpawn,
                range,
                close,
                closePer,
                spread,
                margin,
                vary,
                voidChance = 0.08,
                voidChanceZone4 = 0.15;
        int tries, farTries, builtMost;
        public final java.util.Set<String> natural = new java.util.HashSet<>();
        public Pattern never, built, maybe;
        final Map<Integer, LinkedHashMap<String, Double>> zones = new HashMap<>();
        final List<Rule> places = new ArrayList<>();
        final List<Rare> rare = new ArrayList<>();

        @Nullable
        Rule of(@Nullable String text) {
            if (text == null || never == null || never.matcher(text).find()) return null;
            for (Rule r : places)
                if (r.where.matcher(text).find()) return r.picks.isEmpty() ? null : r;
            return null;
        }
    }

    public static volatile Rules rules = new Rules();
    private static Path own;

    public static void load(@Nullable Path folder) {
        own = folder == null ? null : folder.resolve("spawn.json");
        TitanEngine.log("wild: " + reload());
    }

    static String reload() {
        try (InputStream in = WildTitanSpawner.class.getResourceAsStream("/titans/spawn.json")) {
            if (in == null) return "spawn.json missing from the jar; nobody comes by itself";
            JsonObject o =
                    JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8))
                            .getAsJsonObject();
            String from = "the jar";
            if (own != null && Files.exists(own))
                try {
                    for (Map.Entry<String, JsonElement> e :
                            JsonParser.parseString(Files.readString(own))
                                    .getAsJsonObject()
                                    .entrySet()) o.add(e.getKey(), e.getValue());
                    from = own.toString();
                } catch (Exception e) {
                    from = "the jar (" + own + " could not be read: " + e + ")";
                }
            Rules r = rules = parse(o);
            for (Den d : dens.values()) {
                d.plans.clear();
                d.asked.clear();
                d.now = null;
                d.land = null;
                d.noLand = false;
            }
            return (r.on ? "on" : "OFF")
                    + String.format(
                            Locale.ROOT,
                            ", one place per %.0f x %.0f blocks, none within %.0f of the spawn, put"
                                    + " down from %.0f blocks, %d kinds of land, numbers from %s",
                            r.spacing,
                            r.spacing,
                            r.fromSpawn,
                            r.range,
                            r.places.size(),
                            from);
        } catch (Exception e) {
            return "spawn.json failed to load (" + e + "); still as before";
        }
    }

    static Rules parse(JsonObject o) {
        Rules r = new Rules();
        r.on = MoveLibrary.num(o, "on", 1) != 0;
        r.spacing = Math.max(300, MoveLibrary.num(o, "spacing", 1000));
        r.fromSpawn = MoveLibrary.num(o, "fromSpawn", 300);
        r.range = KinematicRig.clamp(MoveLibrary.num(o, "range", 340), 100, 800);
        r.close = MoveLibrary.num(o, "close", 60);
        r.closePer = MoveLibrary.num(o, "closePerScale", 90);
        r.spread = KinematicRig.clamp(MoveLibrary.num(o, "spread", 130), 0, 0.2 * r.spacing);
        r.margin = MoveLibrary.num(o, "margin", 24);
        r.vary = KinematicRig.clamp(MoveLibrary.num(o, "vary", 0.1), 0, 0.2);
        r.voidChance = KinematicRig.clamp(MoveLibrary.num(o, "voidChance", 0.08), 0, 1);
        r.voidChanceZone4 = KinematicRig.clamp(MoveLibrary.num(o, "voidChanceZone4", 0.15), 0, 1);
        r.tries = (int) KinematicRig.clamp(MoveLibrary.num(o, "tries", 8), 1, 30);
        r.farTries = (int) KinematicRig.clamp(MoveLibrary.num(o, "farTries", 16), 0, 60);
        r.builtMost = (int) MoveLibrary.num(o, "builtMost", 6);
        r.never = Pattern.compile(o.get("never").getAsString());
        r.built = Pattern.compile(o.get("built").getAsString());
        r.maybe = Pattern.compile(o.get("maybeBuilt").getAsString());
        try (InputStream in = WildTitanSpawner.class.getResourceAsStream("/titans/natural.json")) {
            for (JsonElement e :
                    JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8))
                            .getAsJsonArray()) r.natural.add(e.getAsString());
        } catch (Exception e) {
            TitanEngine.log("wild: natural.json could not be read: " + e);
        }
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("zones").entrySet()) {
            LinkedHashMap<String, Double> m = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> c : e.getValue().getAsJsonObject().entrySet())
                m.put(c.getKey(), c.getValue().getAsDouble());
            r.zones.put(Integer.parseInt(e.getKey()), m);
        }
        if (o.has("rare"))
            for (JsonElement e : o.getAsJsonArray("rare")) {
                JsonObject q = e.getAsJsonObject();
                TitanSpecies k = TitanSpecies.of(q.get("kind").getAsString());
                Map<Integer, List<TitanSkin>> m = new HashMap<>();
                for (Map.Entry<String, JsonElement> c : q.getAsJsonObject("skins").entrySet())
                    for (String id : c.getValue().getAsString().split(" ")) {
                        TitanSkin s = TitanSkin.ALL.get(id);
                        if (s != null)
                            m.computeIfAbsent(Integer.parseInt(c.getKey()), n -> new ArrayList<>())
                                    .add(s);
                        else
                            TitanEngine.log(
                                    "wild: no skin "
                                            + c.getValue()
                                            + ", left out of "
                                            + q.get("kind"));
                    }
                String cls = q.get("class").getAsString();
                if (k == null || TitanHealthConfig.sizes.get(cls) == null) {
                    TitanEngine.log(
                            "wild: no "
                                    + (k == null ? "kind " + q.get("kind") : "class " + cls)
                                    + ", left out of the rare ones");
                    continue;
                }
                r.rare.add(
                        new Rare(
                                k,
                                KinematicRig.clamp(MoveLibrary.num(q, "share", 0), 0, 1),
                                cls,
                                m,
                                q.has("where")
                                        ? Pattern.compile(q.get("where").getAsString())
                                        : null,
                                KinematicRig.clamp(MoveLibrary.num(q, "open", 0), 0, 600),
                                MoveLibrary.num(q, "fromSpawn", 0),
                                q.has("around")
                                        ? Pattern.compile(q.get("around").getAsString())
                                        : null));
            }
        for (JsonElement e : o.getAsJsonArray("places")) {
            JsonObject q = e.getAsJsonObject();
            List<Pick> l = new ArrayList<>();
            for (JsonElement t : q.has("titans") ? q.getAsJsonArray("titans") : new JsonArray()) {
                JsonObject p = t.getAsJsonObject();
                TitanSpecies k = TitanSpecies.of(p.get("kind").getAsString());
                TitanSkin s = TitanSkin.ALL.get(p.get("skin").getAsString());
                if (k == null || s == null) {
                    TitanEngine.log(
                            "wild: no "
                                    + (k == null
                                            ? "kind " + p.get("kind")
                                            : "skin " + p.get("skin"))
                                    + ", left out of "
                                    + q.get("where"));
                    continue;
                }
                String g = p.has("ground") ? p.get("ground").getAsString() : "";
                l.add(
                        new Pick(
                                k,
                                s,
                                MoveLibrary.num(p, "share", 1),
                                g.equals("low") ? -1 : g.equals("high") ? 1 : 0));
            }
            r.places.add(
                    new Rule(
                            Pattern.compile(q.get("where").getAsString()),
                            (int) MoveLibrary.num(q, "zone", 0),
                            l));
        }
        return r;
    }

    public interface Land {
        @Nullable
        String text(int x, int z);

        double high(int x, int z);
    }

    static final class Place {
        final String id, text;
        final int x, z;
        final long seed;
        final Pick pick;
        final List<String> classes;
        final List<double[]> spots = new ArrayList<>();
        int size, tries;
        long again;
        String why = "", soon;
        @Nullable Consumer<String> put;
        List<Place> rest = List.of();

        Place(int x, int z, long seed, String text, Pick pick, List<String> classes) {
            id = x + "," + z;
            this.x = x;
            this.z = z;
            this.seed = seed;
            this.text = text;
            this.pick = pick;
            this.classes = classes;
        }

        String cls() {
            return classes.get(size);
        }

        double scale(Rules r) {
            double vary = pick.kind.varies(r.vary),
                    b =
                            Math.min(
                                    TitanHealthConfig.sizes.get(cls()).golemScale()
                                            * pick.kind.wildSize(),
                                    pick.kind.most() / (1 + vary));
            return KinematicRig.clamp(
                    Math.round(1000 * b * (1 + vary * (2 * new Random(seed).nextDouble() - 1)))
                            / 1000.0,
                    pick.kind.least(),
                    pick.kind.most());
        }

        boolean lies() {
            return pick.kind.buriesWild();
        }
    }

    private static long mix(long a, long b, long c) {
        long h = 0x9E3779B97F4A7C15L;
        for (long v : new long[] {a, b, c}) {
            h += v;
            for (int i = 0; i < 2; i++) {
                h ^= h >>> 32;
                h *= 0xD6E8FEB86659FD93L;
            }
            h ^= h >>> 32;
            h += 0x632BE59BD9B4E019L;
        }
        return h;
    }

    private static final Pattern ZONE = Pattern.compile("Zone(\\d)");

    @Nullable
    static Place plan(Rules r, Land land, long world, List<double[]> spawns, int cx, int cz) {
        Random q = new Random(mix(world, cx, cz));
        int x = (int) Math.floor((cx + 0.2 + 0.6 * q.nextDouble()) * r.spacing),
                z = (int) Math.floor((cz + 0.2 + 0.6 * q.nextDouble()) * r.spacing);
        double who = q.nextDouble(), how = q.nextDouble();
        long seed = 1 + q.nextInt(Integer.MAX_VALUE - 1);
        String text = land.text(x, z);
        Rule rule = r.of(text);
        if (rule == null) return null;
        double sum = 0;
        for (Pick p : rule.picks) sum += p.share;
        Pick pick = rule.picks.get(rule.picks.size() - 1);
        for (Pick p : rule.picks)
            if ((who -= p.share / sum) < 0) {
                pick = p;
                break;
            }
        int zone = rule.zone;
        if (zone == 0) {
            var m = ZONE.matcher(text);
            zone = m.find() ? Integer.parseInt(m.group(1)) : 0;
        }
        List<String> classes =
                pick.kind.underground()
                        ? List.of("brute")
                        : pick.kind.wildClass() != null
                                ? List.of(pick.kind.wildClass(), "brute")
                                : classes(r, zone, how);
        Rare one = null;
        {
            double odd = new Random(mix(world + 77, cx, cz)).nextDouble();
            for (Rare a : r.rare) {
                if (a.kind.swims() != pick.kind.swims() || (odd -= a.share) >= 0) continue;
                List<TitanSkin> k = a.skins.get(zone);
                if (k != null && a.fits(land, spawns, x, z)) {
                    one = a;
                    pick = new Pick(a.kind, k.get((int) (seed / 7 % k.size())), 1, 0);
                    classes = List.of(a.cls);
                }
                break;
            }
        }
        if (classes.isEmpty()) return null;
        double vc = zone >= 4 ? r.voidChanceZone4 : r.voidChance;
        if (vc > 0
                && !pick.skin().corrupted
                && new Random(mix(world + 313, cx, cz)).nextDouble() < vc) {
            pick =
                    new Pick(
                            pick.kind(),
                            TitanSkin.voidCorrupt(pick.skin()),
                            pick.share(),
                            pick.ground());
        }
        Place p = new Place(x, z, seed, text, pick, classes);
        spots(r, land, spawns, p, rule, one, q, cx, cz, true);
        return p.spots.isEmpty() ? null : p;
    }

    private static void spots(
            Rules r,
            Land land,
            List<double[]> spawns,
            Place p,
            Rule rule,
            @Nullable Rare one,
            Random q,
            int cx,
            int cz,
            boolean farToo) {
        int x = p.x, z = p.z;
        double s = p.scale(r);
        List<double[]> all = new ArrayList<>();
        for (int i = 0; i < 40 + (farToo ? 4 * r.farTries : 0); i++) {
            double a = q.nextDouble() * 6.2832,
                    d = i == 0 ? 0 : r.spread * Math.sqrt(q.nextDouble());
            int ax = (int) Math.floor(x + Math.sin(a) * d),
                    az = (int) Math.floor(z + Math.cos(a) * d),
                    far = i < 40 ? 0 : 1;
            if (far == 1) {
                ax = (int) Math.floor((cx + 0.05 + 0.9 * q.nextDouble()) * r.spacing);
                az = (int) Math.floor((cz + 0.05 + 0.9 * q.nextDouble()) * r.spacing);
            }
            boolean ok = rule == BARE ? one != null : r.of(land.text(ax, az)) == rule;
            for (double[] v : spawns) ok &= Math.hypot(v[0] - ax, v[1] - az) > r.fromSpawn + 46 * s;
            if (ok && one != null) ok = one.fits(land, spawns, ax, az);
            if (!ok) continue;
            double lo = 1e9, hi = -1e9;
            for (int j = 0; j < 9; j++) {
                double b = j * Math.PI / 4,
                        o = j == 8 ? 0 : 24 * s,
                        h = land.high((int) (ax + Math.sin(b) * o), (int) (az + Math.cos(b) * o));
                if (!Double.isNaN(h)) {
                    lo = Math.min(lo, h);
                    hi = Math.max(hi, h);
                }
            }
            all.add(new double[] {ax, az, hi < lo ? i * 1e-3 : hi - lo, far});
        }
        if (p.lies()) all.sort(Comparator.comparingDouble(v -> v[2] + 1e6 * v[3]));
        int[] n = new int[2];
        for (double[] v : all) {
            boolean apart = true;
            for (double[] o : p.spots) apart &= Math.hypot(o[0] - v[0], o[1] - v[1]) > 20;
            if (apart && n[(int) v[3]] < (v[3] == 0 ? r.tries : r.farTries)) {
                p.spots.add(new double[] {v[0], v[1], Double.NaN, v[3], 0});
                n[(int) v[3]]++;
            }
        }
    }

    static List<Place> finds(
            Rules r,
            Land land,
            long world,
            List<double[]> spawns,
            TitanSpecies k,
            @Nullable TitanSkin want,
            int px,
            int pz) {
        return finds(r, land, world, spawns, k, want, px, pz, new ArrayList<>());
    }

    static List<Place> finds(
            Rules r,
            Land land,
            long world,
            List<double[]> spawns,
            TitanSpecies k,
            @Nullable TitanSkin want,
            int px,
            int pz,
            List<String> why) {
        List<Place> l = new ArrayList<>();
        java.util.function.BiConsumer<String, String> no =
                (at, m) -> {
                    if (why.size() < 8) why.add(at + ": " + m);
                };
        for (int rr = 150; rr <= 3000 && l.size() < 8; rr += 48) {
            int n = Math.max(6, (int) (2 * Math.PI * rr / 48));
            for (int i = 0; i < n && l.size() < 8; i++) {
                double a = 2 * Math.PI * i / n;
                int x = (int) Math.floor(px + Math.cos(a) * rr),
                        z = (int) Math.floor(pz + Math.sin(a) * rr);
                boolean apart = true;
                for (Place o : l) apart &= Math.hypot(o.x - x, o.z - z) > 400;
                if (!apart) continue;
                String text = land.text(x, z), at = x + " " + z;
                Rule rule = r.of(text);
                if (rule == null
                        && (!anyRare(r, k)
                                || text == null
                                || r.never != null && r.never.matcher(text).find())) continue;
                if (rule == null) rule = BARE;
                int zone = rule.zone;
                if (zone == 0) {
                    var m = ZONE.matcher(text == null ? "" : text);
                    zone = m.find() ? Integer.parseInt(m.group(1)) : 0;
                }
                Random q = new Random(mix(world + 991, x, z));
                long seed = 1 + q.nextInt(Integer.MAX_VALUE - 1);
                Pick pick = null;
                Rare one = null;
                List<String> classes = null;
                for (Pick c : rule.picks)
                    if (c.kind() == k && (want == null || c.skin() == want)) {
                        pick = c;
                        break;
                    }
                if (pick != null)
                    classes =
                            k.underground()
                                    ? List.of("brute")
                                    : k.wildClass() != null
                                            ? List.of(k.wildClass(), "brute")
                                            : classes(r, zone, q.nextDouble());
                else
                    for (Rare e : r.rare) {
                        if (e.kind != k) continue;
                        if (e.where != null && (text == null || !e.where.matcher(text).find()))
                            break;
                        List<TitanSkin> ks = e.skins(zone, text);
                        if (ks == null) {
                            no.accept(at, text + ": no skin of it for zone " + zone);
                            break;
                        }
                        if (want != null && !ks.contains(want)) {
                            no.accept(at, text + ": not " + want.id + " here");
                            break;
                        }
                        String m = e.why(land, spawns, x, z);
                        if (m != null) {
                            no.accept(at, text + ": not open, " + m);
                            break;
                        }
                        one = e;
                        pick =
                                new Pick(
                                        k,
                                        want != null ? want : ks.get((int) (seed / 7 % ks.size())),
                                        1,
                                        0);
                        classes = List.of(e.cls);
                        break;
                    }
                if (pick == null || classes.isEmpty()) continue;
                Place p = new Place(x, z, seed, text, pick, classes);
                double ps = p.scale(r),
                        keep = r.fromSpawn + r.spread + (k.deep() ? 600 * ps : 46 * ps);
                double[] sp = null;
                for (double[] v : spawns)
                    if (Math.hypot(v[0] - x, v[1] - z) < keep) {
                        sp = v;
                        break;
                    }
                if (sp != null) {
                    no.accept(
                            at,
                            text
                                    + ": too near to where players start ("
                                    + Math.round(Math.hypot(sp[0] - x, sp[1] - z))
                                    + " of "
                                    + Math.round(keep)
                                    + ")");
                    continue;
                }
                spots(r, land, spawns, p, rule, one, q, 0, 0, false);
                if (!p.spots.isEmpty()) l.add(p);
                else no.accept(at, text + ": no spot in it would do");
            }
        }
        return l;
    }

    static List<String> classes(Rules r, int zone, double how) {
        Map<String, Double> odds = r.zones.get(zone);
        if (odds == null) return List.of();
        List<String> order = new ArrayList<>(odds.keySet()),
                all = List.of("elite", "brute", "titan", "colossus", "primordial"),
                l = new ArrayList<>();
        double sum = 0;
        for (double v : odds.values()) sum += v;
        if (sum <= 0) return List.of();
        int at = order.size() - 1;
        for (int i = 0; i < order.size(); i++)
            if ((how -= odds.get(order.get(i)) / sum) < 0) {
                at = i;
                break;
            }
        for (int i = at; i >= 0; i--) {
            String c = order.get(i);
            while (c != null
                    && (TitanHealthConfig.sizes.get(c) == null
                            || TitanHealthConfig.sizes.get(c).golemScale() <= 0)) {
                int j = all.indexOf(c) + 1;
                c = j > 0 && j < all.size() ? all.get(j) : null;
            }
            if (c != null && !l.contains(c)) l.add(c);
        }
        return l;
    }

    static final class Used {
        String id;
        int x, z;
        String state, name, kind, skin, cls, why;
        int[] at;
    }

    private static final class Saved {
        boolean off;
        List<Used> used = new ArrayList<>();
        List<int[]> built = new ArrayList<>();
    }

    private static final class Den {
        boolean read, dirty, broken;
        Saved file = new Saved();
        final TreeSet<Long> built = new TreeSet<>();
        final Map<Long, Place> plans = new HashMap<>();
        final TreeSet<Long> asked = new TreeSet<>();
        Land land;
        List<double[]> spawns = List.of();
        boolean noLand;
        Place now;
        long since, beat, saved, wait;
        int gen;

        @Nullable
        Used used(Place p) {
            for (Used u : file.used) if (Math.hypot(u.x - p.x, u.z - p.z) < 150) return u;
            return null;
        }
    }

    private static final Map<World, Den> dens = new ConcurrentHashMap<>();

    private static Path path(World w) {
        return w.getSavePath().resolve("titans-wild.json");
    }

    private static long key(int x, int z) {
        return (long) x << 32 | z & 0xffffffffL;
    }

    private static void say(Place p, String m) {
        TitanEngine.log(
                "wild "
                        + p.id
                        + " ("
                        + p.cls()
                        + " "
                        + p.pick.skin.id
                        + " "
                        + p.pick.kind.id()
                        + ", "
                        + p.text
                        + "): "
                        + m);
    }

    private static Den den(World w) {
        Den d = dens.computeIfAbsent(w, k -> new Den());
        if (d.read) return d;
        d.read = true;
        try {
            if (Files.exists(path(w))) {
                Saved f = new Gson().fromJson(Files.readString(path(w)), Saved.class);
                if (f != null) {
                    d.file = f;
                    if (f.used == null) f.used = new ArrayList<>();
                    if (f.built != null) for (int[] c : f.built) d.built.add(key(c[0], c[1]));
                }
                TitanEngine.log(
                        "wild: "
                                + w.getName()
                                + ": "
                                + d.file.used.size()
                                + " place(s) used, "
                                + d.built.size()
                                + " chunks built in"
                                + (d.file.off ? ", wild Titans are OFF here" : ""));
            }
        } catch (Exception e) {
            TitanEngine.log(
                    "could not read "
                            + path(w)
                            + ": "
                            + e
                            + "; no wild Titans here, so that nobody comes twice");
            d.broken = true;
        }
        return d;
    }

    private static void save(World w, Den d) {
        if (!d.read || d.broken) return;
        d.dirty = false;
        d.saved = System.nanoTime();
        d.file.built = new ArrayList<>();
        for (long k : d.built) d.file.built.add(new int[] {(int) (k >> 32), (int) k});
        try {
            Path t = path(w).resolveSibling("titans-wild.json.new");
            Files.writeString(t, new Gson().toJson(d.file));
            Files.move(t, path(w), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            TitanEngine.log("could not save " + path(w) + ": " + e);
        }
    }

    static boolean grows(String name) {
        return rules.natural.contains(name);
    }

    private static boolean built(World w, Den d, int a, int b) {
        return d.built.contains(key(a, b)) || PlayerClaimTracker.in(w, a, b);
    }

    public static void stop() {
        for (Map.Entry<World, Den> e : dens.entrySet())
            if (e.getValue().dirty) save(e.getKey(), e.getValue());
    }

    public static void tick(World w) {
        if (!dens.containsKey(w)) dens.keySet().removeIf(q -> !q.isAlive());
        Den d = dens.computeIfAbsent(w, k -> new Den());
        long t = System.nanoTime();
        if (t - d.beat < 1_000_000_000L || !PlayerClaimTracker.known(w)) return;
        d.beat = t;
        SafeExecutor.on(w, () -> step(w, t));
    }

    private static void step(World w, long t) {
        if (!SleepingTitanManager.knows(w) || !ActiveTitanStore.knows(w)) return;
        Den d = den(w);
        if (d.dirty && t - d.saved > 30_000_000_000L) save(w, d);
        Rules r = rules;
        if (!r.on || d.file.off || d.broken || !land(w, d)) return;
        if (d.now != null) {
            if (d.gen == SleepingTitanManager.generation && t - d.since < 180_000_000_000L) return;
            later(d, d.now, "it was broken off");
        }
        List<ActiveTitanStore.Near> near = ActiveTitanStore.near(w);
        for (ActiveTitanStore.Near n : near)
            for (int cx = (int) Math.floor((n.at().x - r.range) / r.spacing);
                    cx <= Math.floor((n.at().x + r.range) / r.spacing);
                    cx++)
                for (int cz = (int) Math.floor((n.at().z - r.range) / r.spacing);
                        cz <= Math.floor((n.at().z + r.range) / r.spacing);
                        cz++) ask(w, d, cx, cz, null);
        if (SleepingTitanManager.clock < d.wait) return;
        for (Place p : d.plans.values()) {
            if (p == null || SleepingTitanManager.clock < p.again || d.used(p) != null) continue;
            double least = 1e9, s = p.scale(r);
            boolean seen = false;
            for (ActiveTitanStore.Near n : near) {
                least = Math.min(least, Math.hypot(n.at().x - p.x, n.at().z - p.z));
                seen |= n.sees(p.x, n.at().y, p.z);
            }
            if (least > r.range
                    || least < Math.min(r.range - 60, r.close + r.closePer * s)
                            && (seen || least < 60 + 60 * s)) continue;
            d.now = p;
            d.since = t;
            d.gen = SleepingTitanManager.generation;
            p.size = 0;
            p.why = "";
            p.soon = null;
            for (double[] v : p.spots) {
                v[2] = Double.NaN;
                v[4] = 0;
            }
            say(p, String.format("somebody is %.0f blocks off: looking at the ground", least));
            looks(w, d, p, 0, 0);
            return;
        }
    }

    private static boolean land(World w, Den d) {
        if (d.land != null || d.noLand) return d.land != null;
        IWorldGen gen = w.getChunkStore().getGenerator();
        if (gen == null) return false;
        int seed = (int) w.getWorldConfig().getSeed();
        if (gen instanceof ChunkGenerator g)
            d.land =
                    new Land() {
                        @Override
                        public String text(int x, int z) {
                            return g.callBound(() -> {
                                ZoneBiomeResult v = g.getZoneBiomeResultAt(seed, x, z);
                                Biome b = v == null ? null : v.getBiome();
                                return b == null
                                        ? null
                                        : words(
                                                v.getZoneResult().getZone().name(),
                                                b.getName(),
                                                b instanceof CustomBiome);
                            });
                        }

                        @Override
                        public double high(int x, int z) {
                            return g.callBound(() -> (double) g.getHeight(seed, x, z));
                        }
                    };
        else if (gen instanceof Handle h) {
            String name = h.getGeneratorProfile().worldStructureName();
            if (rules.of(name) != null)
                d.land =
                        new Land() {
                            @Override
                            public String text(int x, int z) {
                                return name;
                            }

                            @Override
                            public double high(int x, int z) {
                                return Double.NaN;
                            }
                        };
            else
                TitanEngine.log(
                        "wild: "
                                + w.getName()
                                + " is made of "
                                + name
                                + ", no Titan belongs there");
        } else
            TitanEngine.log(
                    "wild: "
                            + w.getName()
                            + " comes from "
                            + gen.getClass().getSimpleName()
                            + ", which knows no zones; nobody comes by itself there");
        d.noLand = d.land == null;
        if (d.noLand) return false;
        List<double[]> l = new ArrayList<>();
        try {
            var p = w.getWorldConfig().getSpawnProvider();
            Transform[] a = p != null ? p.getSpawnPoints() : gen.getSpawnPoints(seed);
            if (a != null)
                for (Transform t : a)
                    if (t != null) l.add(new double[] {t.getPosition().x, t.getPosition().z});
        } catch (RuntimeException e) {
            TitanEngine.log("wild: the spawn points could not be read: " + e);
        }
        if (l.isEmpty()) l.add(new double[] {0, 0});
        d.spawns = l;
        StringBuilder m = new StringBuilder();
        for (double[] v : l.subList(0, Math.min(4, l.size())))
            m.append(String.format(" %.0f %.0f", v[0], v[1]));
        TitanEngine.log(
                "wild: "
                        + w.getName()
                        + " with seed "
                        + seed
                        + ", "
                        + l.size()
                        + " spawn point(s):"
                        + m);
        return true;
    }

    @Nullable
    public static Land landOf(World w) {
        Den d = den(w);
        return land(w, d) ? d.land : null;
    }

    public static List<double[]> spawnsOf(World w) {
        return den(w).spawns;
    }

    static String words(String zone, String biome, boolean custom) {
        return zone
                + "/"
                + (custom ? "Custom_" : "Tile_")
                + biome.replaceFirst("^(Custom|Tile)_", "");
    }

    private static void ask(World w, Den d, int cx, int cz, @Nullable Runnable then) {
        long k = key(cx, cz);
        if (!d.asked.add(k)) {
            if (then != null) then.run();
            return;
        }
        Rules r = rules;
        Land land = d.land;
        List<double[]> spawns = d.spawns;
        long seed = w.getWorldConfig().getSeed();
        CompletableFuture.supplyAsync(() -> new Place[] {plan(r, land, seed, spawns, cx, cz)})
                .whenCompleteAsync(
                        SafeExecutor.done((p, err) -> {
                            if (err != null)
                                TitanEngine.log(
                                        "wild: square "
                                                + cx
                                                + " "
                                                + cz
                                                + " could not be worked out: "
                                                + err);
                            else if (r == rules) {
                                d.plans.put(k, p[0]);
                                if (p[0] != null)
                                    say(
                                            p[0],
                                            "planned, seed "
                                                    + p[0].seed
                                                    + ", "
                                                    + p[0].spots.size()
                                                    + " spots");
                            }
                            if (then != null) then.run();
                        }),
                        w);
    }

    private static boolean off(Den d, Place p) {
        return d.now != p || d.gen != SleepingTitanManager.generation;
    }

    private static void later(Den d, Place p, String why) {
        p.why = why;
        if (p.put != null) {
            if (d.now == p) d.now = null;
            TitanEngine.log(
                    "wild put " + p.pick.kind.id() + ": not at " + p.x + " " + p.z + ": " + why);
            p.put.accept("not at " + p.x + " " + p.z + ": " + why);
            putNext(d, p);
            return;
        }
        say(
                p,
                "not now: "
                        + why
                        + (++p.tries >= 5 ? "; left alone until the server starts again" : ""));
        p.again = p.tries >= 5 ? Long.MAX_VALUE : SleepingTitanManager.clock + 1800;
        if (d.now == p) d.now = null;
    }

    private static void use(
            World w,
            Den d,
            Place p,
            String state,
            @Nullable String name,
            @Nullable String why,
            int... at) {
        Used u = new Used();
        u.id = p.id;
        u.x = p.x;
        u.z = p.z;
        u.state = state;
        u.name = name;
        u.why = why;
        u.kind = p.pick.kind.id();
        u.skin = p.pick.skin.id;
        u.cls = p.cls();
        u.at = at.length == 0 ? null : at;
        d.file.used.add(u);
        if (d.now == p) d.now = null;
        if (p.put != null) {
            String m =
                    "there".equals(state) && at.length >= 3
                            ? "wild put "
                                    + p.pick.kind.id()
                                    + " at "
                                    + at[0]
                                    + " "
                                    + at[1]
                                    + " "
                                    + at[2]
                                    + " ("
                                    + p.text
                                    + "), "
                                    + name
                                    + ", "
                                    + p.pick.skin.id
                                    + " "
                                    + p.cls()
                            : "wild put "
                                    + p.pick.kind.id()
                                    + ": not at "
                                    + p.x
                                    + " "
                                    + p.z
                                    + ": "
                                    + why;
            TitanEngine.log(m);
            p.put.accept(m.substring(9));
            if (!"there".equals(state)) putNext(d, p);
        }
        d.wait = SleepingTitanManager.clock + 90;
        save(w, d);
    }

    private static void looks(World w, Den d, Place p, int from, int i) {
        if (off(d, p)) return;
        if (i == p.spots.size() || p.spots.get(i)[3] != p.spots.get(from)[3]) {
            if (p.pick.ground != 0)
                p.spots
                        .subList(from, i)
                        .sort(
                                Comparator.comparingDouble(
                                        v -> v[2] < -1e8 ? 1e9 : -p.pick.ground * v[2]));
            tries(w, d, p, from);
            return;
        }
        double[] v = p.spots.get(i);
        int x = (int) v[0], z = (int) v[1];
        SleepingTitanManager.loaded(
                w,
                new int[] {x, 0, z},
                new int[] {x, 319, z},
                () -> {
                    double[] c = new double[2];
                    new SkyAtmosphereAdapter(w).column(x, z, 319, 1, c);
                    v[2] = Double.isNaN(c[0]) ? -1e9 : c[0];
                    looks(w, d, p, from, i + 1);
                });
    }

    private static void tries(World w, Den d, Place p, int i) {
        if (off(d, p)) return;
        Rules r = rules;
        if (i >= p.spots.size()) {
            if (p.soon != null) {
                later(d, p, p.soon);
                return;
            }
            boolean open = false;
            for (double[] v : p.spots) open |= v[4] == 0;
            if (p.size + 1 < p.classes.size() && open) {
                p.size++;
                say(p, "no room for a bigger one (" + p.why + "), so a smaller one");
                tries(w, d, p, 0);
                return;
            }
            say(p, "nobody comes here, for good: " + p.why);
            use(w, d, p, "refused", null, p.why);
            return;
        }
        double[] v = p.spots.get(i);
        if (v[3] == 1 && Double.isNaN(v[2]) && (i == 0 || p.spots.get(i - 1)[3] == 0)) {
            if (i > 0) say(p, "nothing near it will do, so it looks farther off in its square");
            v[2] = -1e9;
            looks(w, d, p, i, i);
            return;
        }
        if (v[4] == 1) {
            tries(w, d, p, i + 1);
            return;
        }
        d.since = System.nanoTime();
        Consumer<String> next =
                why -> {
                    if (off(d, p)) return;
                    p.why = why;
                    if (why.startsWith("built")) v[4] = 1;
                    if (why.contains("not loaded") || why.startsWith("somebody")) p.soon = why;
                    say(p, String.format("not at %.0f %.0f: %s", v[0], v[1], why));
                    TitanEngine.later(w, 1, () -> tries(w, d, p, i + 1));
                };
        if (!(v[2] > -1e8)) {
            next.accept("no ground");
            return;
        }
        double s = p.scale(r);
        int x = (int) v[0], y = (int) v[2], z = (int) v[1];
        if (p.put == null && (p.lies() || p.pick.kind.underground() || p.pick.kind.hides()))
            for (ActiveTitanStore.Near a : ActiveTitanStore.near(w))
                if (Math.hypot(a.at().x - x, a.at().z - z)
                        < (a.sees(x, a.at().y, z) ? r.close + r.closePer * s : 60 + 60 * s)) {
                    next.accept("somebody would see it come");
                    return;
                }
        BaseProtectionRules.Base home =
                PlayerClaimTracker.lives(
                        w,
                        x,
                        z,
                        BaseProtectionRules.berth(p.pick.kind, s)
                                + (p.pick.kind.winds() || p.lies() ? 60 : 25) * s);
        if (home != null) {
            next.accept(
                    String.format(
                            "built: somebody lives there, %.0f blocks off (%s)",
                            home.far(x, z), home));
            return;
        }
        if (p.pick.kind.swims()) {
            swims(w, d, p, x, y, z, s, next);
            return;
        }
        if (p.pick.kind.sands()) {
            sands(w, d, p, x, y, z, s, next);
            return;
        }
        if (p.pick.kind.winds()) {
            winds(w, d, p, x, y, z, s, next);
            return;
        }
        boolean digs = p.pick.kind.underground();
        int[] hill = HillFormation.reach(s);
        int
                far =
                        (int)
                                ((p.lies()
                                                ? Math.max(hill[0], Math.max(hill[1], hill[2]))
                                                : digs
                                                        ? TitanLairBuilder.reach(s) - r.margin
                                                        : 30 * s)
                                        + r.margin),
                up = 60,
                down = 24,
                low = 40;
        for (int a = x - far >> 5; a <= x + far >> 5; a++)
            for (int b = z - far >> 5; b <= z + far >> 5; b++)
                if (built(w, d, a, b)) {
                    next.accept(
                            "built: somebody has put blocks down near "
                                    + (a * 32 + 16)
                                    + " "
                                    + (b * 32 + 16));
                    return;
                }
        String other = SleepingTitanManager.lies(w, x, z, far);
        if (other != null) {
            next.accept("built: " + other + " lies there already");
            return;
        }
        SleepingTitanManager.loaded(
                w,
                new int[] {x - far, y - low, z - far},
                new int[] {x + far, Math.min(319, y + up), z + far},
                () -> {
                    int[] n = new int[4];
                    String[] what = {null, null};
                    Map<Integer, Integer> made = new HashMap<>();
                    for (int b = z - far; b <= z + far; b += 2) {
                        int row = b;
                        TitanEngine.later(
                                w,
                                SleepingTitanManager.cost(
                                        far * (up + down), SleepingTitanManager.readsPerTick),
                                () -> {
                                    if (off(d, p)) return;
                                    SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
                                    for (int a = x - far; a <= x + far; a += 2)
                                        column(
                                                w,
                                                eye,
                                                a,
                                                row,
                                                Math.min(319, y + up),
                                                y - low,
                                                down,
                                                r,
                                                made,
                                                n,
                                                what);
                                });
                    }
                    TitanEngine.later(
                            w,
                            1,
                            () -> {
                                if (off(d, p)) return;
                                if (n[3] > 0.02 * n[0]) next.accept("the ground is not loaded");
                                else if (what[1] != null) next.accept("built: this is " + what[1]);
                                else if (n[1] > 8 * r.builtMost)
                                    next.accept("built: blocks somebody has made, like " + what[0]);
                                else if (p.lies() && n[2] > 0.03 * n[0])
                                    next.accept(
                                            "wet: "
                                                    + 100 * n[2] / n[0]
                                                    + "% of it lies under water or worse");
                                else if (p.lies()) lies(w, d, p, x, y, z, s, next);
                                else if (digs)
                                    TitanLairBuilder.dig(
                                            w,
                                            p.pick.skin,
                                            p.seed,
                                            s,
                                            x,
                                            y,
                                            z,
                                            next,
                                            l -> {
                                                String name =
                                                        p.pick.kind.id() + (++TitanSpawner.count);
                                                TitanLairBuilder.settle(
                                                        w,
                                                        l,
                                                        p.pick.kind,
                                                        p.pick.skin,
                                                        p.seed,
                                                        s,
                                                        p.cls(),
                                                        name,
                                                        p.id);
                                                say(
                                                        p,
                                                        name
                                                                + " lives in a lair of its own"
                                                                + " under "
                                                                + x
                                                                + " "
                                                                + z
                                                                + ", the way in is at "
                                                                + TitanEngine.formatVector(
                                                                        l.mouth));
                                                if (d.used(p) == null || p.put != null)
                                                    use(
                                                            w,
                                                            d,
                                                            p,
                                                            "there",
                                                            name,
                                                            null,
                                                            x,
                                                            (int) l.middle.y,
                                                            z);
                                            });
                                else if (p.pick.kind.hides()) roams(w, d, p, x, y, z, s, false);
                                else roams(w, d, p, x, y + 70 * s, z, s, true);
                            });
                });
    }

    private static void column(
            World w,
            SleepingTitanManager.Eye eye,
            int x,
            int z,
            int from,
            int to,
            int down,
            Rules r,
            Map<Integer, Integer> made,
            int[] n,
            String[] what) {
        n[0]++;
        int left = Integer.MAX_VALUE;
        for (int y = from; y >= to && left > 0; y--) {
            if (!eye.at(x, y, z)) {
                n[3]++;
                return;
            }
            if (eye.blocks.isSolidAir()) {
                if (left < Integer.MAX_VALUE) left -= (y & 31) + 1;
                y &= ~31;
                continue;
            }
            int id = eye.blocks.get(x, y, z);
            if (left < Integer.MAX_VALUE) left--;
            if (id <= 0) continue;
            String name = TitanEngine.blockName(id);
            if (eye.extra(x, y, z) && placed(eye, x, y, z)) {
                n[1] += 8000;
                what[0] = name + " at " + x + " " + y + " " + z;
            } else {
                int by =
                        made.computeIfAbsent(
                                id,
                                k ->
                                        name.startsWith("Plant_") || r.natural.contains(name)
                                                ? 0
                                                : r.built.matcher(name).find()
                                                        ? 8
                                                        : r.maybe.matcher(name).find() ? 1 : 0);
                if (by > 0) {
                    n[1] += by;
                    if (by > 1 || what[0] == null) what[0] = name + " at " + x + " " + y + " " + z;
                }
            }
            if (left < Integer.MAX_VALUE
                    || !TitanEngine.isSolid(id)
                    || name.startsWith("Wood_")
                    || name.startsWith("Plant_")) continue;
            left = down;
            if (eye.at(x, y + 1, z)) {
                FluidSection f =
                        eye.ref.getStore().getComponent(eye.ref, FluidSection.getComponentType());
                if (f != null && f.getFluidId(x, y + 1, z) > 0) n[2]++;
            }
            if (!eye.at(x, y, z)) return;
            if (n[0] % 64 == 1 && what[1] == null) {
                EnvironmentSection env =
                        eye.ref
                                .getStore()
                                .getComponent(eye.ref, EnvironmentSection.getComponentType());
                Environment e =
                        env == null ? null : Environment.getAssetMap().getAsset(env.get(x, y, z));
                if (e != null && e.getId() != null && r.never.matcher(e.getId()).find())
                    what[1] = e.getId() + " at " + x + " " + z;
            }
        }
    }

    public static boolean placed(SleepingTitanManager.Eye eye, int x, int y, int z) {
        int i = ChunkUtil.indexBlock(x, y, z);
        Ref<ChunkStore> b = eye.extras.getBlockReference(i);
        if (b != null && b.isValid())
            return b.getStore().getComponent(b, PlacedByInteractionComponent.getComponentType())
                    != null;
        Holder<ChunkStore> h = eye.extras.getBlockHolder(i);
        return h != null && h.getComponent(PlacedByInteractionComponent.getComponentType()) != null;
    }

    private static void lies(
            World w, Den d, Place p, int x, int y, int z, double s, Consumer<String> next) {
        String name = p.pick.kind.id() + (++TitanSpawner.count), cls = p.cls();
        boolean[] done = {false};
        SleepingTitanManager.layNatural(
                w,
                p.pick.kind,
                p.pick.skin,
                p.seed,
                s,
                cls,
                name,
                (int) (p.seed % 4),
                x,
                y,
                z,
                p.id,
                m -> {
                    if (done[0]) return;
                    if (m.startsWith("refused") || m.startsWith("failed")) {
                        done[0] = true;
                        next.accept(m.replaceFirst("^refused: ", ""));
                    } else if (m.startsWith("asleep")) {
                        done[0] = true;
                        say(
                                p,
                                name
                                        + " sleeps invisibly in the terrain at "
                                        + x
                                        + " "
                                        + y
                                        + " "
                                        + z);
                        if (d.used(p) == null || p.put != null)
                            use(w, d, p, "there", name, null, x, y, z);
                    }
                });
    }

    private static void sands(
            World w, Den d, Place p, int x, int y, int z, double s, Consumer<String> next) {
        int far = (int) (260 * s), wide = (int) (320 * s);
        for (int a = x - wide >> 5; a <= x + wide >> 5; a++)
            for (int b = z - wide >> 5; b <= z + wide >> 5; b++)
                if (built(w, d, a, b)) {
                    next.accept(
                            "built: somebody has put blocks down near "
                                    + (a * 32 + 16)
                                    + " "
                                    + (b * 32 + 16));
                    return;
                }
        String other = SleepingTitanManager.lies(w, x, z, far);
        if (other != null) {
            next.accept("built: " + other + " lies there already");
            return;
        }
        SleepingTitanManager.loaded(
                w,
                new int[] {x - far, Math.max(0, y - 100), z - far},
                new int[] {x + far, Math.min(319, y + 60), z + far},
                () -> {
                    if (off(d, p)) return;
                    boolean ice = p.pick.kind.ices();
                    String what = ice ? "ice" : "sand";
                    DesertDunesAdapter dunes = new DesertDunesAdapter(w, ice);
                    double need = SwimmerBody.number(p.pick.kind.id(), "needs", 70) * s,
                            least = 1e9,
                            low = 1e9;
                    for (int j = 0; j < 25; j++) {
                        double b = j * Math.PI / 6, o = j == 24 ? 0 : j < 12 ? far : 0.5 * far;
                        int a = (int) (x + Math.sin(b) * o), c = (int) (z + Math.cos(b) * o);
                        double top = dunes.surface(a, c, y),
                                f = Double.isNaN(top) ? top : dunes.floor(a, c, y);
                        if (Double.isNaN(top)) {
                            next.accept("no " + what + " at " + a + " " + c);
                            return;
                        }
                        least = Math.min(least, top - f);
                        low = Math.min(low, top);
                    }
                    if (least < need) {
                        next.accept(
                                String.format(
                                        "the %s is %.0f deep over the caves and it needs %.0f",
                                        what, least, need));
                        return;
                    }
                    roams(w, d, p, x, low - need + 4 * s, z, s, false);
                });
    }

    private static void swims(
            World w, Den d, Place p, int x, int y, int z, double s, Consumer<String> next) {
        boolean isle = p.pick.kind.floats();
        int far = (int) ((isle ? 60 : 34) * s), wide = isle ? 320 : 0;
        for (int a = x - wide >> 5; wide > 0 && a <= x + wide >> 5; a++)
            for (int b = z - wide >> 5; b <= z + wide >> 5; b++)
                if (built(w, d, a, b)) {
                    next.accept(
                            "built: somebody has put blocks down near "
                                    + (a * 32 + 16)
                                    + " "
                                    + (b * 32 + 16));
                    return;
                }
        String other = isle ? SleepingTitanManager.lies(w, x, z, far) : null;
        if (other != null) {
            next.accept("built: " + other + " lies there already");
            return;
        }
        SleepingTitanManager.loaded(
                w,
                new int[] {x - far, Math.max(0, y - 30), z - far},
                new int[] {x + far, Math.min(319, y + 100), z + far},
                () -> {
                    if (off(d, p)) return;
                    double
                            need =
                                    isle
                                            ? (p.pick.kind == TitanSpecies.KRAKEN ? 36 : 28) * s
                                            : 22 * s + 6,
                            least = 1e9,
                            high = -1e9;
                    for (int j = 0; j < 17; j++) {
                        double b = j * Math.PI / 4, o = j == 16 ? 0 : j < 8 ? far : 0.5 * far;
                        int a = (int) (x + Math.sin(b) * o), c = (int) (z + Math.cos(b) * o);
                        double f = OceanWaterAdapter.floor(w, a, c, y + 2),
                                top =
                                        Double.isNaN(f)
                                                ? f
                                                : OceanWaterAdapter.surface(w, a, c, (int) f + 1);
                        if (Double.isNaN(f)) {
                            next.accept("the water is not loaded");
                            return;
                        }
                        if (Double.isNaN(top)) {
                            next.accept("no water at " + a + " " + c);
                            return;
                        }
                        least = Math.min(least, top - f);
                        high = Math.max(high, f);
                    }
                    if (least < need) {
                        next.accept(
                                String.format(
                                        "the water is %.0f deep and it needs %.0f", least, need));
                        return;
                    }
                    double up = high + 4 * s;
                    if (!isle) {
                        roams(w, d, p, x, up, z, s, false);
                        return;
                    }
                    Rules r = rules;
                    int[] n = new int[4];
                    String[] what = {null, null};
                    Map<Integer, Integer> made = new HashMap<>();
                    for (int b = z - far; b <= z + far; b += 3) {
                        int row = b;
                        TitanEngine.later(
                                w,
                                SleepingTitanManager.cost(
                                        2 * far / 3 * 120, SleepingTitanManager.readsPerTick),
                                "looking at the sea",
                                () -> {
                                    if (off(d, p)) return;
                                    SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
                                    for (int a = x - far; a <= x + far; a += 3)
                                        column(
                                                w,
                                                eye,
                                                a,
                                                row,
                                                Math.min(319, y + 100),
                                                Math.max(1, y - 30),
                                                2,
                                                r,
                                                made,
                                                n,
                                                what);
                                });
                    }
                    TitanEngine.later(
                            w,
                            1,
                            () -> {
                                if (off(d, p)) return;
                                if (n[3] > 0.02 * n[0]) next.accept("the water is not loaded");
                                else if (what[1] != null) next.accept("built: this is " + what[1]);
                                else if (n[1] > 8 * r.builtMost)
                                    next.accept("built: blocks somebody has made, like " + what[0]);
                                else if (n[2] < 0.98 * n[0]) next.accept("not all of it is water");
                                else roams(w, d, p, x, up, z, s, false);
                            });
                });
    }

    private static void winds(
            World w, Den d, Place p, int x, int y, int z, double s, Consumer<String> next) {
        CompletableFuture.supplyAsync(() ->
                        (SerpentineShape) p.pick.kind.grow().of(p.pick.skin, p.seed, s, p.cls()))
                .whenCompleteAsync(
                        SafeExecutor.done((g, err) -> {
                            if (off(d, p)) return;
                            if (err != null) {
                                next.accept("it could not be worked out: " + err);
                                return;
                            }
                            Rules r = rules;
                            double half = 0.5 * g.longest();
                            boolean deep = p.pick.kind.deep();
                            int far = (int) (1.1 * half + 30 * s),
                                    wide = (int) (14 * s + (deep ? 2 : 0.5) * r.margin);
                            SleepingTitanManager.loaded(
                                    w,
                                    new int[] {x - far, Math.max(0, y - 60), z - far},
                                    new int[] {x + far, Math.min(319, y + 110), z + far},
                                    () -> {
                                        if (off(d, p)) return;
                                        KinematicRig.Ground land =
                                                TitanEngine.land(w, 26 * s + 4, 26 * s + 8);
                                        SkyAtmosphereAdapter air = new SkyAtmosphereAdapter(w);
                                        double[] best = null;
                                        double least = 1e9, yaw = 0;
                                        String why = "no ground to lie on";
                                        for (int i = 0; i < 12; i++) {
                                            double a = (p.seed % 100) / 100.0 + i * Math.PI / 6,
                                                    nx = x + Math.sin(a) * half,
                                                    nz = z + Math.cos(a) * half;
                                            double[] c = new double[2];
                                            air.column(
                                                    (int) Math.floor(nx),
                                                    (int) Math.floor(nz),
                                                    Math.min(319, y + 110),
                                                    Math.max(1, y - 60),
                                                    c);
                                            if (Double.isNaN(c[0])) continue;
                                            double[] l = SerpentBody.laid(g, nx, nz, a, c[0], land);
                                            String no = lie(w, d, l, g, s, wide, r);
                                            double steep = steep(l, g);
                                            if (no == null && steep > (deep ? 1.6 : 0.75))
                                                no =
                                                        String.format(
                                                                "too steep for its length, %.2f",
                                                                steep);
                                            if (no != null) {
                                                why = no;
                                                continue;
                                            }
                                            if (steep < least) {
                                                least = steep;
                                                best = l;
                                                yaw = a;
                                            }
                                        }
                                        if (best == null) {
                                            next.accept(why);
                                            return;
                                        }
                                        double[] lies = best;
                                        double face = yaw;
                                        int[] n = new int[4];
                                        String[] what = {null, null};
                                        Map<Integer, Integer> made = new HashMap<>();
                                        TreeSet<Long> seen = new TreeSet<>();
                                        for (int i = 0; i < lies.length / 3; i++) {
                                            int jx = (int) Math.floor(lies[3 * i]),
                                                    jy =
                                                            (int)
                                                                    Math.floor(
                                                                            lies[3 * i + 1]
                                                                                    - g.spine()[i]
                                                                                            .y()),
                                                    jz = (int) Math.floor(lies[3 * i + 2]);
                                            TitanEngine.later(
                                                    w,
                                                    SleepingTitanManager.cost(
                                                            wide * wide * 60,
                                                            SleepingTitanManager.readsPerTick),
                                                    () -> {
                                                        if (off(d, p)) return;
                                                        SleepingTitanManager.Eye eye =
                                                                new SleepingTitanManager.Eye(w);
                                                        for (int a = jx - wide & ~1;
                                                                a <= jx + wide;
                                                                a += 2)
                                                            for (int b = jz - wide & ~1;
                                                                    b <= jz + wide;
                                                                    b += 2)
                                                                if (seen.add(key(a, b)))
                                                                    column(
                                                                            w,
                                                                            eye,
                                                                            a,
                                                                            b,
                                                                            Math.min(319, jy + 45),
                                                                            Math.max(1, jy - 30),
                                                                            24,
                                                                            r,
                                                                            made,
                                                                            n,
                                                                            what);
                                                    });
                                        }
                                        TitanEngine.later(
                                                w,
                                                1,
                                                () -> {
                                                    if (off(d, p)) return;
                                                    if (n[3] > 0.02 * n[0]) {
                                                        next.accept("the ground is not loaded");
                                                        return;
                                                    }
                                                    if (what[1] != null) {
                                                        next.accept("built: this is " + what[1]);
                                                        return;
                                                    }
                                                    if (n[1] > 8 * r.builtMost) {
                                                        next.accept(
                                                                "built: blocks somebody has made,"
                                                                        + " like "
                                                                        + what[0]);
                                                        return;
                                                    }
                                                    if (n[2] > (deep ? 0 : 0.03 * n[0])) {
                                                        next.accept(
                                                                "wet: "
                                                                        + 100 * n[2] / n[0]
                                                                        + "% of it lies under water"
                                                                        + " or worse");
                                                        return;
                                                    }
                                                    String no = lie(w, d, lies, g, s, wide, r);
                                                    if (no != null) {
                                                        next.accept(no);
                                                        return;
                                                    }
                                                    String name =
                                                            p.pick.kind.id()
                                                                    + (++TitanSpawner.count);
                                                    SleepingTitanManager.layNatural(
                                                            w,
                                                            p.pick.kind,
                                                            p.pick.skin,
                                                            p.seed,
                                                            s,
                                                            p.cls(),
                                                            name,
                                                            (int) (p.seed % 4),
                                                            x,
                                                            y,
                                                            z,
                                                            p.id,
                                                            m -> {
                                                                if (m.startsWith("refused")
                                                                        || m.startsWith("failed")) {
                                                                    next.accept(
                                                                            m.replaceFirst(
                                                                                    "^refused: ",
                                                                                    ""));
                                                                    return;
                                                                }
                                                                say(
                                                                        p,
                                                                        name
                                                                                + " sleeps"
                                                                                + " invisibly in"
                                                                                + " the terrain at "
                                                                                + x
                                                                                + " "
                                                                                + y
                                                                                + " "
                                                                                + z);
                                                                if (d.used(p) == null
                                                                        || p.put != null)
                                                                    use(
                                                                            w, d, p, "there", name,
                                                                            null, x, y, z);
                                                            });
                                                });
                                    });
                        }),
                        w);
    }

    static double steep(double[] lies, SerpentineShape g) {
        double most = 0, lo = 1e9, hi = -1e9, last = 0;
        for (int i = 0; i < lies.length / 3; i++) {
            double y = lies[3 * i + 1] - g.spine()[i].y();
            lo = Math.min(lo, y);
            hi = Math.max(hi, y);
            if (i > 0)
                most =
                        Math.max(
                                most,
                                Math.abs(y - last)
                                        / Math.max(
                                                1,
                                                Math.hypot(
                                                        lies[3 * i] - lies[3 * i - 3],
                                                        lies[3 * i + 2] - lies[3 * i - 1])));
            last = y;
        }
        return Math.max(0.8 * most, 1.6 * (hi - lo) / g.longest());
    }

    @Nullable
    private static String lie(
            World w, Den d, double[] lies, SerpentineShape g, double s, int wide, Rules r) {
        List<ActiveTitanStore.Near> near = ActiveTitanStore.near(w);
        for (int i = 0; i < lies.length / 3; i++) {
            double x = lies[3 * i], z = lies[3 * i + 2];
            for (int a = (int) x - wide >> 5; a <= (int) x + wide >> 5; a++)
                for (int b = (int) z - wide >> 5; b <= (int) z + wide >> 5; b++)
                    if (built(w, d, a, b))
                        return "built: somebody has put blocks down near "
                                + (a * 32 + 16)
                                + " "
                                + (b * 32 + 16);
            String other = SleepingTitanManager.lies(w, x, z, wide);
            if (other != null) return "built: " + other + " lies there already";
            for (double[] v : d.spawns)
                if (Math.hypot(v[0] - x, v[1] - z) < r.fromSpawn + (g.kind.deep() ? 260 * s : 0))
                    return "too near to where players start";
            for (ActiveTitanStore.Near a : near)
                if (Math.hypot(a.at().x - x, a.at().z - z)
                        < (a.sees(x, a.at().y, z) ? r.close + r.closePer * s : 60 + 60 * s))
                    return "somebody would see it come";
        }
        return null;
    }

    private static void roams(
            World w, Den d, Place p, int x, double y, int z, double s, boolean aloft) {
        String name = p.pick.kind.id() + (++TitanSpawner.count);
        double yaw = (p.seed % 4) * (Math.PI / 2.0);
        ActiveTitanStore.adopt(
                w,
                name,
                p.pick.kind,
                p.pick.skin,
                p.seed,
                s,
                p.cls(),
                p.id,
                new Vector3d(x + 0.5, y, z + 0.5),
                yaw,
                aloft);
        say(
                p,
                name
                        + String.format(
                                " sleeps as a biome landmark at %d %.0f %d, scale %.2f",
                                x, y, z, s));
        use(w, d, p, "there", name, null, x, (int) Math.floor(y), z);
    }

    public static void gone(World w, @Nullable String id, String state) {
        if (id == null) return;
        Den d = den(w);
        for (Used u : d.file.used)
            if (id.equals(u.id) && !"killed".equals(u.state)) {
                u.state = state;
                TitanEngine.log(
                        "wild "
                                + id
                                + ": "
                                + u.name
                                + " was "
                                + state
                                + "; nobody comes back there");
                save(w, d);
            }
    }

    static boolean built(World w, double x, double z, double near) {
        Den d = den(w);
        for (int a = (int) Math.floor(x - near) >> 5; a <= (int) Math.floor(x + near) >> 5; a++)
            for (int b = (int) Math.floor(z - near) >> 5; b <= (int) Math.floor(z + near) >> 5; b++)
                if (built(w, d, a, b)) return true;
        return false;
    }

    public static void command(World w, Vector3d at, String arg, Consumer<String> reply) {
        Den d = den(w);
        Rules r = rules;
        switch (arg) {
            case "on", "off" -> {
                d.file.off = arg.equals("off");
                if (d.file.off) d.now = null;
                save(w, d);
                reply.accept(
                        "wild Titans are "
                                + arg
                                + " in this world"
                                + (arg.equals("off") ? "; those that are here stay" : "")
                                + (r.on ? "" : "; but spawn.json has them off everywhere"));
            }
            case "reload" -> {
                String m = reload();
                TitanEngine.log("wild: " + m);
                reply.accept(m);
            }
            case "again", "again all" -> {
                boolean all = arg.endsWith("all");
                int n = d.file.used.size();
                d.file.used.removeIf(u ->
                        (u.name == null
                                        || !SleepingTitanManager.sleeps(w, u.name)
                                                && !ActiveTitanStore.has(w, u.name))
                                && (all || !"killed".equals(u.state)));
                d.plans.clear();
                d.asked.clear();
                d.now = null;
                d.wait = 0;
                save(w, d);
                reply.accept(
                        (n - d.file.used.size())
                                + " used place(s) are free again, "
                                + d.file.used.size()
                                + " stay"
                                + "; where somebody has built stays known");
            }
            case "built", "built on", "built off", "built now" ->
                    PlayerClaimTracker.command(
                            w,
                            at,
                            arg.substring(5).strip(),
                            m -> {
                                TitanEngine.log("built: " + m);
                                reply.accept(m);
                            });
            case "", "list" -> {
                if (!land(w, d)) {
                    reply.accept(
                            "no Titan belongs to the land of this world, or it is not known yet");
                    return;
                }
                int cx = (int) Math.floor(at.x / r.spacing),
                        cz = (int) Math.floor(at.z / r.spacing),
                        x = (int) at.x,
                        z = (int) at.z;
                Land land = d.land;
                CompletableFuture.supplyAsync(
                                () -> {
                                    String t = land.text(x, z);
                                    return t + (r.of(t) == null ? " (no Titan belongs here)" : "");
                                })
                        .whenCompleteAsync(
                                SafeExecutor.done((t, err) -> {
                                    String m =
                                            "you stand in "
                                                    + (err == null ? t : err.toString())
                                                    + (r.on && !d.file.off
                                                            ? ""
                                                            : "; wild Titans are OFF")
                                                    + (d.now == null
                                                            ? ""
                                                            : "; busy at "
                                                                    + d.now.x
                                                                    + " "
                                                                    + d.now.z);
                                    TitanEngine.log("wild list " + m);
                                    reply.accept(m);
                                }),
                                w);
                int[] left = {49};
                for (int a = cx - 3; a <= cx + 3; a++)
                    for (int b = cz - 3; b <= cz + 3; b++)
                        ask(
                                w,
                                d,
                                a,
                                b,
                                () -> {
                                    if (--left[0] == 0) list(d, at, reply);
                                });
            }
            default -> {
                String[] a = arg.split("\\s+");
                if (a[0].equals("put") && a.length >= 2) {
                    put(
                            w,
                            d,
                            at,
                            a[1].toLowerCase(Locale.ROOT),
                            a.length > 2 ? a[2].toLowerCase(Locale.ROOT) : null,
                            reply);
                    return;
                }
                reply.accept(
                        "/titan wild [list | on | off | again | again all | built [on | off | now]"
                                + " | reload | put <kind> [skin]]");
            }
        }
    }

    private static void put(
            World w,
            Den d,
            Vector3d at,
            String kind,
            @Nullable String skin,
            Consumer<String> reply) {
        if (kind.equals("cave")) {
            CaveLife.put(w, at, skin, reply);
            return;
        }
        TitanSpecies k = TitanSpecies.of(kind);
        TitanSkin want = skin == null ? null : TitanSkin.find(skin);
        if (k == null) {
            reply.accept("no kind " + kind);
            return;
        }
        if (skin != null && want == null) {
            reply.accept("no skin " + skin);
            return;
        }
        if (!land(w, d)) {
            reply.accept("no Titan belongs to the land of this world, or it is not known yet");
            return;
        }
        Rules r = rules;
        Land land = d.land;
        List<double[]> spawns = d.spawns;
        long seed = w.getWorldConfig().getSeed();
        reply.accept(
                "looking for land for a "
                        + kind
                        + (skin == null ? "" : " " + skin)
                        + " within 3000 blocks");
        TitanEngine.log(
                "wild put "
                        + kind
                        + (skin == null ? "" : " " + skin)
                        + ": looking from "
                        + TitanEngine.formatVector(at));
        List<String> why = java.util.Collections.synchronizedList(new ArrayList<>());
        CompletableFuture.supplyAsync(() ->
                        finds(
                                r,
                                land,
                                seed,
                                spawns,
                                k,
                                want,
                                (int) Math.floor(at.x),
                                (int) Math.floor(at.z),
                                why))
                .whenCompleteAsync(
                        SafeExecutor.done((l, err) -> {
                            for (String y : why)
                                TitanEngine.log("wild put " + kind + ": passed over " + y);
                            if (err != null || l.isEmpty()) {
                                String m =
                                        "wild put "
                                                + kind
                                                + ": "
                                                + (err != null
                                                        ? "failed: " + err
                                                        : "no land for one within 3000 blocks")
                                                + (why.isEmpty()
                                                        ? ""
                                                        : "; nearest passed over: " + why.get(0));
                                TitanEngine.log(m);
                                reply.accept(m.substring(9));
                                return;
                            }
                            for (Place p : l) {
                                p.put = reply;
                                p.rest = l;
                            }
                            go(w, d, l.get(0));
                        }),
                        w);
    }

    private static void go(World w, Den d, Place p) {
        d.now = p;
        d.since = System.nanoTime();
        d.gen = SleepingTitanManager.generation;
        p.size = 0;
        p.why = "";
        p.soon = null;
        p.tries = 0;
        for (double[] v : p.spots) {
            v[2] = Double.NaN;
            v[4] = 0;
        }
        String m =
                String.format(
                        "wild put %s: trying %d %d (%s), %s %s, %d spots",
                        p.pick.kind.id(),
                        p.x,
                        p.z,
                        p.text,
                        p.pick.skin.id,
                        p.cls(),
                        p.spots.size());
        TitanEngine.log(m);
        p.put.accept(m.substring(9));
        looks(w, d, p, 0, 0);
    }

    private static World putWorld(Den d) {
        for (var e : dens.entrySet()) if (e.getValue() == d) return e.getKey();
        return null;
    }

    private static void putNext(Den d, Place p) {
        int i = p.rest.indexOf(p);
        World w = putWorld(d);
        if (w == null) return;
        if (i < 0 || i + 1 >= p.rest.size()) {
            TitanEngine.log(
                    "wild put " + p.pick.kind.id() + ": none of the places near would take it");
            p.put.accept("put " + p.pick.kind.id() + ": none of the places near would take it");
            return;
        }
        Place n = p.rest.get(i + 1);
        TitanEngine.later(w, 1, () -> go(w, d, n));
    }

    private static void list(Den d, Vector3d at, Consumer<String> reply) {
        List<Place> l = new ArrayList<>();
        for (Place p : d.plans.values()) if (p != null) l.add(p);
        l.sort(Comparator.comparingDouble(p -> Math.hypot(p.x - at.x, p.z - at.z)));
        reply.accept(l.size() + " place(s) in the squares around you, the nearest:");
        for (Place p : l.subList(0, Math.min(10, l.size()))) {
            Used u = d.used(p);
            String m =
                    String.format(
                            "%.0f blocks: %d %d, %s %s %s, seed %d, %s",
                            Math.hypot(p.x - at.x, p.z - at.z),
                            p.x,
                            p.z,
                            u == null ? p.cls() : u.cls,
                            p.pick.skin.id,
                            p.pick.kind.id(),
                            p.seed,
                            u == null
                                    ? p == d.now
                                            ? "being looked at"
                                            : p.again > SleepingTitanManager.clock
                                                    ? "put off: " + p.why
                                                    : "nobody has been there yet"
                                    : u.state
                                            + (u.name == null ? "" : " " + u.name)
                                            + (u.at == null ? "" : " at " + Arrays.toString(u.at))
                                            + (u.why == null ? "" : ": " + u.why));
            TitanEngine.log("wild list " + m);
            reply.accept(m);
        }
    }
}
