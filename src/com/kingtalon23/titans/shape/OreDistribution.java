package com.kingtalon23.titans.shape;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

public final class OreDistribution {
    private static JsonObject table;

    public static synchronized JsonObject table() {
        if (table == null)
            try (InputStream in =
                    OreDistribution.class.getResourceAsStream("/titans/treasure.json")) {
                table =
                        JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                                .getAsJsonObject();
            } catch (Exception e) {
                TitanEngine.log("treasure.json failed to load, no ore in any Titan: " + e);
                table = new JsonObject();
            }
        return table;
    }

    private static final Map<Integer, String> kinds = new ConcurrentHashMap<>();

    static String kind(String block) {
        if (block.startsWith("Rock_Gem_")) return block.substring(9) + " gem";
        if (!block.startsWith("Ore_")) return "";
        int to = block.indexOf('_', 4);
        return to < 0 ? "" : block.substring(4, to);
    }

    static String kind(int id) {
        return id <= 0
                ? ""
                : kinds.computeIfAbsent(
                        id,
                        i -> {
                            String n = TitanEngine.blockName(i);
                            return n == null ? "" : kind(n);
                        });
    }

    public static boolean is(int id) {
        return !kind(id).isEmpty();
    }

    public static String left(TitanPart p) {
        Map<String, Integer> n = new TreeMap<>();
        for (TitanPart.Cell c : p.blocks) {
            String k = kind(p.blockAt(c.x(), c.y(), c.z()));
            if (!k.isEmpty()) n.merge(k, 1, Integer::sum);
        }
        return line(n);
    }

    static String line(Map<String, Integer> n) {
        StringBuilder s = new StringBuilder();
        n.forEach((k, v) -> s.append(s.isEmpty() ? "" : ", ").append(k).append(' ').append(v));
        return s.toString();
    }

    private static final int[][] N6 = {
        {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}
    };

    private final TitanShape g;
    private final Random r;
    private final Map<Long, TitanShape.Part> body = new HashMap<>();
    private final Set<Long> keep = new HashSet<>();
    private final Map<String, Map<String, Integer>> put = new LinkedHashMap<>();
    private int veins;

    private OreDistribution(TitanShape g) {
        this.g = g;
        r = new Random(g.seed * 0x2545F4914F6CDD1DL + 4211);
        for (TitanShape.Part q : g.parts) {
            for (Map.Entry<Long, Byte> e : q.vox.entrySet())
                if (e.getValue() != TitanShape.COVER && e.getValue() != TitanShape.VINE)
                    body.put(e.getKey(), q);
            for (Set<Long> s : List.of(q.neck, q.ball))
                for (long k : s)
                    for (int i = 0; i < 27; i++)
                        keep.add(
                                TitanShape.key(
                                        TitanShape.kx(k) + i % 3 - 1,
                                        TitanShape.ky(k) + i / 3 % 3 - 1,
                                        TitanShape.kz(k) + i / 9 - 1));
        }
        for (long k : g.clear)
            keep.add(TitanShape.key(TitanShape.kx(k), TitanShape.ky(k) - 1, TitanShape.kz(k)));
    }

    static String lay(TitanShape g) {
        JsonObject t = table(),
                all = t.getAsJsonObject("classes"),
                zones = t.getAsJsonObject("zones");
        if (all == null || zones == null || !all.has(g.cls) || !zones.has(g.zone))
            return "none (class " + g.cls + ", zone " + g.zone + ")";
        return new OreDistribution(g)
                .run(all.getAsJsonObject(g.cls), zones.getAsJsonObject(g.zone));
    }

