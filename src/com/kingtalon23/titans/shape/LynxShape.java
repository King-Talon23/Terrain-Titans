package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import javax.annotation.Nullable;

public final class LynxShape extends TitanShape implements QuadrupedShape {
    public static final double MIN = 0.9, MAX = 1.03;
    static final String[][] COAT = {
        {"Soil_Snow", "Soil_Snow", "Soil_Snow", "Rock_Ice"},
        {"Soil_Snow", "Rock_Shale_Cobble", "Soil_Snow", "Rock_Ice"},
        {"Soil_Snow", "Rock_Shale", "Soil_Snow", "Soil_Snow"}
    };
    static final String[] COAT_NAME = {"snow-white", "grey frost", "dappled"};
    public static final String SNOW = "Soil_Snow",
            DARK = "Rock_Shale",
            CLAW = "Rock_Ice",
            INSIDE = "Rock_Ice_Permafrost",
            EYE = "Rock_Crystal_White_Block";
    final double S, bodyY, lenK, legK, tuft, tailL;
    public final int coat, wind;
    final String fur, fur2, belly, frost;
    private final double dapAt;
    private final Map<String, V[]> bent = new HashMap<>();
    private final List<V> eyes = new ArrayList<>();
    private final V hc, muzzle;

    public LynxShape(TitanSkin skin, long seed, double scale, String cls) {
        this(TitanSpecies.of("lynx"), skin, seed, scale, cls);
    }

    public static LynxShape ashhound(TitanSkin skin, long seed, double scale, String cls) {
        return new LynxShape(TitanSpecies.of("ashhound"), skin, seed, scale, cls);
    }

    private LynxShape(TitanSpecies kind, TitanSkin skin, long seed, double scale, String cls) {
        super(
                kind,
                skin,
                seed,
                scale = Math.max(MIN, Math.min(MAX, scale * sized(seed))),
                cls == null ? "brute" : cls);
        S = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 2203);
        coat = r.nextInt(COAT.length);
        fur = COAT[coat][0];
        fur2 = COAT[coat][1];
        belly = COAT[coat][2];
        frost = COAT[coat][3];
        lenK = lerp(r, 0.94, 1.08);
        legK = lerp(r, 0.95, 1.06);
        tuft = lerp(r, 1.8, 3.4);
        tailL = lerp(r, 3.2, 5.4);
        wind = r.nextBoolean() ? 1 : -1;
        dapAt = r.nextDouble() * 1000;
        bodyY = 15.5 * legK;
        double by = bodyY;

        Part body = part("body", null, new V(0, by, 0), null, 0, 0, 0, 0.1, true);
        body.cap(p(0, by + 0.8, -8.0 * lenK), p(0, by + 0.2, 5.5), 4.0, 4.3);
        body.ell(p(0, by - 0.8, -0.8 * lenK), 3.6, 3.4, 7.4 * lenK);
        body.ell(p(0, by - 0.4, 6.0), 4.2, 5.0, 4.0);
        for (int d = -1; d <= 1; d += 2) {
            body.ell(p(d * 2.4, by + 0.2, -6.4 * lenK), 2.9, 4.8, 4.2);
            body.ell(p(d * 2.3, by + 0.4, 4.6), 2.6, 4.6, 3.4);
        }
        double cw = wind;
        body.ell(p(cw * 1.0, by + 4.0, -1.4 * lenK), 3.9, 2.0, 8.6 * lenK);
        body.cap(p(cw * 1.8, by + 4.8, -7.0 * lenK), p(cw * 1.4, by + 5.2, 3.6), 1.7, 1.4);
        if (kind.id().equals("ashhound")) {
            for (int i = 0; i < 5; i++)
                body.cap(
                        p(0, by + 3.8, -7.0 * lenK + i * 3.1 * lenK),
                        p(0, by + 9.4 - i * 0.35, -9.2 * lenK + i * 3.1 * lenK),
                        1.35,
                        0.45);
        }
        final double sx = S;
        body.only = (x, y, z) -> !lee(x / sx, (y - yShift) / sx, z / sx);

