package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class StagShape extends TitanShape implements QuadrupedShape {
    public static final double MIN = 0.8, MAX = 1.4;
    static final String[][] SPECIES = {
        {"Wood_Dry_Trunk_Full", "Wood_Ash_Trunk_Full"},
        {"Wood_Birch_Trunk_Full", "Wood_Dry_Trunk_Full"},
        {"Wood_Burnt_Trunk_Full", "Wood_Ash_Trunk_Full"},
        {"Wood_Oak_Trunk_Full", "Wood_Dry_Trunk_Full"}
    };
    static final String[] SPECIES_NAME = {
        "grey deadwood", "bleached birch", "charred", "weathered oak"
    };
    static final String TWIG = "Wood_Ash_Branch_Long",
            ROOT = "Wood_Oak_Roots",
            HOOF = "Wood_Gnarled_Roots",
            EYE = "Rock_Crystal_Yellow_Block",
            NOSE = "Soil_Mud",
            MANE = "Wood_Oak_Roots";
    final double S, bodyY, antlerK, mossAt;
    final String antler, antler2;
    double hcY, hcZ;
    final java.util.List<double[]> tines = new java.util.ArrayList<>();

    private final Map<String, V[]> bent = new HashMap<>();
    private final Map<String, List<V>> beams = new HashMap<>();
    private final List<V> eyes = new ArrayList<>();
    private final List<V[]> ears = new ArrayList<>();
    private V muzzle = new V(0, 0, 0);
    private final double hipY;
    static final String EAR = "Wood_Beech_Trunk_Full";

    public StagShape(TitanSkin skin, long seed, double scale, String cls) {
        super(
                TitanSpecies.of("stag"),
                skin,
                seed,
                scale = Math.max(MIN, Math.min(MAX, scale)),
                cls == null ? TitanHealthConfig.classFor(42 * scale) : cls);
        S = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 977);
        antlerK = lerp(r, 0.9, 1.15);
        double legK = lerp(r, 0.95, 1.06);
        hipY = 31 * legK;
        double girth = lerp(r, 0.92, 1.08), neckK = lerp(r, 0.92, 1.1);
        double spread = lerp(r, 1.3, 2.0);
        int tinesL = 3 + r.nextInt(5), tinesR = Math.max(3, Math.min(7, tinesL + r.nextInt(3) - 1));
        int sp = r.nextInt(SPECIES.length);
        antler = SPECIES[sp][0];
        antler2 = SPECIES[sp][1];
        int broken = r.nextDouble() < 0.4 ? r.nextInt(14) : -1;
        mossAt = r.nextDouble() * 1000;
        double leanK = lerp(r, -0.3, 0.3);
        bodyY = hipY + 5;

        Part body = part("body", null, new V(0, bodyY, 0), null, 0, 0, 0, 0.45, true);
        body.ell(p(0, bodyY, 0), 8.4 * girth, 7.6, 19);
        body.ell(p(0, bodyY - 0.5, 11), 9.4 * girth, 9.6, 9.5);
        body.ell(p(0, bodyY + 4.5, 9), 7.4, 5.5, 8);
        body.ell(p(0, bodyY + 1, -13), 8.8 * girth, 8, 8.5);
        for (int d = -1; d <= 1; d += 2) body.ell(p(d * 5.6, bodyY - 3, -14), 3.8, 7, 6);
        body.cap(p(0, bodyY + 4, -20), p(0, bodyY + 1, -24), 2.6, 1.6);
        V shoulder = new V(0, bodyY + 2, 14),
                hj = new V(0, bodyY + 1.5 + 15 * neckK, 14 + 11 * neckK);
        Part nk = part("neck", body, shoulder, hj.sub(shoulder).norm(), 6.4, 0.8, 5.0, 0.3, false);
        nk.rootLen = 1.2;
        nk.rootR = 1.0;
        nk.seat = 1.0;
        nk.cap(p(0, bodyY + 3.5, 15.2), p(0, bodyY + 2 + 15 * neckK, 14 + 11 * neckK), 7.2, 5.6);
        body.ell(p(0, bodyY + 3, 19), 6.6, 8, 5);
        for (int i = 0; i < 26; i++) {
            double u = i / 25.0,
                    a = (r.nextDouble() - 0.5) * 2.2,
                    zz = 12 + 13 * u,
                    top = bodyY + 2 + 13 * u - 4.5;
            double x = Math.sin(a) * (6.2 - 1.4 * u),
                    z = zz + Math.cos(a) * 3.5,
                    len = lerp(r, 5, 10) * (1.2 - 0.5 * u);
            (u > 0.35 ? nk : body).cap(p(x, top, z), p(x * 1.1, top - len, z + 0.6), 1.0, 0.55);
        }

        for (int i = 0; i < 4; i++) {
            String n = LEGS[i];
            int d = i % 2 == 0 ? 1 : -1;
            boolean front = i < 2;
            V hip = front ? new V(d * 6.2, hipY + 1, 12.5) : new V(d * 6.0, hipY + 1.5, -14);
            V knee = front ? new V(d * 6.4, hipY * 0.46, 13.5) : new V(d * 6.5, hipY * 0.42, -19.5);
            V foot = front ? new V(d * 6.5, 0, 14.2) : new V(d * 6.6, 0, -17);
            bent.put(n, new V[] {hip, knee, foot});
            V ua = knee.sub(hip).norm(), la = foot.sub(knee).norm();
            Part up = part(n + "_upper", body, hip, ua, 2.6, 1.2, 3.2, 0.25, false);
            up.rootLen = 1.2;
            up.rootR = 0.6;
            up.seat = 0.6;
            up.cap(p(hip.add(ua.mul(1.2))), p(knee), front ? 3.3 : 3.6, 2.4);
            Part lo = part(n + "_lower", up, knee, la, 2.0, 1.0, 2.6, 0.2, false);
            lo.rootLen = 0.8;
            lo.rootR = 0.4;
            lo.seat = 0.5;
            lo.sole = true;
            lo.ell(p(knee), 2.6, 2.6, 2.6);
            lo.cap(p(knee.add(la.mul(1.0))), p(foot.add(new V(0, 2.2, 0))), 2.1, 1.9);
            lo.ell(p(foot.add(new V(0, 1.2, 0.6))), 2.6, 1.6, 3.0);
            for (int seg = 0; seg < 2; seg++) {
                V a0 = seg == 0 ? hip.add(ua.mul(3)) : knee,
                        a1 = seg == 0 ? knee : foot.add(new V(0, 2.5, 0));
                Part q = seg == 0 ? up : lo;
                double rr = seg == 0 ? 3.0 : 2.0, ph = r.nextDouble() * 6.28;
                V ax = a1.sub(a0), sideA = new V(1, 0, 0), sideB = new V(0, 0, 1);
                V prev = null;
                for (int k = 0; k <= 10; k++) {
                    double t = k / 10.0, ang = ph + t * 6.28 * 1.3;
                    V c =
                            a0.add(ax.mul(t))
                                    .add(sideA.mul(Math.cos(ang) * rr))
                                    .add(sideB.mul(Math.sin(ang) * rr));
                    if (prev != null) q.cap(p(prev), p(c), 0.75, 0.75);
                    prev = c;
                }
            }
        }

        Part head = part("head", nk, hj, new V(0, 0.1, 1).norm(), 4.4, 1.2, 4.6, 0.25, false);
        head.rootLen = 1.2;
        head.rootR = 0.8;
        head.seat = 1.0;
        V hc = new V(0, bodyY + 4 + 15 * neckK, 18.5 + 11 * neckK);
        hcY = hc.y();
        hcZ = hc.z();
        head.ell(hc, 4.5, 5.2, 6.6);
        head.cap(p(hc.add(new V(0, -0.5, 3))), p(hc.add(new V(0, -6.6, 16.5))), 3.2, 1.9);
        head.ell(p(hc.add(new V(0, -6.8, 16.9))), 2.2, 2.0, 1.8);
        muzzle = hc.add(new V(0, -6.8, 16.9));
        head.ell(p(hc.add(new V(0, -8.2, 12.5))), 2.1, 1.3, 4.8);
        for (int d = -1; d <= 1; d += 2) {
            V e0 = hc.add(new V(d * 4.2, 2.8, -2.2)), e1 = hc.add(new V(d * 12.4, 10.2, -3.6));
            ears.add(new V[] {e0, e1});
            eyes.add(new V(d * 4.6, hc.y() + 0.6, hc.z() + 3.4));
            for (int i = 0; i <= 6; i++) {
                double u = i / 6.0,
                        er =
                                (0.9 + 2.6 * Math.sin(Math.PI * Math.min(1, u * 1.15)))
                                        * (u < 0.15 ? 0.7 : 1);
                head.ell(p(e0.add(e1.sub(e0).mul(u))), er, er, 1.1);
            }
            head.ell(p(hc.add(new V(d * 4.4, 1.4, 3.6))), 1.4, 1.2, 1.4);
        }

        int lost = 0;
        for (int d = -1; d <= 1; d += 2) {
            double k = antlerK * (d > 0 ? 1 : lerp(r, 0.94, 1.0)),
                    w = spread * (d > 0 ? 1 : lerp(r, 0.9, 1.08));
            V root = hc.add(new V(d * 3.4, 4.2, -0.5));
            V[] beam = {
                root,
                root.add(new V(d * 4.5 * w, 6 * k, -4 * k)),
                root.add(new V(d * 10 * w, 15 * k, (-10 + 3 * leanK) * k)),
                root.add(new V(d * 14 * w, 26 * k, (-13 + 6 * leanK) * k)),
                root.add(new V(d * 16 * w, 37 * k, (-10 + 8 * leanK) * k)),
                root.add(new V(d * 15.5 * w, 46 * k, (-3 + 9 * leanK) * k))
            };
            Part a =
                    part(
                            d > 0 ? "antler_l" : "antler_r",
                            head,
                            root,
                            beam[1].sub(root).norm(),
                            2.6,
                            0.8,
                            2.8,
                            0.15,
                            false);
            a.rootLen = 0.8;
            a.rootR = 0.5;
            a.seat = 0.8;
            a.ell(p(root.add(new V(0, 0.6, 0))), 3.4, 2.2, 3.4);
            double[] br = {3.0, 2.7, 2.3, 1.9, 1.5, 1.0};
            for (int i = 0; i + 1 < beam.length; i++)
                branch(a, beam[i], beam[i + 1], br[i], br[i + 1]);
            List<V> line = new ArrayList<>(List.of(beam));
            line.add(beam[1].add(new V(d * 1.5, 5, 12).mul(k)));
            beams.put(d > 0 ? "l" : "r", line);
            tine(a, beam[1], new V(d * 1.5, 5, 12).mul(k), 1.7, r, broken == lost++);
            int n = d > 0 ? tinesL : tinesR;
            for (int j = 1; j < n; j++) {
                double u = 1.3 + 3.7 * j / n, f = u - Math.floor(u);
                int b = (int) Math.floor(u);
                V at = beam[b].add(beam[Math.min(5, b + 1)].sub(beam[b]).mul(f));
                boolean out = j % 2 == 1;
                double len = lerp(r, 0.85, 1.15) * (1.15 - 0.35 * j / n);
                V way =
                        out
                                ? new V(d * lerp(r, 2, 4), lerp(r, 9, 12), lerp(r, 3, 7))
                                : new V(d * lerp(r, -3, 0), lerp(r, 9, 12), lerp(r, 5, 9));
                tine(a, at, way.mul(k * len), Math.max(0.9, br[b] * 0.62), r, broken == lost++);
            }
            tine(a, beam[5], new V(d * 2, 8, 3).mul(k), 0.9, r, false);
        }
        String note =
                String.format(
                        "%s antlers, %d + %d tines, spread %.2f, height %.2f%s",
                        SPECIES_NAME[sp],
                        tinesL,
                        tinesR,
                        spread,
                        antlerK,
                        broken >= 0 && broken < lost ? ", one tine broken" : "");

        proportions =
                String.format("legs %.2f, girth %.2f, neck %.2f; ", legK, girth, neckK) + note;
        for (Part q : parts) if (q.parent != null && q.parent.parent == null) q.deep = 2.0 * scale;
        for (Part q : parts)
            q.holds = q.parent == null ? "back" : q.name.startsWith("leg_") ? "legs" : "head";
        grow(body, (int) Math.ceil((bodyY + 3) * scale), (int) Math.floor((bodyY - 6) * scale));
        paint();
    }

    private void branch(Part a, V from, V to, double r0, double r1) {
        a.cap(p(from), p(to), r0, r1);
        tines.add(new double[] {from.x(), from.y(), from.z(), to.x(), to.y(), to.z(), r0, r1});
    }

    private void tine(Part a, V at, V way, double r0, Random r, boolean broken) {
        V mid = at.add(way.mul(0.55)).add(new V(lerp(r, -0.8, 0.8), 0.6, lerp(r, -0.8, 0.8))),
                end = at.add(way);
        if (broken) {
            V stub = at.add(way.mul(lerp(r, 0.3, 0.45)));
            branch(a, at, stub, r0, r0 * 0.85);
            return;
        }
        branch(a, at, mid, r0, r0 * 0.75);
        branch(a, mid, end, r0 * 0.75, r0 * 0.5);
        int n = 2 + r.nextInt(2);
        for (int i = 0; i < n; i++) {
            double b = i * 6.28 / n + r.nextDouble();
            V tw =
                    end.add(
                            new V(Math.cos(b) * 2.6, 2.4 + r.nextDouble() * 1.6, Math.sin(b) * 2.6)
                                    .mul(r0 < 1.2 ? 0.8 : 1.1));
            branch(a, end, tw, Math.max(0.55, r0 * 0.4), 0.5);
        }
    }

    private void paint() {
        for (Part q : parts)
            for (var e : q.blocks.entrySet()) {
                long k = e.getKey();
                double x = (kx(k) + 0.5) / S, y = (ky(k) - yShift + 0.5) / S, z = (kz(k) + 0.5) / S;
                String b = e.getValue();
                if (b.startsWith("Titan_Core")
                        || b.equals("Rock_Crystal_Void_Block")
                        || b.startsWith("Plant_") && !q.name.startsWith("antler")) continue;
                String n = null;
                if (q.name.startsWith("antler"))
                    n =
                            hash((int) Math.floor(y / 3) * 7 + (int) Math.floor(x / 3)) < 0.75
                                    ? antler
                                    : antler2;
                else if (skin.liveTerrain) {
                    if (q.name.equals("head")) {
                        double ey = hcY + 0.6, ez = hcZ + 3.4;
                        if (Math.abs(Math.abs(x) - 4.6) < 1.2
                                && Math.abs(y - ey) < 0.9
                                && Math.abs(z - ez) < 1.3) n = EYE;
                        else if (z > hcZ + 15.2 && y < hcY - 4.6) n = NOSE;
                    } else if (q.name.startsWith("leg_") && y < 2.8) n = HOOF;
                    if (n != null) e.setValue(n);
                    continue;
                } else if (q.name.equals("head") && ear(x, y, z)) n = EAR;
                else if (q.name.equals("head")) {
                    double ey = hcY + 0.6, ez = hcZ + 3.4;
                    if (Math.abs(Math.abs(x) - 4.6) < 1.2
                            && Math.abs(y - ey) < 0.9
                            && Math.abs(z - ez) < 1.3) n = EYE;
                    else if (z > hcZ + 15.2 && y < hcY - 4.6) n = NOSE;
                } else if (q.name.startsWith("leg_")) {
                    if (y < 2.8) n = HOOF;
                    else if (!b.startsWith("Soil_Grass"))
                        n = hash(kx(k) * 31 + ky(k) * 7 + kz(k)) < 0.5 ? ROOT : null;
                } else if ((q.name.equals("body") || q.name.equals("neck"))
                        && z > 9
                        && y < bodyY + 4 + (z - 12) * 0.7
                        && y > bodyY - 16
                        && Math.abs(x) < 7.5
                        && z < 27) {
                    double under = bodyY - 3 + (z - 12) * 0.95;
                    if (y < under)
                        n =
                                hash(kx(k) * 13 + kz(k) * 5) < 0.45
                                        ? MANE
                                        : "Plant_Moss_Block_Green_Dark";
                }
                if (n == null
                        && (q.name.equals("body") || q.name.equals("neck"))
                        && !b.startsWith("Wood_")
                        && y > bodyY - 5) {
                    double m =
                            Math.sin(x / 7.0 + mossAt) * Math.cos(z / 9.0 + mossAt * 0.7)
                                    + 0.5 * Math.sin((x + z) / 5.0 + mossAt * 1.3);
                    if (m > 0.75)
                        n = m > 1.05 ? "Plant_Moss_Block_Green_Dark" : "Plant_Moss_Block_Green";
                }
                if (n != null) e.setValue(n);
            }
    }

    private boolean ear(double x, double y, double z) {
        for (V[] e : ears) {
            V a = e[0], d = e[1].sub(a), p = new V(x, y, z).sub(a);
            double u = Math.max(0, Math.min(1, p.dot(d) / d.dot(d)));
            if (u > 0.12 && p.sub(d.mul(u)).len() < 3.8) return true;
        }
        return false;
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(
                new UndergroundChamber.Way("left side of its chest", 1, -0.1, 0.25),
                new UndergroundChamber.Way("right side of its chest", -1, -0.1, 0.25));
    }

    @Override
    String grows(Part q, int x, int y, int z, String plant) {
        return q.parent == null || q.name.equals("neck") ? plant : null;
    }

    private V up(V v) {
        return new V(v.x() * scale, v.y() * scale + yShift, v.z() * scale);
    }

    @Override
    public List<V> eyes() {
        return eyes.stream().map(this::up).toList();
    }

    @Override
    public V[] bent(String leg) {
        V[] b = bent.get(leg);
        return new V[] {up(b[0]), up(b[1]), up(b[2])};
    }

    @Override
    public V muzzle() {
        return up(muzzle.add(new V(0, -0.6, 1.6)));
    }

    @Override
    public V hornFront(int side) {
        V b = null;
        for (V v : beams.get(side > 0 ? "l" : "r")) if (b == null || v.z() > b.z()) b = v;
        return up(b);
    }

    @Override
    public V hornMid(int side) {
        List<V> l = beams.get(side > 0 ? "l" : "r");
        double x = 0, y = 0, z = 0;
        for (V v : l) {
            x += v.x();
            y += v.y();
            z += v.z();
        }
        return up(new V(x / l.size(), y / l.size(), z / l.size()));
    }

    @Override
    public double belly() {
        return (bodyY - 9.6) * scale;
    }

    @Override
    public double back() {
        return (bodyY + 8.5) * scale;
    }

    @Override
    public double halfL() {
        return 19;
    }

    @Override
    public double halfW() {
        return 8.4;
    }

    @Override
    public boolean grazes() {
        return true;
    }

    @Override
    public List<V> tips(int side) {
        List<V> l = beams.get(side > 0 ? "l" : "r");
        return List.of(up(l.get(5)), up(l.get(4)), up(l.get(3)));
    }

    @Override
    public String shedWood() {
        return antler;
    }

    @Override
    public String hornPart(int side) {
        return side > 0 ? "antler_l" : "antler_r";
    }

    @Override
    public String sfx(String ram) {
        return ram.replace("SFX_Ram_", "SFX_Deer_Stag_");
    }

    @Override
    public String says(String ram) {
        return switch (ram) {
            case "shakes its head; the curl falls as rock" ->
                    "shakes its head; the antler breaks off as wood";
            case "lies down in the mountainside" -> "lies down in the wood";
            case "asleep, a crag with two curls" -> "asleep, a wooded hill with two dead trees";
            case "rises out of the mountainside", "; rises out of the mountainside" ->
                    (ram.startsWith(";") ? "; " : "") + "rises out of the wood";
            case "wakes; rock and turf break off its back" ->
                    "wakes; turf and roots break off its back";
            case "lowers its curls at them" -> "lowers its antlers at them";
            case "comes nearer along the slope" -> "comes nearer through the trees";
            default -> ram;
        };
    }

    @Override
    public int reach() {
        return (int) (50 * scale) + 6;
    }

    static double hash(int i) {
        long s = i * 0x9E3779B97F4A7C15L;
        s = (s ^ (s >>> 31)) * 0xBF58476D1CE4E5B9L;
        return ((s ^ (s >>> 29)) >>> 11) * 0x1.0p-53;
    }
}
