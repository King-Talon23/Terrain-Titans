package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.core.TitanSpecies;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class SlothShape extends TitanShape implements QuadrupedShape {
    public static final double MIN = 0.75, MAX = 1.45;
    private static final String[] LEGS = {"leg_l1", "leg_r1", "leg_l2", "leg_r2"};

    final double girth, lenK, bodyY;
    private final double S;
    private final V hc, muzzle;
    private final List<V> eyes = new ArrayList<>();
    private final Map<String, V[]> bent = new HashMap<>();

    public SlothShape(TitanSkin skin, long seed, double scale, String cls) {
        super(
                TitanSpecies.SLOTH,
                skin,
                seed,
                scale = Math.max(MIN, Math.min(MAX, scale)),
                cls == null ? "titan" : cls);
        S = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 7731);
        girth = lerp(r, 1.05, 1.12);
        lenK = lerp(r, 0.92, 0.98);
        bodyY = 6.2;
        double g = girth;

        Part body = part("body", null, new V(0, bodyY, 0), null, 0, 0, 0, 0.12, false);
        body.ell(p(0, bodyY - 0.3, -2.8 * lenK), 5.8 * g, 4.1, 8.0 * lenK);
        body.cap(p(0, bodyY - 0.1, -8.2 * lenK), p(0, bodyY + 0.8, 5.4), 5.1 * g, 4.6 * g);
        body.ell(p(0, bodyY + 0.7, 4.6), 4.8 * g, 3.9, 4.4);
        body.ell(p(0, bodyY - 0.6, -9.4 * lenK), 4.4 * g, 3.6, 3.4);
        body.cap(p(0, bodyY - 1.1, -11.4 * lenK), p(0, bodyY - 2.0, -13.0 * lenK), 1.3, 0.8);

        V shoulder = new V(0, bodyY + 1.2, 7.2), hj = new V(0, bodyY + 2.0, 9.8);
        Part nk = part("neck", body, shoulder, hj.sub(shoulder).norm(), 3.2, 0.7, 3.0, 0.1, false);
        nk.rootLen = 0.9;
        nk.rootR = 0.6;
        nk.seat = 0.8;
        nk.cap(p(0, bodyY + 1.2, 7.0), p(0, bodyY + 2.0, 10.0), 3.5, 3.2);

        hc = new V(0, bodyY + 2.6, 12.6);
        Part head = part("head", nk, hj, new V(0, 0, 1), 3.6, 0.7, 3.4, 0.1, false);
        head.rootLen = 0.9;
        head.rootR = 0.6;
        head.seat = 0.8;
        head.ell(p(hc), 4.9, 4.1, 3.5);
        head.ell(p(hc.add(new V(0, -0.5, 2.2))), 4.3, 3.2, 1.6);
        head.ell(p(hc.add(new V(0, -0.45, 3.6))), 1.25, 0.9, 0.7);
        muzzle = hc.add(new V(0, -0.45, 4.2));
        for (int d = -1; d <= 1; d += 2) {
            eyes.add(hc.add(new V(d * 2.15, 0.65, 3.0)));
        }

        Part jaw =
                part(
                        "jaw",
                        head,
                        hc.add(new V(0, -2.0, 0.8)),
                        new V(0, -0.1, 1).norm(),
                        2.2,
                        0.5,
                        2.0,
                        0.08,
                        false);
        jaw.rootLen = 0.6;
        jaw.rootR = 0.4;
        jaw.seat = 0.6;
        jaw.ell(p(hc.add(new V(0, -2.3, 2.1))), 2.8, 0.9, 1.5);

        for (int i = 0; i < 4; i++) {
            String n = LEGS[i];
            int d = i % 2 == 0 ? 1 : -1;
            boolean front = i < 2;
            V hip =
                    front
                            ? new V(d * 4.8 * g, bodyY + 0.2, 5.2)
                            : new V(d * 4.8 * g, bodyY - 0.7, -6.6 * lenK);
            V knee = front ? new V(d * 9.6 * g, 3.6, 9.6) : new V(d * 7.8 * g, 3.0, -5.0 * lenK);
            V foot = front ? new V(d * 7.8 * g, 0, 14.2) : new V(d * 6.8 * g, 0, -9.0 * lenK);
            bent.put(n, new V[] {hip, knee, foot});
            V ua = knee.sub(hip).norm(), la = foot.sub(knee).norm();

            double ur = front ? 1.65 : 1.75, lr = front ? 1.45 : 1.55;
            Part up = part(n + "_upper", body, hip, ua, ur + 0.35, 0.7, ur + 0.5, 0.08, false);
            up.rootLen = 1.0;
            up.rootR = 0.5;
            up.seat = 0.6;
            up.cap(p(hip.add(ua.mul(0.4))), p(knee), ur + 0.2, ur);

            Part lo = part(n + "_lower", up, knee, la, lr + 0.3, 0.65, lr + 0.45, 0.06, false);
            lo.rootLen = 0.7;
            lo.rootR = 0.4;
            lo.seat = 0.5;
            lo.sole = true;
            lo.ell(p(knee), lr + 0.25, lr + 0.25, lr + 0.25);
            lo.cap(p(knee.add(la.mul(0.4))), p(foot.add(new V(0, 1.0, 0))), lr + 0.05, lr - 0.05);
            lo.ell(p(foot.add(new V(0, 0.9, 0.8))), 1.9, 1.0, 2.0);

            double clawLen = front ? 3.2 : 2.2;
            for (int t = -1; t <= 1; t++) {
                V c0 = foot.add(new V(t * 1.05, 0.95, 1.2));
                V c1 = c0.add(new V(-d * 0.25 + t * 0.15, 0.0, clawLen * 0.58));
                V c2 = c1.add(new V(-d * 0.35, -0.75, clawLen * 0.42));
                lo.cap(p(c0), p(c1), 0.72, 0.62);
                lo.cap(p(c1), p(c2), 0.62, 0.55);
            }
        }

        proportions =
                String.format("Sloth Titan size %.2f, girth %.2f, length %.2f", scale, girth, lenK);
        for (Part q : parts) if (q.parent != null && q.parent.parent == null) q.deep = 1.6 * scale;
        for (Part q : parts)
            q.holds = q.parent == null ? "back" : q.name.startsWith("leg_") ? "legs" : "head";
        grow(body, (int) Math.ceil((bodyY + 2) * scale), (int) Math.floor((bodyY - 3) * scale));
        if (!skin.corrupted) paintSloth();
    }

    private void paintSloth() {
        for (Part q : parts) {
            for (var e : q.blocks.entrySet()) {
                long k = e.getKey();
                double x = (kx(k) + 0.5) / S, y = (ky(k) - yShift + 0.5) / S, z = (kz(k) + 0.5) / S;
                double h = noise.fbm(x * 0.24, y * 0.24, z * 0.24, 2);
                String n;
                if (q.name.equals("head") || q.name.equals("jaw")) {
                    double dx = x - hc.x(), dy = y - hc.y(), dz = z - hc.z();
                    double ax = Math.abs(dx);
                    boolean onFace =
                            (q.name.equals("jaw") && dz > 0.6)
                                    || (dz > 0.8 && ax < 4.4 && dy > -3.4 && dy < 2.2);
                    boolean onBrow = dz > 1.2 && ax < 1.8 && dy >= 1.4 && dy < 2.7;
                    boolean isEye = false;
                    for (V ey : eyes) {
                        if (Math.abs(x - ey.x()) < 0.82 && Math.abs(y - ey.y()) < 0.82 && dz > 1.8)
                            isEye = true;
                    }
                    boolean eyePatch =
                            dz > 1.2
                                    && ax >= 1.3
                                    && ax <= 4.1
                                    && Math.abs((dy - 0.55) + (ax - 2.15) * 0.42) < 0.95;
                    boolean isNose = dz > 2.6 && ax < 1.15 && dy > -1.15 && dy < 0.05;
                    boolean isSmile =
                            dz > 2.4 && ax < 2.3 && Math.abs(dy - (-1.75 + ax * ax * 0.14)) < 0.28;
                    if (isEye || isNose) n = "Wood_Burnt_Trunk_Full";
                    else if (isSmile || eyePatch) n = "Wood_Oak_Trunk_Full";
                    else if (onFace || onBrow) n = "Rock_Sandstone";
                    else n = "Wood_Oak_Trunk_Full";
                } else if (q.name.endsWith("_lower")
                        && z > (q.name.contains("1") ? 15.6 : -7.6)
                        && y < 2.3) {
                    n = "Rock_Chalk";
                } else {
                    boolean chestBelly =
                            (q.name.equals("body") || q.name.equals("neck"))
                                    && (y < bodyY - 1.2
                                            || (z > 4.2 && y < bodyY + 1.0 && Math.abs(x) < 3.6));
                    if (chestBelly) n = h < 0.55 ? "Rock_Sandstone" : "Wood_Dry_Trunk_Full";
                    else n = h < 0.78 ? "Wood_Oak_Trunk_Full" : "Wood_Dry_Trunk_Full";
                }
                e.setValue(n);
            }
        }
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
        return side > 0 ? "leg_l1_lower" : "leg_r1_lower";
    }

    @Override
    public double belly() {
        return (bodyY - 4.4) * scale;
    }

    @Override
    public double back() {
        return (bodyY + 4.8) * scale;
    }

    @Override
    public double halfL() {
        return 12.0 * lenK;
    }

    @Override
    public double halfW() {
        return 6.4 * girth;
    }

    @Override
    public int reach() {
        return (int) (24 * scale) + 6;
    }
}