        V shoulder = new V(0, by + 1.4, 7.6), hj = new V(0, by + 3.6, 11.6);
        Part nk = part("neck", body, shoulder, hj.sub(shoulder).norm(), 3.6, 0.8, 3.2, 0.08, false);
        nk.rootLen = 1.0;
        nk.rootR = 0.8;
        nk.seat = 0.8;
        nk.cap(p(0, by + 1.6, 8.0), p(0, by + 3.8, 12.0), 3.7, 3.4);
        nk.ell(p(0, by + 0.8, 10.2), 3.8, 3.4, 2.6);

        hc = new V(0, by + 5.2, 15.0);
        Part head = part("head", nk, hj, new V(0, 0, 1), 3.4, 0.8, 3.0, 0.06, false);
        head.rootLen = 0.8;
        head.rootR = 0.6;
        head.seat = 0.8;
        head.ell(hc, 4.4, 4.0, 4.0);
        head.ell(p(hc.add(new V(0, 1.4, 1.2))), 3.6, 2.6, 3.0);
        for (int d = -1; d <= 1; d += 2)
            head.ell(p(hc.add(new V(d * 1.3, -1.8, 3.4))), 1.6, 1.4, 1.4);
        head.ell(p(hc.add(new V(0, -2.8, 3.0))), 1.4, 1.0, 1.2);
        head.ell(p(hc.add(new V(0, -0.8, 4.4))), 1.2, 0.8, 0.8);
        muzzle = hc.add(new V(0, -1.6, 5.0));
        for (int d = -1; d <= 1; d += 2) {
            head.ell(p(hc.add(new V(d * 4.2, -1.6, 0.4))), 2.6, 3.0, 2.6);
            head.cap(
                    p(hc.add(new V(d * 5.0, -2.4, 0.4))),
                    p(hc.add(new V(d * 7.6, -4.6, -0.2))),
                    1.9,
                    0.7);
            head.cap(
                    p(hc.add(new V(d * 4.6, -3.6, 0.6))),
                    p(hc.add(new V(d * 6.4, -6.4, 0.0))),
                    1.5,
                    0.5);
            V tip = hc.add(new V(d * 4.4, 8.4, -1.2));
            for (int i = 0; i <= 6; i++) {
                V b0 = hc.add(new V(d * (1.8 + 2.8 * i / 6.0), 3.0 - 0.8 * i / 6.0, -0.6));
                head.cap(p(b0), p(tip), 0.9, 0.45);
            }
            head.cap(p(tip), p(tip.add(new V(d * 0.2, tuft, -0.2))), 0.75, 0.45);
            eyes.add(hc.add(new V(d * 1.9, 0.6, 3.4)));
        }
        Part jaw =
                part(
                        "jaw",
                        head,
                        hc.add(new V(0, -2.6, 1.4)),
                        new V(0, -0.1, 1).norm(),
                        1.5,
                        0.6,
                        1.3,
                        0.03,
                        false);
        jaw.rootLen = 0.6;
        jaw.rootR = 0.4;
        jaw.seat = 0.6;
        jaw.cap(p(hc.add(new V(0, -3.0, 2.0))), p(hc.add(new V(0, -3.2, 3.4))), 1.5, 1.2);

        V tj = new V(0, by + 1.6, -8.6 * lenK - 3.4);
        Part tail = part("tail", body, tj, new V(0, -0.15, -1).norm(), 1.9, 0.6, 1.6, 0.06, false);
        tail.rootLen = 0.6;
        tail.rootR = 0.4;
        tail.seat = 0.6;
        tail.cap(p(tj), p(tj.add(new V(0, -0.15 * tailL, -tailL))), 2.0, 1.7);