    private String run(JsonObject many, JsonObject zone) {
        JsonObject under = table().getAsJsonObject("underground"),
                spots = table().getAsJsonObject("spots");
        double times = g.underground ? under.get("times").getAsDouble() : 1, sum = 0;
        Map<String, List<List<TitanShape.Part>>> where = new LinkedHashMap<>();
        for (TitanShape.Part q : g.parts)
            if (q.holds != null) {
                List<List<TitanShape.Part>> l =
                        where.computeIfAbsent(q.holds, k -> new ArrayList<>());
                List<TitanShape.Part> mine = null;
                for (List<TitanShape.Part> c : l) if (c.contains(q.parent)) mine = c;
                if (mine == null) l.add(mine = new ArrayList<>());
                mine.add(q);
            }
        Map<String, Integer> inside = new LinkedHashMap<>();
        for (String s : spots.keySet())
            if (where.containsKey(s)) sum += spots.getAsJsonObject(s).get("share").getAsDouble();
        for (String s : spots.keySet())
            if (where.containsKey(s)) {
                JsonObject o = spots.getAsJsonObject(s);
                double n =
                        many.get("ore").getAsDouble() * times * o.get("share").getAsDouble() / sum;
                List<List<TitanShape.Part>> limbs = where.get(s);
                boolean room = s.equals("back") && g.room != null;
                Map<String, Integer> much = new LinkedHashMap<>();
                for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("ore").entrySet())
                    much.put(
                            zone.has(e.getKey()) ? zone.get(e.getKey()).getAsString() : e.getKey(),
                            (int) Math.round(n * e.getValue().getAsDouble()));
                String main = much.keySet().iterator().next();
                for (String m : new ArrayList<>(much.keySet()))
                    if (!m.equals(main) && much.get(m) < 3)
                        much.merge(main, much.remove(m), Integer::sum);
                if (room) {
                    inside.putAll(much);
                    continue;
                }
                for (Map.Entry<String, Integer> e : much.entrySet()) {
                    String metal = e.getKey();
                    int left = e.getValue(), limb = r.nextInt(limbs.size());
                    int some = Math.max(1, (int) Math.round(left / (veinSize() * 1.0)));
                    if (some < limbs.size() && left >= 5 * limbs.size()) some = limbs.size();
                    for (int i = 0; i < some; i++) {
                        int m = left / (some - i);
                        left -=
                                m
                                        - vein(
                                                limbs.get((limb + i) % limbs.size()),
                                                metal,
                                                m,
                                                s.equals("back"));
                    }
                    for (int i = 0; i < 6 && left > 0; i++)
                        left =
                                vein(
                                        limbs.get(r.nextInt(limbs.size())),
                                        metal,
                                        left,
                                        s.equals("back"));
                }
            }
        int gems = (int) Math.round(many.get("gems").getAsDouble() * times);
        List<TitanShape.Part> head =
                where.containsKey("head")
                        ? where.get("head").get(0)
                        : where.containsKey("back") ? where.get("back").get(0) : g.parts;
        String gem = "Rock_Gem_" + (g.underground ? under : zone).get("gem").getAsString();
        int mithril = many.get("mithril").getAsInt(), lost = 0;
        if (g.room != null) {
            inside.put("Mithril", mithril);
            inside.values().removeIf(v -> v <= 0);
            lost = chamber(inside, gem, gems);
        } else {
            gems(head, gem, gems);
            vein(List.of(g.parts.get(0)), "Mithril", mithril, false);
        }
        StringBuilder s =
                new StringBuilder(
                        "zone "
                                + g.zone
                                + (g.underground ? " underground" : "")
                                + ", "
                                + veins
                                + " veins"
                                + (lost > 0 ? ", " + lost + " blocks found no place" : ""));
        put.forEach((p, n) -> s.append(" | ").append(p).append(": ").append(line(n)));
        return s.toString();
    }

    private double veinSize() {
        return table().getAsJsonObject("vein").get("blocks").getAsDouble() * Math.max(1, g.scale);
    }

    private boolean free(long k) {
        TitanShape.Part q = body.get(k);
        if (q == null
                || keep.contains(k)
                || g.plain(q, TitanShape.kx(k), TitanShape.ky(k), TitanShape.kz(k))) return false;
        byte c = q.vox.get(k);
        return (c == TitanShape.SIDE
                        || c == TitanShape.SUB
                        || c == TitanShape.CORE
                        || c == TitanShape.ACCENT)
                && kind(q.blocks.get(k)).isEmpty();
    }

    private boolean seen(long k) {
        int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
        for (int i = 0; i < 5; i++) {
            boolean open = true;
            for (int d = 1; d <= 3 && open; d++)
                open =
                        !body.containsKey(
                                TitanShape.key(
                                        x + N6[i][0] * d, y + N6[i][1] * d, z + N6[i][2] * d));
            if (open) return true;
        }
        return false;
    }

    private void set(long k, String block) {
        TitanShape.Part q = body.get(k);
        q.blocks.put(k, block);
        q.vox.put(k, TitanShape.ORE);
        put.computeIfAbsent(
                        g.room != null && q == g.room.part ? "chamber" : q.name,
                        n -> new TreeMap<>())
                .merge(kind(block), 1, Integer::sum);
    }

    static String host(String metal, String rock) {
        JsonObject like = table().getAsJsonObject("like");
        List<String> has = new ArrayList<>();
        for (JsonElement e : table().getAsJsonObject("hosts").getAsJsonArray(metal))
            has.add(e.getAsString());
        String best = "";
        for (String p : like.keySet())
            if (rock.startsWith(p) && p.length() > best.length()) best = p;
        if (!best.isEmpty())
            for (JsonElement e : like.getAsJsonArray(best))
                if (has.contains(e.getAsString())) return "Ore_" + metal + "_" + e.getAsString();
        return "Ore_" + metal + "_" + has.get(0);
    }

    private List<Long> starts(List<TitanShape.Part> limb, boolean back) {
        List<Long> l = new ArrayList<>();
        for (TitanShape.Part q : limb) {
            int[] b = TitanShape.bounds(q);
            for (long k : q.vox.keySet()) {
                if (back
                        && (TitanShape.ky(k) < b[1] + 0.5 * (b[4] - b[1])
                                || TitanShape.kz(k) > (b[2] + b[5]) / 2.0)) continue;
                if (free(k) && seen(k)) l.add(k);
            }
        }
        l.sort(null);
        return l;
    }

    private final List<Long> begun = new ArrayList<>();

    private int vein(List<TitanShape.Part> limb, String metal, int n, boolean back) {
        if (n <= 0) return 0;
        List<Long> from = starts(limb, back);
        if (from.isEmpty()) return n;
        if (n >= 4 && limb.size() > 1 && (joints++ & 1) == 0) {
            TitanShape.Part q = limb.get(1 + r.nextInt(limb.size() - 1));
            double turn = r.nextDouble() * 2 * Math.PI;
            TitanShape.V a = q.axis,
                    u =
                            Math.abs(a.y()) > 0.9
                                    ? new TitanShape.V(1, 0, 0)
                                    : new TitanShape.V(0, 1, 0);
            u = u.sub(a.mul(u.dot(a))).norm();
            TitanShape.V w =
                    new TitanShape.V(
                            a.y() * u.z() - a.z() * u.y(),
                            a.z() * u.x() - a.x() * u.z(),
                            a.x() * u.y() - a.y() * u.x());
            TitanShape.V rim =
                    g.joint(q)
                            .add(u.mul(Math.cos(turn) * 2 * q.neckR))
                            .add(w.mul(Math.sin(turn) * 2 * q.neckR));
            long in = nearest(from, q.parent, rim),
                    out = nearest(from, q, rim.add(a.mul(q.neckLen)));
            if (in != 0 && out != 0) {
                begun.add(in);
                begun.add(out);
                int half = n / 2, rest = run(limb, metal, half, in, a.mul(-1));
                veins--;
                return rest + (free(out) ? run(limb, metal, n - half, out, a) : n - half);
            }
        }
        long at = 0;
        double far = -1;
        for (int i = 0; i < 12; i++) {
            long k = from.get(r.nextInt(from.size()));
            double d = 1e9;
            for (long o : begun) d = Math.min(d, dist(k, o));
            if (d > far) {
                far = d;
                at = k;
            }
        }
        begun.add(at);
        TitanShape.Part first = limb.get(0), end = limb.get(limb.size() - 1);
        TitanShape.V a =
                first.axis == null
                        ? new TitanShape.V(r.nextGaussian(), 0.4, 0)
                        : end.joint.add(end.axis.mul(3 * g.scale)).sub(first.joint);
        return run(limb, metal, n, at, a.norm().mul(r.nextBoolean() ? 1 : -1));
    }

    private int joints;

    private long nearest(List<Long> from, TitanShape.Part q, TitanShape.V at) {
        long best = 0,
                p =
                        TitanShape.key(
                                (int) Math.floor(at.x()),
                                (int) Math.floor(at.y()),
                                (int) Math.floor(at.z()));
        for (long k : from)
            if (body.get(k) == q && (best == 0 || dist(k, p) < dist(best, p))) best = k;
        return best;
    }

    private static double dist(long a, long b) {
        return Math.sqrt(
                Math.pow(TitanShape.kx(a) - TitanShape.kx(b), 2)
                        + Math.pow(TitanShape.ky(a) - TitanShape.ky(b), 2)
                        + Math.pow(TitanShape.kz(a) - TitanShape.kz(b), 2));
    }

    private int run(List<TitanShape.Part> limb, String metal, int n, long at, TitanShape.V d) {
        double thick = table().getAsJsonObject("vein").get("thick").getAsDouble();
        List<Long> done = new ArrayList<>();
        String host = host(metal, body.get(at).blocks.get(at));
        set(at, host);
        done.add(at);
        n--;
        veins++;
        TitanShape.V way = d;
        double deep = r.nextDouble() * 6;
        for (int tries = 0; n > 0 && tries < 4000; tries++) {
            d =
                    way.mul(0.35)
                            .add(d.mul(0.65))
                            .add(
                                    new TitanShape.V(
                                                    r.nextGaussian(),
                                                    r.nextGaussian(),
                                                    r.nextGaussian())
                                            .mul(0.4))
                            .norm();
            deep += 0.5;
            boolean out = Math.sin(deep) > -0.45;
            long best = 0;
            double score = -1e9;
            for (int i = 0; i < 27; i++) {
                int x = i % 3 - 1, y = i / 3 % 3 - 1, z = i / 9 - 1, l = x * x + y * y + z * z;
                if (l == 0 || l == 3) continue;
                long k =
                        TitanShape.key(
                                TitanShape.kx(at) + x,
                                TitanShape.ky(at) + y,
                                TitanShape.kz(at) + z);
                if (!free(k) || !limb.contains(body.get(k))) continue;
                double v =
                        (x * d.x() + y * d.y() + z * d.z()) / Math.sqrt(l)
                                + (seen(k) == out ? 0.8 : 0)
                                + 0.2 * r.nextDouble()
                                - (l - 1) * 0.15;
                if (v > score) {
                    score = v;
                    best = k;
                }
            }
            if (score < -0.3 || score == -1e9) {
                long over = across(limb, at, d);
                if (over != 0) {
                    at = over;
                    set(at, host);
                    done.add(at);
                    n--;
                } else {
                    at = done.get(r.nextInt(done.size()));
                    way = way.mul(-1);
                    d =
                            new TitanShape.V(r.nextGaussian(), r.nextGaussian(), r.nextGaussian())
                                    .norm();
                }
                continue;
            }
            at = best;
            set(at, host);
            done.add(at);
            n--;
            if (n > 0 && r.nextDouble() < thick) {
                int[] s = N6[r.nextInt(6)];
                long k =
                        TitanShape.key(
                                TitanShape.kx(at) + s[0],
                                TitanShape.ky(at) + s[1],
                                TitanShape.kz(at) + s[2]);
                if (free(k) && limb.contains(body.get(k))) {
                    set(k, host);
                    done.add(k);
                    n--;
                }
            }
        }
        return n;
    }

    private long across(List<TitanShape.Part> limb, long at, TitanShape.V d) {
        for (double q = 1.5; q < 4 + 5 * g.scale; q += 0.7) {
            long k =
                    TitanShape.key(
                            (int) Math.floor(TitanShape.kx(at) + 0.5 + d.x() * q),
                            (int) Math.floor(TitanShape.ky(at) + 0.5 + d.y() * q),
                            (int) Math.floor(TitanShape.kz(at) + 0.5 + d.z() * q));
            if (free(k) && limb.contains(body.get(k)) && body.get(k) != body.get(at)) return k;
        }
        return 0;
    }

    private void gems(List<TitanShape.Part> head, String block, int n) {
        List<Long> all = starts(head, false), used = new ArrayList<>();
        while (n > 0 && !all.isEmpty()) {
            long first = all.get(r.nextInt(all.size()));
            for (int t = 0; t < 8 && !used.isEmpty(); t++) {
                long k = all.get(r.nextInt(all.size()));
                if (near(k, used) > near(first, used)) first = k;
            }
            int group = Math.min(n, 2 + r.nextInt(3));
            final long c = first;
            all.sort((a, b) ->
                    dist(a, c) != dist(b, c)
                            ? Double.compare(dist(a, c), dist(b, c))
                            : Long.compare(a, b));
            List<Long> now = new ArrayList<>();
            for (long k : all) {
                if (now.size() == group || dist(k, c) > 3 + 2 * g.scale) break;
                if (near(k, now) < 1.3 || near(k, used) < 1.3) continue;
                now.add(k);
            }
            for (long k : now) {
                set(k, block);
                n--;
            }
            used.addAll(now);
            all.removeIf(k -> now.contains(k) || near(k, now) < 1.3);
        }
    }

    private static double near(long k, List<Long> l) {
        double d = 1e9;
        for (long o : l) d = Math.min(d, dist(k, o));
        return d;
    }

    private int chamber(Map<String, Integer> much, String gem, int gems) {
        List<Long> all = g.room.walls(), from = new ArrayList<>();
        all.removeIf(
                k -> !free(k) && !kind(body.getOrDefault(k, g.room.part).blocks.get(k)).isEmpty());
        Set<Long> open = new HashSet<>(all);
        int lost = 0;
        for (Map.Entry<String, Integer> e : much.entrySet()) {
            int left = e.getValue(),
                    patches = Math.max(1, (int) Math.round(left / (8.0 * Math.max(1, g.scale))));
            for (int i = 0; left > 0; i++) {
                if (open.isEmpty()) {
                    deeper(all, open);
                    if (open.isEmpty()) break;
                }
                int n = i < patches ? Math.max(1, left / (patches - i)) : left;
                List<Long> now = new ArrayList<>(open);
                now.sort(null);
                long at = now.get(r.nextInt(now.size()));
                for (int t = 0; t < 10; t++) {
                    long k = now.get(r.nextInt(now.size()));
                    if (near(k, from) > near(at, from)) at = k;
                }
                from.add(at);
                String host = host(e.getKey(), g.room.part.blocks.get(at));
                List<Long> edge = new ArrayList<>(List.of(at));
                while (n > 0 && !edge.isEmpty()) {
                    long k = edge.remove(r.nextInt(edge.size()));
                    if (!open.remove(k)) continue;
                    set(k, host);
                    n--;
                    left--;
                    for (int j = 0; j < 27; j++) {
                        long o =
                                TitanShape.key(
                                        TitanShape.kx(k) + j % 3 - 1,
                                        TitanShape.ky(k) + j / 3 % 3 - 1,
                                        TitanShape.kz(k) + j / 9 - 1);
                        if (open.contains(o)) edge.add(o);
                    }
                }
            }
            lost += left;
        }
        List<Long> used = new ArrayList<>();
        for (boolean up : new boolean[] {true, false})
            while (gems > 0) {
                List<long[]> l = g.room.sprouts(up);
                l.removeIf(c -> near(c[0], used) < 1.3);
                if (l.isEmpty()) break;
                long[] at = l.get(r.nextInt(l.size()));
                for (int t = 0; t < 6; t++) {
                    long[] c = l.get(r.nextInt(l.size()));
                    if (near(c[0], used) > near(at[0], used)) at = c;
                }
                g.room.grow(at[0], (int) at[1], gem, TitanShape.ORE);
                body.put(at[0], g.room.part);
                used.add(at[0]);
                gems--;
                put.computeIfAbsent("chamber", k -> new TreeMap<>())
                        .merge(kind(gem), 1, Integer::sum);
            }
        deeper(all, open);
        List<Long> rest = new ArrayList<>(all);
        rest.removeIf(k -> !free(k));
        for (; gems > 0 && !rest.isEmpty(); gems--) set(rest.remove(r.nextInt(rest.size())), gem);
        return lost + gems;
    }

    private void deeper(List<Long> all, Set<Long> open) {
        Set<Long> more = new HashSet<>();
        for (long k : all)
            for (int j = 0; j < 27; j++) {
                long o =
                        TitanShape.key(
                                TitanShape.kx(k) + j % 3 - 1,
                                TitanShape.ky(k) + j / 3 % 3 - 1,
                                TitanShape.kz(k) + j / 9 - 1);
                if (body.get(o) == g.room.part
                        && free(o)
                        && !g.room.thin.contains(o)
                        && !g.room.holds(o)
                        && OreDistribution.kind(g.room.part.blocks.get(o)).isEmpty()) more.add(o);
            }
        all.addAll(more);
        open.addAll(more);
    }
}
