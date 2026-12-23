package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class TortoiseShape extends TitanShape {
    public static final String[] LEGS = {"leg_l1", "leg_r1", "leg_l2", "leg_r2"};

    public final double L, W, rimY, topY, plate, craterZ, craterR, spill, belly;
    private final Map<String, V[]> bent = new HashMap<>();
    private final List<double[]> cells = new ArrayList<>();
    final List<double[]> pillars = new ArrayList<>();
    final V headAt;

    public TortoiseShape(TitanSkin skin, long seed, double scale, String cls) {
        this(TitanSpecies.TORTOISE, skin, seed, scale, cls);
    }

    public static TortoiseShape sewercroc(TitanSkin skin, long seed, double scale, String cls) {
        return new TortoiseShape(TitanSpecies.of("sewercroc"), skin, seed, scale, cls);
    }

    private TortoiseShape(TitanSpecies kind, TitanSkin skin, long seed, double scale, String cls) {
        super(
                kind,
                skin,
                seed,
                scale,
                cls == null
                        ? TitanHealthConfig.classFor(
                                (kind.id().equals("sewercroc") ? 28 : 40) * scale)
                        : cls);
        final double s = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 307);
        boolean croc = kind.id().equals("sewercroc");
        L = lerp(r, croc ? 24.5 : 19, croc ? 27.5 : 21.5);
        W = lerp(r, croc ? 9.8 : 15.5, croc ? 11.4 : 17);
        rimY = lerp(r, croc ? 6.6 : 9.5, croc ? 7.4 : 10.5);
        topY = rimY + lerp(r, croc ? 4.4 : 17, croc ? 5.2 : 21);
        plate = lerp(r, 8.4, 9.6);
        craterZ = lerp(r, -3, 1);
        craterR = croc ? 0 : lerp(r, 4.2, 5.2);
        spill = lerp(r, 0, 2 * Math.PI);
        belly = croc ? 3.2 : 4.2;
        for (int i = -6; i <= 6; i++)
            for (int j = -6; j <= 6; j++) {
                double cx = (i + 0.5 * (j & 1)) * plate * 1.04, cz = j * plate * 0.9;
                cx += lerp(r, -0.6, 0.6);
                cz += lerp(r, -0.6, 0.6);
                if (sq(cx / (W + 3)) + sq(cz / (L + 3)) < 1) cells.add(new double[] {cx, cz});
            }

        int want = croc ? 0 : 3 + r.nextInt(3);
        for (int tries = 0; tries < 200 && pillars.size() < want; tries++) {
            double a = lerp(r, 0, 2 * Math.PI),
                    rr = lerp(r, 0.36, 0.66),
                    px = Math.sin(a) * rr * W,
                    pz = Math.cos(a) * rr * L,
                    pr = lerp(r, 2.6, 3.8);
            if (pz > 0.55 * L && Math.abs(px) < 0.5 * W) continue;
            if (Math.hypot(px, pz - craterZ) < craterR + pr + 2.5) continue;
            boolean apart = true;
            for (double[] o : pillars) apart &= Math.hypot(px - o[0], pz - o[1]) > pr + o[2] + 3;
            if (!apart) continue;
            double foot = dome(px, pz) - 2.5, top = dome(px, pz) + lerp(r, 5, 11);
            pillars.add(new double[] {px, pz, pr, foot, top});
        }

        Part body = part("body", null, new V(0, rimY, 0), null, 0, 0, 0, 0.35, true);
        body.prims.add(
                Prim.form(
                        new V(0, (topY + belly) / 2 * s, 0),
                        new V((W + 3) * s + 2, (topY - belly) / 2 * s + 3, (L + 3) * s + 2),
                        (x, y, z) -> s * shell(x / s, y / s, z / s)));
        body.ell(p(0, rimY - 1.8, 0), W - 2.5, 4.4, L - 2.5);
        body.ell(p(0, rimY - 0.5, L - 3.5), 5.2, 4.0, 4.5);
        if (croc) {
            for (int i = 0; i < 7; i++)
                for (int d = -1; d <= 1; d += 2) {
                    double sz = -L * 0.72 + i * (L * 0.24);
                    body.cap(
                            p(d * 3.0, topY - 0.4, sz),
                            p(d * 3.2, topY + 2.6, sz - 1.4),
                            1.45,
                            0.55);
                }
        }

        for (int i = 0; i < 4; i++) {
            String n = LEGS[i];
            int d = i % 2 == 0 ? 1 : -1;
            boolean front = i < 2;
            double z = front ? L * 0.55 : -L * 0.55, x = d * W * 0.6;
            V hip = new V(x, rimY - 1.5, z),
                    elbow = new V(x + d * 3.2, rimY - 4.2, z + (front ? 1.6 : -1.2)),
                    foot = new V(x + d * 3.6, 0, z + (front ? 2.4 : -1.6));
            bent.put(n, new V[] {hip, elbow, foot});
            V ua = elbow.sub(hip).norm(), la = foot.sub(elbow).norm();
            Part up = part(n + "_upper", body, hip, ua, 2.8, 1.0, 3.4, 0.25, false);
            up.rootLen = 1.0;
            up.rootR = 0.6;
            up.seat = 0.6;
            up.cap(p(hip.add(ua.mul(1.0))), p(elbow), 3.6, 3.4);
            Part lo = part(n + "_lower", up, elbow, la, 2.7, 0.8, 3.2, 0.2, false);
            lo.rootLen = 0.8;
            lo.rootR = 0.4;
            lo.seat = 0.5;
            lo.sole = true;
            lo.cap(p(elbow.add(la.mul(1.0))), p(foot.add(new V(0, 1.2, 0))), 3.3, 3.6);
            lo.ell(p(foot.add(new V(0, 1.0, front ? 0.6 : -0.4))), 3.9, 1.5, 4.1);
        }

        V nb = new V(0, rimY - 1.2, L - 2.5);
        Part neck =
                part(
                        "neck",
                        body,
                        nb,
                        new V(0, croc ? 0.1 : 0.35, 1).norm(),
                        3.2,
                        1.0,
                        3.8,
                        0.2,
                        false);
        neck.rootLen = 1.0;
        neck.rootR = 0.6;
        neck.seat = 0.8;
        V ne = nb.add(new V(0, croc ? 0.8 : 3.6, croc ? 6.2 : 8.0));
        neck.cap(p(nb.add(new V(0, 0.4, 1.0))), p(ne), croc ? 4.4 : 3.4, croc ? 4.0 : 3.0);
        Part head = part("head", neck, ne, new V(0, 0.05, 1).norm(), 2.8, 0.8, 3.4, 0.15, false);
        head.rootLen = 0.8;
        head.rootR = 0.5;
        head.seat = 0.6;
        headAt = ne.add(new V(0, croc ? 0.6 : 1.4, croc ? 4.8 : 4.4));
        if (croc) {
            head.ell(headAt, 4.6, 2.8, 5.2);
            head.cap(
                    p(headAt.add(new V(0, 0.4, 3.0))),
                    p(headAt.add(new V(0, -0.2, 13.8))),
                    3.5,
                    2.2);
            head.cap(
                    p(headAt.add(new V(0, -1.6, 2.4))),
                    p(headAt.add(new V(0, -1.8, 12.8))),
                    3.0,
                    1.8);
            for (int d = -1; d <= 1; d += 2) {
                head.ell(p(headAt.add(new V(d * 3.0, 2.2, 1.2))), 1.4, 1.3, 1.8);
                for (int t = 0; t < 4; t++) {
                    head.cap(
                            p(headAt.add(new V(d * (2.6 - t * 0.22), -0.7, 5.0 + t * 2.2))),
                            p(headAt.add(new V(d * (2.6 - t * 0.22), -1.7, 5.0 + t * 2.2))),
                            0.65,
                            0.45);
                }
            }
        } else {
            head.ell(headAt, 4.0, 3.6, 5.0);
            head.ell(p(headAt.add(new V(0, 1.6, -0.8))), 3.4, 2.6, 3.6);
            head.cap(
                    p(headAt.add(new V(0, 0.8, 3.6))),
                    p(headAt.add(new V(0, -1.8, 6.4))),
                    2.0,
                    0.9);
            head.ell(p(headAt.add(new V(0, -1.9, 2.4))), 2.9, 1.5, 3.0);
        }

        Part tail =
                part(
                        "tail",
                        body,
                        new V(0, rimY - (croc ? 1.4 : 2.5), -L + 2),
                        new V(0, croc ? -0.15 : -0.5, -1).norm(),
                        1.8,
                        0.6,
                        2.2,
                        0.1,
                        false);
        if (croc) {
            tail.cap(p(new V(0, rimY - 1.2, -L + 1)), p(new V(0, rimY - 2.6, -L - 10)), 4.2, 2.6);
            tail.cap(p(new V(0, rimY - 2.6, -L - 10)), p(new V(0, rimY - 3.6, -L - 21)), 2.6, 0.9);
            for (int i = 0; i < 5; i++) {
                double tz = -L - 2 - i * 3.6, ty = rimY - 0.8 - i * 0.45;
                tail.cap(p(0, ty, tz), p(0, ty + 2.4 - i * 0.2, tz - 1.2), 1.1, 0.45);
            }
        } else {
            tail.cap(p(new V(0, rimY - 2.5, -L + 1)), p(new V(0, rimY - 5.5, -L - 3)), 1.9, 0.8);
        }

        proportions =
                String.format(
                        "shell %.0f long, %.0f wide, %.0f high; plates %.1f; crater r %.1f at z"
                                + " %.1f; %d geyser pillars",
                        2 * L, 2 * W, topY, plate, craterR, craterZ, pillars.size());
        for (Part q : parts) if (q.parent != null && q.parent.parent == null) q.deep = 2.0 * s;
        for (Part q : parts)
            q.holds =
                    q.parent == null
                            ? "back"
                            : q.name.startsWith("leg_")
                                    ? "legs"
                                    : q.name.equals("tail") ? "back" : "head";
        grow(body, (int) Math.ceil((topY - 5) * s), (int) Math.floor((rimY + 1) * s));
        drips();
    }

    private static double sq(double v) {
        return v * v;
    }

    double dome(double x, double z) {
        double rr = Math.sqrt(sq(x / W) + sq(z / L));
        if (rr > 1.06) return Double.NEGATIVE_INFINITY;
        double u = Math.min(1, rr),
                h = rimY + (topY - rimY) * Math.pow(Math.max(0, 1 - Math.pow(u, 2.3)), 0.62);
        return h - (rr > 1 ? (rr - 1) * 14 : 0);
    }

    double seam(double x, double z) {
        double a = 1e9, b = 1e9;
        for (double[] c : cells) {
            double d = Math.hypot(x - c[0], z - c[1]);
            if (d < a) {
                b = a;
                a = d;
            } else if (d < b) b = d;
        }
        return (b - a) / 2;
    }

    double crater(double x, double y, double z) {
        return craterR <= 0
                ? 10
                : Math.sqrt(
                                sq(x / craterR)
                                        + sq((z - craterZ) / craterR)
                                        + sq((y - topY - 0.6) / 3.6))
                        - 1;
    }

    private double seamTop = Double.NaN;

    private double seamTop() {
        if (Double.isNaN(seamTop)) {
            double m = topY - 4;
            for (double[] p : pillars) m = Math.min(m, p[3]);
            seamTop = m;
        }
        return seamTop;
    }

    int pillar(double x, double y, double z) {
        for (int i = 0; i < pillars.size(); i++) {
            double[] p = pillars.get(i);
            if (y > p[3] - 0.5
                    && y < p[4] + 1
                    && Math.hypot(x - p[0], z - p[1]) < width(p, y) + 1.2) return i;
        }
        return -1;
    }

    private double width(double[] p, double y) {
        double t = KinematicRig.clamp((y - p[3]) / (p[4] - p[3]), 0, 1);
        return p[2] * (1.22 - 0.22 * t);
    }

    private double pillarD(double x, double y, double z) {
        double best = 1e9;
        for (double[] p : pillars) {
            double dx = x - p[0], dz = z - p[1], h = Math.hypot(dx, dz), a = Math.atan2(dx, dz);
            double w =
                    width(p, y)
                            + 0.45 * Math.sin(3 * a + p[0])
                            + 0.3 * Math.sin(5 * a + p[1] + 0.7 * y);
            double d = Math.max(Math.max(h - w, y - p[4]), p[3] - y);
            d = Math.max(d, -(Math.max(h - (p[2] - 1.3), p[4] - 0.8 - y)));
            if (h < 0.9) d = Math.max(d, 0.9 - h);
            best = Math.min(best, d);
        }
        return best;
    }

    private double shell(double x, double y, double z) {
        double pd = pillarD(x, y, z), sd = shell0(x, y, z);
        return Math.min(pd, sd);
    }

    private double shell0(double x, double y, double z) {
        double top = dome(x, z);
        if (top == Double.NEGATIVE_INFINITY) return 2;
        double rr = Math.sqrt(sq(x / W) + sq(z / L));
        double low = rimY - 1.2 - 1.6 * Math.max(0, rr - 0.85) / 0.21;
        double sm = seam(x, z), groove = sm < 0.7 && rr < 0.97 ? 1.0 : 0;
        double bump = 0.9 * Math.min(1, sm / (plate * 0.35));
        double d = Math.max(y - (top - groove + bump), low - y);
        if (rr > 0.86 && y < rimY + 0.5 && Math.abs(z) > L * 0.86 && Math.abs(x) < W * 0.42)
            d = Math.max(d, 0.6);
        if (craterR > 0) {
            d = Math.max(d, -crater(x, y, z) * craterR);
            if (Math.hypot(x, z - craterZ) < 1.6 && y > topY - 7)
                d = Math.max(d, 1.6 - Math.hypot(x, z - craterZ));
        }
        return d;
    }

    boolean turf(double x, double z) {
        double h = (dome(x, z) - rimY) / (topY - rimY);
        long c =
                Noise.mix(
                        seed * 53
                                + Math.floorDiv((long) Math.floor(x + 100), 5) * 1000003L
                                + Math.floorDiv((long) Math.floor(z + 100), 5));
        return Math.floorMod(c, 100) < 20 + 55 * h;
    }

    private void drips() {
        if (skin.tip.isEmpty()) return;
        Map<Long, String> all = new HashMap<>();
        for (Part q : parts) all.putAll(q.blocks);
        Part body = parts.get(0);
        for (long k : List.copyOf(body.blocks.keySet())) {
            int x = kx(k), y = ky(k), z = kz(k);
            if (all.containsKey(key(x, y - 1, z)) || all.containsKey(key(x, y - 2, z)) || y < 3)
                continue;
            double py = (y - yShift + 0.5) / scale;
            if (py < rimY - 3 || Math.floorMod(Noise.mix(seed * 37 + k), 100) >= 26) continue;
            body.blocks.put(
                    key(x, y - 1, z), skin.tip.pick(Math.floorMod(Noise.mix(k), 100) / 100.0));
        }
    }

    public V[] bent(String leg) {
        V[] b = bent.get(leg), o = new V[3];
        for (int i = 0; i < 3; i++) o[i] = blocks(b[i]);
        return o;
    }

    V vent() {
        return blocks(new V(0, topY - 1, craterZ));
    }

    List<V> vents() {
        List<V> o = new ArrayList<>();
        for (double[] p : pillars) o.add(blocks(new V(p[0], p[4] - 0.5, p[1])));
        return o;
    }

    private V blocks(V v) {
        return new V(v.x() * scale, v.y() * scale + yShift, v.z() * scale);
    }

    public V ventFromJoint() {
        V v = vent(), j = joint(parts.get(0));
        return new V(v.x() - j.x(), v.y() - j.y(), v.z() - j.z());
    }

    public List<V> ventsFromJoint() {
        V j = joint(parts.get(0));
        List<V> o = new ArrayList<>();
        for (V v : vents()) o.add(new V(v.x() - j.x(), v.y() - j.y(), v.z() - j.z()));
        return o;
    }

    public V beakFromHead() {
        V h = blocks(headAt.add(new V(0, -1.2, 6.2))),
                j =
                        joint(
                                parts.stream()
                                        .filter(p -> p.name.equals("head"))
                                        .findFirst()
                                        .orElseThrow());
        return new V(h.x() - j.x(), h.y() - j.y(), h.z() - j.z());
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(new UndergroundChamber.Way("vent", 0, 1, 0));
    }

    @Override
    public int reach() {
        return (int) (32 * scale) + 6;
    }

    @Override
    boolean stands(Part q, int x, int y, int z) {
        double s = scale, px = (x + 0.5) / s, py = (y - yShift + 0.5) / s, pz = (z + 0.5) / s;
        return q.parent == null
                && py > rimY + 4
                && crater(px, py, pz) > 0.9
                && !sinter(px, py, pz)
                && pillar(px, py - 1, pz) < 0;
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        return q.parent != null;
    }

    boolean sinter(double x, double y, double z) {
        if (crater(x, y, z) < 0.55) return true;
        double dx = x,
                dz = z - craterZ,
                a = Math.atan2(dx, dz),
                off = Math.abs(Math.atan2(Math.sin(a - spill), Math.cos(a - spill)));
        double fall = topY - y;
        return fall < 12 && off < 0.32 + 0.025 * fall + 0.06 * Math.sin(1.3 * fall);
    }

    @Override
    String paint(Part q, byte layer, int bx, int by, int bz, double u) {
        double s = scale, x = (bx + 0.5) / s, y = (by - yShift + 0.5) / s, z = (bz + 0.5) / s;
        if (skin.liveTerrain) {
            if (layer == CORE) return null;
            if (q.name.equals("head")) {
                for (int d = -1; d <= 1; d += 2) {
                    V e = headAt.add(new V(d * 3.6, 0.9, 1.6)), o = new V(x, y, z).sub(e);
                    if (o.len() < 0.9) return skin.eye.pick(0);
                    if (o.len() < 1.5 && y > e.y() - 0.2) return skin.iris.pick(0);
                }
                if (z > headAt.z() + 2.6 && y < headAt.y() + 1.2) return skin.beak.pick(u);
            } else if (q.name.startsWith("leg_") && q.name.endsWith("_lower") && y < 1.4)
                return skin.band.pick(u);
            return null;
        }
        if (layer == NECK) return skin.neck.pick(u);
        if (q.name.equals("head")) {
            if (layer == CORE) return null;
            if (kind.id().equals("sewercroc")) {
                for (int d = -1; d <= 1; d += 2) {
                    V e = headAt.add(new V(d * 3.0, 2.2, 1.8)), o = new V(x, y, z).sub(e);
                    if (o.len() < 1.1) return skin.eye.pick(0);
                }
                if (z > headAt.z() + 4.2
                        && y < headAt.y() - 0.5
                        && y > headAt.y() - 1.9
                        && Math.abs(x) > 1.7) return "Rock_Calcite";
                return y > headAt.y() + 0.6 ? skin.skull.pick(u) : skin.leg.pick(u);
            }
            for (int d = -1; d <= 1; d += 2) {
                V e = headAt.add(new V(d * 3.6, 0.9, 1.6)), o = new V(x, y, z).sub(e);
                if (o.len() < 0.9) return skin.eye.pick(0);
                if (o.len() < 1.5 && y > e.y() - 0.2) return skin.iris.pick(0);
            }
            if (z > headAt.z() + 2.6 && y < headAt.y() + 1.2) return skin.beak.pick(u);
            return y > headAt.y() + 1.6 ? skin.skull.pick(u) : skin.leg.pick(u);
        }
        if (q.name.startsWith("leg_")) {
            if (layer == CORE) return null;
            if (q.name.endsWith("_lower") && y < 1.4) return skin.band.pick(u);
            return Math.floorMod(
                                    Noise.mix(
                                            Math.round(x * 0.7) * 73856093L
                                                    ^ Math.round(y * 0.7) * 19349663L
                                                    ^ Math.round(z * 0.7) * 83492791L),
                                    5)
                            == 0
                    ? skin.band.pick(u)
                    : skin.leg.pick(u);
        }
        if (q.name.equals("neck") || q.name.equals("tail"))
            return layer == CORE ? null : skin.leg.pick(u);
        if (q.parent == null) {
            if (layer == CORE) return null;
            if (y < rimY - 1.6) return skin.belly.pick(u);
            double c = crater(x, y, z);
            if (craterR > 0 && Math.hypot(x, z - craterZ) < 2.6 && y > topY - 8)
                return skin.maw.pick(u);
            int pi = pillar(x, y, z);
            if (pi >= 0) {
                double[] p = pillars.get(pi);
                double h = Math.hypot(x - p[0], z - p[1]);
                if (h < 1.6 && y > p[4] - 3) return skin.maw.pick(u);
                if (y > p[4] - 1.6)
                    return h > width(p, y) - 1.3 ? skin.accent.pick(u) : skin.spots.pick(u);
                if (y > p[4] - 4
                        && Math.floorMod(Noise.mix(seed * 41 + bx * 7919L + by * 104729L + bz), 100)
                                < 35) return skin.ruff.pick(u);
                return skin.side.pick(u);
            }
            if (sinter(x, y, z)) return skin.accent.pick(u);
            double sm = seam(x, z), rr = Math.sqrt(sq(x / W) + sq(z / L));
            if (sm < 0.8 && rr < 0.97 && y < seamTop()) return skin.bare.pick(u);
            if ((sm > 1.5 && sm < 2.2 || sm > 3.2 && sm < 3.8) && rr < 0.95 && y > rimY + 3)
                return skin.spine.pick(u);
            boolean centre = sm > 2.9 && rr < 0.93 && y > rimY + 3;
            if (layer == TOP && y > rimY + 3 && turf(x, z)) return null;
            if (centre) return skin.scute.pick(u);
            if (layer == TOP) return skin.side.pick(u);
            if (y < rimY + 2.5) return skin.spots.pick(u);
        }
        return null;
    }
}