        for (int i = 0; i < 4; i++) {
            String n = LEGS[i];
            int d = i % 2 == 0 ? 1 : -1;
            boolean front = i < 2;
            V hip = front ? new V(d * 2.6, by - 2.6, 5.6) : new V(d * 2.6, by - 1.6, -6.8 * lenK);
            V knee =
                    front
                            ? new V(d * 2.9, 7.0 * legK, 4.2)
                            : new V(d * 3.0, 8.4 * legK, -2.8 * lenK);
            V foot = front ? new V(d * 3.2, 0, 7.2) : new V(d * 3.3, 0, -7.8 * lenK);
            bent.put(n, new V[] {hip, knee, foot});
            V ua = knee.sub(hip).norm(), la = foot.sub(knee).norm();
            Part up = part(n + "_upper", body, hip, ua, 2.4, 1.0, 2.6, 0.06, false);
            up.rootLen = 1.0;
            up.rootR = 0.5;
            up.seat = 0.5;
            up.cap(p(hip.add(ua.mul(0.8))), p(knee), front ? 2.0 : 2.5, 1.6);
            Part lo = part(n + "_lower", up, knee, la, 2.0, 0.8, 2.2, 0.04, false);
            lo.rootLen = 0.8;
            lo.rootR = 0.4;
            lo.seat = 0.5;
            lo.ell(p(knee), 1.8, 1.8, 1.8);
            lo.cap(p(knee.add(la.mul(0.8))), p(foot.add(new V(0, 2.2, 0))), 1.6, 1.65);
            Part paw =
                    part(
                            n + "_foot",
                            lo,
                            foot.add(new V(0, 2.2, 0)),
                            new V(0, 0, 1),
                            1.7,
                            0.4,
                            1.9,
                            0.12,
                            false);
            paw.rootLen = 0.4;
            paw.rootR = 0.2;
            paw.seat = 0.3;
            paw.sole = true;
            paw.ell(p(foot.add(new V(0, 1.6, 1.4))), 3.6, 2.0, 4.0);
            for (int t = -1; t <= 1; t += 2)
                for (int u = 0; u < 2; u++)
                    paw.ell(
                            p(foot.add(new V(t * (1.0 + 1.1 * u), 1.1, 4.5 - 0.9 * u))),
                            1.35,
                            1.2,
                            1.35);
            if (front)
                for (int t = -1; t <= 1; t++) {
                    V c0 = foot.add(new V(t * 1.4, 0.8, 5.4)), c1 = c0.add(new V(0, -0.6, 1.2));
                    paw.cap(p(c0), p(c1), 0.5, 0.4);
                }
        }

        proportions =
                String.format(
                        "size %.2f, %s coat, tufts %.1f, tail %.1f, legs %.2f, length %.2f, crest"
                                + " to its %s",
                        sized(seed),
                        COAT_NAME[coat],
                        tuft,
                        tailL,
                        legK,
                        lenK,
                        wind > 0 ? "left" : "right");
        for (Part q : parts) if (q.parent != null && q.parent.parent == null) q.deep = 1.6 * scale;
        for (Part q : parts)
            q.holds =
                    q.parent == null
                            ? "back"
                            : q.name.startsWith("leg_") || q.name.equals("tail") ? "legs" : "head";
        grow(body, (int) Math.ceil((by + 2) * scale), (int) Math.floor((by - 3) * scale));
        paint();
    }

    static double sized(long seed) {
        return 0.92 + 0.1 * new Random(seed * 7027 + 41).nextDouble();
    }

    private boolean lee(double x, double y, double z) {
        return y > bodyY + 3.0
                && -wind * x > 3.2 - 0.35 * (y - bodyY - 3.0) + 0.5 * Math.sin(z * 0.45 + dapAt);
    }

    private void paint() {
        if (kind.id().equals("ashhound")) {
            paintAshHound();
            return;
        }
        for (Part q : parts)
            for (var e : q.blocks.entrySet()) {
                long k = e.getKey();
                String b = e.getValue();
                if (b.startsWith("Titan_Core")
                        || b.equals(UndergroundChamber.CAGE_BLOCK)
                        || b.equals("Rock_Crystal_Void_Block")
                        || b.startsWith("Plant_")) continue;
                double x = (kx(k) + 0.5) / S, y = (ky(k) - yShift + 0.5) / S, z = (kz(k) + 0.5) / S;
                Byte layer = q.vox.get(k);
                boolean out = layer != null && (layer == TOP || layer == SIDE || layer == NECK);
                if (skin.liveTerrain) {
                    if (!out) continue;
                    String a = null;
                    if (q.name.equals("head")) {
                        if (y > hc.y() + 8.0) a = DARK;
                        for (V ey : eyes)
                            if (Math.abs(x - ey.x()) < 1.0
                                    && Math.abs(y - ey.y()) < 0.7
                                    && Math.abs(z - ey.z()) < 1.2) a = EYE;
                        if (z > hc.z() + 3.8
                                && y > hc.y() - 1.5
                                && y < hc.y() - 0.1
                                && Math.abs(x) < 1.2) a = DARK;
                        else if (z > hc.z() + 3.6
                                && Math.abs(y - hc.y() + 2.6) < 0.4
                                && Math.abs(x) < 1.8) a = DARK;
                    } else if (q.name.startsWith("leg_")
                            && q.name.endsWith("_foot")
                            && y < 1.5
                            && claw(q, z)) a = CLAW;
                    if (a != null) e.setValue(a);
                    continue;
                }
                String n;
                if (!out) n = layer != null && layer == SUB ? fur : INSIDE;
                else if (q.name.equals("body"))
                    n = y > bodyY + 2.8 ? SNOW : y < bodyY - 3.2 ? belly : coatAt(x, y, z);
                else if (q.name.equals("neck")) n = y < bodyY + 1.2 ? frost : coatAt(x, y, z);
                else if (q.name.equals("head")) {
                    n = y > hc.y() + 2.4 && Math.abs(x) < 2.2 ? SNOW : coatAt(x, y, z);
                    if (y > hc.y() + 8.0) n = DARK;
                    else if (y > hc.y() + 6.2 && z < hc.z() - 1.1) n = DARK;
                    else if (y > hc.y() + 3.0 && Math.abs(x) > 1.8 && z > hc.z() - 0.4) n = frost;
                    else if (Math.abs(x) > 4.4 || y < hc.y() - 1.0 && Math.abs(x) > 2.8) n = frost;
                    for (V ey : eyes) {
                        if (Math.abs(x - ey.x()) < 1.0
                                && Math.abs(y - ey.y()) < 0.7
                                && Math.abs(z - ey.z()) < 1.2) n = EYE;
                        else if (Math.abs(y - ey.y() + 0.9 + 0.25 * (ey.z() - z)) < 0.45
                                && z < ey.z() - 0.6
                                && z > ey.z() - 3.2
                                && Math.abs(x) > Math.abs(ey.x()) + 0.6) n = DARK;
                    }
                    if (z > hc.z() + 3.8
                            && y > hc.y() - 1.5
                            && y < hc.y() - 0.1
                            && Math.abs(x) < 1.2) n = DARK;
                    else if (z > hc.z() + 3.6
                            && Math.abs(y - hc.y() + 2.6) < 0.4
                            && Math.abs(x) < 1.8) n = DARK;
                } else if (q.name.equals("jaw"))
                    n = y > hc.y() - 2.7 && z > hc.z() + 3.4 ? DARK : frost;
                else if (q.name.equals("tail"))
                    n =
                            z < -8.6 * lenK - 3.4 - tailL + 1.4
                                    ? DARK
                                    : y > bodyY + 2.2 ? SNOW : coatAt(x, y, z);
                else if (q.name.startsWith("leg_"))
                    n =
                            q.name.endsWith("_foot") && y < 1.5 && claw(q, z)
                                    ? CLAW
                                    : y < 2.8 ? fur : Math.abs(x) < 3.0 ? belly : coatAt(x, y, z);
                else n = fur;
                e.setValue(n);
            }
    }

    private void paintAshHound() {
        for (Part q : parts)
            for (var e : q.blocks.entrySet()) {
                long k = e.getKey();
                String b = e.getValue();
                if (b.startsWith("Titan_Core")
                        || b.equals(UndergroundChamber.CAGE_BLOCK)
                        || b.equals("Rock_Crystal_Void_Block")) continue;
                double x = (kx(k) + 0.5) / S, y = (ky(k) - yShift + 0.5) / S, z = (kz(k) + 0.5) / S;
                double h = StagShape.hash(kx(k) * 17 + ky(k) * 13 + kz(k) * 7);
                String n =
                        y > bodyY + 5.8
                                ? (h < 0.5 ? "Rock_Volcanic_Cracked_Lava" : "Rock_Volcanic")
                                : (h < 0.55
                                        ? "Rock_Basalt"
                                        : h < 0.85
                                                ? "Rock_Volcanic"
                                                : "Rock_Volcanic_Cracked_Lava");
                if (q.name.equals("head")) {
                    for (V ey : eyes)
                        if (Math.abs(x - ey.x()) < 1.0
                                && Math.abs(y - ey.y()) < 0.7
                                && Math.abs(z - ey.z()) < 1.2) n = "Rock_Crystal_Red_Block";
                } else if (q.name.startsWith("leg_")
                        && q.name.endsWith("_foot")
                        && y < 1.5
                        && claw(q, z)) {
                    n = "Rock_Volcanic_Cracked_Lava";
                }
                e.setValue(n);
            }
    }

    private String coatAt(double x, double y, double z) {
        if (coat == 0) return fur;
        double u =
                coat == 1
                        ? Math.sin(z * 0.9 + Math.sin(y * 0.5 + dapAt) * 2.0)
                        : Math.sin(x * 0.8 + dapAt)
                                * Math.sin(y * 0.9)
                                * Math.sin(z * 0.7 + dapAt * 0.3);
        return u > (coat == 1 ? 0.25 : 0.5) ? fur2 : fur;
    }

    private boolean claw(Part q, double z) {
        V f = bent.get(q.name.substring(0, q.name.lastIndexOf('_')))[2];
        return z - f.z() > 4.2;
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(
                new UndergroundChamber.Way("left side of its chest", 1, -0.1, 0.25),
                new UndergroundChamber.Way("right side of its chest", -1, -0.1, 0.25));
    }

    @Override
    @Nullable
    String grows(Part q, int x, int y, int z, String plant) {
        if (q.parent != null) return null;
        return (y - yShift + 0.5) / S > bodyY + 3.2 ? plant : null;
    }

    @Override
    boolean stands(Part q, int x, int y, int z) {
        return false;
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        return true;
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
        return up(muzzle);
    }

    @Override
    public V hornFront(int side) {
        V f = bent.get(side > 0 ? "leg_l1" : "leg_r1")[2];
        return up(f.add(new V(0, 1, 5)));
    }

    @Override
    public V hornMid(int side) {
        V f = bent.get(side > 0 ? "leg_l1" : "leg_r1")[2];
        return up(f.add(new V(0, 1.2, 1.3)));
    }

    @Override
    public String hornPart(int side) {
        return side > 0 ? "leg_l1_foot" : "leg_r1_foot";
    }

    @Override
    public double belly() {
        return (bodyY - 5.2) * scale;
    }

    @Override
    public double back() {
        return (bodyY + 5.6) * scale;
    }

    @Override
    public double halfL() {
        return 9 * lenK;
    }

    @Override
    public double halfW() {
        return 4.6;
    }

    public double sleepDrop(double over) {
        return (bodyY + 5.8) * scale - over;
    }

    @Override
    public int reach() {
        return (int) (34 * scale) + 6;
    }
}
