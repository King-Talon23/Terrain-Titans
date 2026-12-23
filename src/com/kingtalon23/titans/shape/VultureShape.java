package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.List;
import java.util.Random;

public final class VultureShape extends TitanShape {
    static final int PLATES = 3;
    static final double BODY = 25;

    private final double long0,
            deep,
            broad,
            mesaR,
            mesaH,
            wrist,
            tipBack,
            root,
            hand,
            thick,
            feather,
            fanLong,
            fanWide;
    private final double[] cut = new double[PLATES + 1];
    private final double[][] fingers;
    private final double wingY = BODY + 4.6;
    private V headAt, beakAt, eyeAt;

    public VultureShape(TitanSkin skin, long seed, double scale, String cls) {
        this(TitanSpecies.VULTURE, skin, seed, scale, cls);
    }

    public static VultureShape driftwing(TitanSkin skin, long seed, double scale, String cls) {
        return new VultureShape(TitanSpecies.of("driftwing"), skin, seed, scale, cls);
    }

    private VultureShape(TitanSpecies kind, TitanSkin skin, long seed, double scale, String cls) {
        super(kind, skin, seed, scale, cls);
        final double s = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 41);
        boolean drift = kind.id().equals("driftwing");
        long0 = lerp(r, 14, 16.5);
        deep = lerp(r, drift ? 5.6 : 7.4, drift ? 6.8 : 8.6);
        broad = lerp(r, 7.8, 9.2);
        mesaR = lerp(r, 6.2, 7.4);
        mesaH = lerp(r, drift ? 2.4 : 4.2, drift ? 3.4 : 6.2);
        root = broad + 0.8;
        hand = lerp(r, drift ? 30 : 23, drift ? 34 : 26);
        wrist = lerp(r, 10, 13);
        tipBack = lerp(r, 2, 8);
        thick = lerp(r, 3.0, 3.6);
        feather = lerp(r, 3.5, 4.4);
        Random rv = new Random(seed * 0x9E3779B97F4A7C15L + 4101);
        fanLong = lerp(r, 13, 17);
        fanWide = lerp(r, 7, 9.5) * lerp(rv, 0.85, 1.25);
        double arm = lerp(r, 14.5, 16.5), fore = lerp(r, 15.5, 18);
        cut[0] = root;
        cut[1] = root + arm;
        cut[2] = cut[1] + fore;
        cut[3] = cut[2] + hand;
        double neck = lerp(r, 6.4, 8.2),
                leg = lerp(r, 0.94, 1.08),
                hd = lerp(r, 0.92, 1.1),
                ruff = lerp(r, 0.9, 1.15) * lerp(rv, 0.78, 1.4);
        int ruffs = 7 + rv.nextInt(5);
        final boolean longNeck = rv.nextBoolean(), bigRuff = rv.nextBoolean();
        neck *= longNeck ? 1.35 : 0.72;
        ruff *= bigRuff ? 1.45 : 0.68;
        final double nt = longNeck ? 0.78 : 1.35;
        int crown = rv.nextInt(3);
        double crownA = lerp(rv, 0, Math.PI * 2),
                crownD = lerp(rv, 0.2, 0.55),
                crownH = lerp(rv, 0.8, 1.3);
        int nf = 5 + rv.nextInt(3);
        fingers = new double[nf][];
        double wx = cut[2] + 2, wz = lead(cut[2]) - 3.5;
        for (int i = 0; i < nf; i++) {
            double u = i / (nf - 1.0),
                    a =
                            Math.toRadians(
                                    KinematicRig.lerp(8, -62, Math.pow(u, 0.95))
                                            - 2 * tipBack * 0.5),
                    l = hand * KinematicRig.lerp(0.99, 0.82, u) - (i == 0 ? 1.5 : 0),
                    from = wz - 1.9 * i;
            fingers[i] =
                    new double[] {
                        wx, from, wx + Math.cos(a) * l, from + Math.sin(a) * l, 1.75, 1.2
                    };
        }
        variety =
                String.format(
                        (longNeck ? "long thin neck" : "short thick neck")
                                + ", "
                                + (bigRuff ? "big" : "small")
                                + " ruff %.2f of %d, %d finger feathers, tail fan %.1f wide, mesa"
                                + " %s",
                        ruff,
                        ruffs,
                        nf,
                        fanWide,
                        crown == 0
                                ? "flat"
                                : crown == 1 ? "with a second butte" : "with a long ledge");
        proportions =
                String.format(
                        "%.0f across its wings, body %.0f long, %.0f wide and %.0f deep, mesa %.0f"
                                + " across and %.1f high, neck %.1f, legs %.2f, head %.2f, feathers"
                                + " %.1f wide, tail %.0f",
                        2 * cut[3],
                        2 * long0,
                        2 * broad,
                        2 * deep,
                        2 * mesaR,
                        mesaH,
                        2 * neck,
                        leg,
                        hd,
                        feather,
                        fanLong);

        Part body = part("body", null, new V(0, BODY, 0), null, 0, 0, 0, 1.1, true);
        body.ell(p(0, BODY, 0), broad, deep, long0);
        body.ell(p(0, BODY - 1.4, long0 * 0.5), broad * 0.96, deep * 0.98, long0 * 0.52);
        body.ell(p(0, BODY + 0.8, -long0 * 0.62), broad * 0.66, deep * 0.62, long0 * 0.62);
        for (int d = -1; d <= 1; d += 2)
            body.ell(p(d * (broad - 1.6), wingY - 0.6, 1.5), 3.4, 3.4, 8.2);
        double top = BODY + deep - 1.6;
        body.prims.add(
                Prim.form(
                        new V(0, (top + mesaH / 2) * s, -1.5 * s),
                        new V((mesaR + 3) * s, (mesaH / 2 + 2.5) * s, (mesaR + 4) * s),
                        (bx, by, bz) -> mesa(bx / s, by / s, bz / s, top) * s));
        {
            double cx = Math.cos(crownA) * mesaR * crownD,
                    cz = -1.5 + Math.sin(crownA) * mesaR * crownD,
                    base = top + mesaH;
            if (crown == 1)
                body.ell(p(cx, base + 1.4 * crownH, cz), mesaR * 0.45, 2.6 * crownH, mesaR * 0.5);
            else if (crown == 2)
                body.ell(
                        p(cx * 0.5, base + 0.9 * crownH, cz),
                        mesaR * 0.62,
                        1.7 * crownH,
                        mesaR * 0.3);
        }
        int lumps = 3 + r.nextInt(3);
        for (int i = 0; i < lumps; i++) {
            double a = lerp(r, 0, Math.PI * 2), d = lerp(r, 0.8, 1.0);
            body.ell(
                    p(
                            Math.cos(a) * broad * 0.7,
                            BODY + lerp(r, 2, 5),
                            Math.sin(a) * long0 * 0.75 * d),
                    lerp(r, 2, 3.2),
                    lerp(r, 1.6, 2.6),
                    lerp(r, 2, 3.2));
        }

        for (int d = -1; d <= 1; d += 2)
            body.ell(p(d * (broad - 1.5), BODY + 6.6, long0 * 0.16), 3.3, 3.2, 6.4);
        V at = new V(0, BODY + 1.4, long0 * 0.5 + 6.0), ax = new V(0, 0.52, 0.85).norm();
        for (int i = 0; i < ruffs; i++) {
            double a = i * Math.PI * 2 / ruffs;
            body.ell(
                    p(
                            Math.cos(a) * 3.9 * ruff,
                            at.y() - 1.2 + Math.sin(a) * 3.5 * ruff + 0.2,
                            at.z() - 1.4 - Math.sin(a) * 1.8),
                    2.1,
                    2.1,
                    2.0);
        }
        Part up = body;
        for (int i = 0; i < 2; i++) {
            Part q =
                    part(
                            "neck_" + (i + 1),
                            up,
                            at,
                            ax,
                            i == 0 ? 2.1 : 1.8,
                            1.3,
                            i == 0 ? 4.2 : 3.6,
                            0.35,
                            false);
            q.rootLen = 1.2;
            q.rootR = 0.25;
            q.seat = 0.35;
            V end = at.add(ax.mul(neck));
            q.cap(at.add(ax.mul(2.0)), end, (i == 0 ? 2.9 : 2.45) * nt, (i == 0 ? 2.5 : 2.2) * nt);
            up = q;
            at = end;
            ax = i == 0 ? new V(0, 0.62, 0.78).norm() : ax;
        }
        Part head = part("head", up, at, new V(0, 0.35, 0.94).norm(), 1.7, 1.2, 3.6, 0.3, false);
        head.rootLen = 1.0;
        head.rootR = 0.2;
        head.seat = 0.3;
        headAt = at.add(new V(0, 1.7 * hd, 4.0 * hd));
        head.ell(p(headAt), 3.3 * hd, 3.1 * hd, 4.1 * hd);
        head.ell(p(headAt.add(new V(0, 1.9 * hd, 1.4 * hd))), 3.0 * hd, 1.3 * hd, 2.6 * hd);
        beakAt = headAt.add(new V(0, -0.5 * hd, 3.0 * hd));
        head.cap(p(beakAt), p(beakAt.add(new V(0, 0.1, 4.6 * hd))), 2.0 * hd, 1.5 * hd);
        head.cap(
                p(beakAt.add(new V(0, 0.1, 4.6 * hd))),
                p(beakAt.add(new V(0, -2.9 * hd, 6.0 * hd))),
                1.5 * hd,
                0.75);
        head.cap(
                p(beakAt.add(new V(0, -1.5 * hd, 0.6))),
                p(beakAt.add(new V(0, -1.6 * hd, 3.8 * hd))),
                1.4 * hd,
                0.8);
        eyeAt = headAt.add(new V(2.9 * hd, 0.8 * hd, 1.7 * hd));

        for (int d = -1; d <= 1; d += 2) {
            Part in = body;
            for (int i = 0; i < PLATES; i++) {
                double x0 = cut[i], x1 = cut[i + 1], z0 = lead(x0), mid = z0 - 5.2;
                Part q =
                        part(
                                "wing_" + (d > 0 ? "l" : "r") + "_" + (i + 1),
                                in,
                                new V(d * x0, wingY, mid),
                                new V(d, 0, 0),
                                i == 0 ? 1.9 : 1.5,
                                1.1,
                                i == 0 ? 2.6 : 2.0,
                                0.3,
                                i == 0);
                final int me = i, to = d;
                double far = i == PLATES - 1 ? x1 + 3 : x1 + 1;
                q.prims.add(
                        Prim.form(
                                new V(d * (x0 + far) / 2 * s, wingY * s, -3 * s),
                                new V((far - x0) / 2 * s + 2, 5 * s, 26 * s),
                                this::wing));
                q.only =
                        (x, y, z) ->
                                x * to > 0
                                        && plate(x / s) == me
                                        && !(me == PLATES - 1 && rear(x / s, z / s));
                q.neckWide = (i == 0 ? 5.0 : 4.2) * s;
                q.rootLen = 1.0;
                q.rootR = 0.2;
                q.seat = i == 0 ? 1.0 : 0.1;
                q.tallest = (int) Math.round(3 * Math.sqrt(s)) + 1;
                in = q;
            }
            double xr = cut[2] + 3.4, zr = fingers[4][1] - 0.6;
            final int to = d;
            Part q =
                    part(
                            "wing_" + (d > 0 ? "l" : "r") + "_" + (PLATES + 1),
                            in,
                            new V(d * xr, wingY, zr),
                            new V(d, 0, 0),
                            1.3,
                            1.0,
                            1.8,
                            0.3,
                            false);
            q.prims.add(
                    Prim.form(
                            new V(d * (xr + cut[3]) / 2 * s, wingY * s, (zr - 8) * s),
                            new V((cut[3] - xr) / 2 * s + 2, 4 * s, 15 * s),
                            this::wing));
            q.only = (x, y, z) -> x * to > 0 && plate(x / s) == PLATES - 1 && rear(x / s, z / s);
            q.neckWide = 2.6 * s;
            q.rootLen = 0.8;
            q.rootR = 0.2;
            q.seat = 0.1;
            q.tallest = (int) Math.round(3 * Math.sqrt(s)) + 1;
        }

        V back = new V(0, 0.06, -1).norm(), tj = new V(0, BODY + 1.6, -long0 * 0.62 - 5.4);
        Part tail = part("tail", body, tj, back, 2.4, 1.4, 4.6, 0.3, false);
        tail.rootLen = 1.5;
        tail.rootR = 0.4;
        tail.seat = 0.5;
        tail.prims.add(
                Prim.form(
                        new V(0, tj.y() * s, (tj.z() - fanLong / 2) * s),
                        new V((fanWide + 2) * s, 4 * s, (fanLong / 2 + 3) * s),
                        (bx, by, bz) -> fan(bx / s, by / s, bz / s, tj) * s));
        tailAt = tj;

        for (int d = -1; d <= 1; d += 2) {
            String sd = d > 0 ? "l" : "r";
            V down = new V(0, -1, 0);
            double ankle = 3.4, hipY = BODY - 5.2, heelY = ankle + 8.6 * leg;
            V hip = new V(d * 4.9, hipY, 0.5),
                    heel = new V(d * 5.4, heelY, -3.4),
                    ank = new V(d * 5.6, ankle, 0.8);
            V ta = heel.sub(hip).norm(), sa = ank.sub(heel).norm();
            Part th = part("leg_" + sd + "_upper", body, hip, ta, 2.3, 1.2, 4.6, 0.5, false);
            th.rootLen = 1.4;
            th.rootR = 0.8;
            th.ell(p(hip.add(ta.mul(3.6))), 3.5, 3.6, 4.1);
            th.cap(p(hip.add(ta.mul(2.6))), p(heel.sub(ta.mul(0.6))), 3.4, 1.6);
            Part sh = part("leg_" + sd + "_lower", th, heel, sa, 1.4, 1.0, 2.3, 0.2, false);
            sh.rootLen = 0.6;
            sh.rootR = 0.1;
            sh.seat = 0.2;
            sh.cap(p(heel.add(sa.mul(1.6))), p(ank.sub(sa.mul(0.2))), 1.4, 1.35);
            Part ft = part("leg_" + sd + "_foot", sh, ank, down, 1.5, 0.9, 2.4, 0.2, false);
            ft.rootLen = 0.2;
            ft.rootR = 0.3;
            ft.seat = 0.1;
            ft.sole = true;
            ft.ell(p(ank.x(), 1.2, ank.z() + 0.4), 2.4, 1.8, 2.7);
            for (int i = -1; i <= 1; i++) {
                double a = Math.toRadians(i * 30 + d * 4),
                        l = i == 0 ? 6.4 : 5.4,
                        x = ank.x() + Math.sin(a) * l,
                        z = ank.z() + 0.6 + Math.cos(a) * l;
                ft.cap(p(ank.x() + Math.sin(a) * 1.4, 1.1, ank.z() + 1), p(x, 0.95, z), 1.3, 1.05);
                ft.cap(
                        p(x, 1.2, z),
                        p(x + Math.sin(a) * 2.1, 0.35, z + Math.cos(a) * 2.1),
                        0.95,
                        0.55);
            }
            ft.cap(p(ank.x(), 1.0, ank.z() - 1), p(ank.x(), 0.9, ank.z() - 3.9), 1.2, 0.95);
        }
        for (Part q : parts)
            q.holds =
                    q.parent == null
                            ? "back"
                            : q.name.startsWith("leg_")
                                    ? "legs"
                                    : q.name.startsWith("wing_")
                                            ? "arms"
                                            : q.name.equals("tail") ? "legs" : "head";
        grow(body, (int) Math.ceil((BODY + deep) * s), (int) Math.floor((BODY - deep * 0.6) * s));
    }

    private final V tailAt;

    private double mesa(double x, double y, double z, double foot) {
        double a = Math.atan2(x, z + 1.5),
                wide =
                        mesaR
                                * (1
                                        + 0.13
                                                * noise.fbm(
                                                        Math.cos(a) * 1.4 + 3,
                                                        2.2,
                                                        Math.sin(a) * 1.4,
                                                        2)),
                d = Math.hypot(x, (z + 1.5) * 0.86),
                h = y - foot;
        double scree = h < mesaH * 0.35 ? 1.9 * (1 - h / (mesaH * 0.35)) : 0,
                ledge = h > mesaH * 0.62 ? 0.5 : 0;
        return Math.max(
                d - wide - Math.min(2.4, scree) + (h < mesaH * 0.55 ? 0 : ledge), h - mesaH);
    }

    private double lead(double x) {
        double w = cut[2];
        if (x <= w) {
            double u = KinematicRig.clamp((x - root) / (w - root), 0, 1);
            return 8.2 + (wrist - 8.2) * u * u;
        }
        double u = (x - w) / hand;
        return wrist - (wrist * 0.15 + tipBack) * u * u;
    }

    private double trail(double x) {
        double u = (x - root) / (cut[2] + 4 - root), in = (x / feather) - Math.floor(x / feather);
        return -11.5
                - 1.6 * Math.sin(Math.PI * KinematicRig.clamp(u, 0, 1))
                + 1.1 * Math.pow(2 * Math.abs(in - 0.5), 2)
                + Math.max(0, 0.9 * (x - cut[2]));
    }

    private double across(double x, double z) {
        double a = lead(x), b = trail(x);
        return (a - z) / Math.max(1, a - b);
    }

    private double wing(double bx, double by, double bz) {
        double s = scale,
                x = Math.abs(bx / s),
                y = by / s,
                z = bz / s,
                u = across(x, z),
                out = cut[2] + 5;
        double flat = x < out ? Math.max(z - lead(x), trail(x) - z) : 1e9;
        if (x > cut[2] - 1) for (double[] f : fingers) flat = Math.min(flat, finger(f, x, z));
        double t =
                thick
                        * Math.max(0.42, 1 - 0.85 * KinematicRig.clamp(u, 0, 1))
                        * (x > cut[2] ? KinematicRig.lerp(0.82, 0.5, (x - cut[2]) / hand) : 1);
        double mid = wingY + 0.35 * (1 - u);
        return Math.max(flat, Math.abs(y - mid) - Math.max(t / 2, 0.8 / s)) * s;
    }

    private static double finger(double[] f, double x, double z) {
        double dx = f[2] - f[0],
                dz = f[3] - f[1],
                t = ((x - f[0]) * dx + (z - f[1]) * dz) / (dx * dx + dz * dz),
                u = KinematicRig.clamp(t, 0, 1);
        double w =
                f[4] * Math.sin(Math.PI * KinematicRig.clamp(0.28 + 0.62 * u, 0, 1))
                        + (f[5] - 1.0) * u;
        return Math.hypot(x - f[0] - u * dx, z - f[1] - u * dz) - w;
    }

    private boolean rear(double bx, double z) {
        double x = Math.abs(bx), a = 1e9, b = 1e9;
        if (x < cut[2] + 3.4) return false;
        for (int i = 0; i < fingers.length; i++) {
            double d = finger(fingers[i], x, z);
            if (i < 3) a = Math.min(a, d);
            else b = Math.min(b, d);
        }
        return b < a;
    }

    private int plate(double bx) {
        double x = Math.abs(bx);
        return x < cut[0] ? 0 : x < cut[1] ? 0 : x < cut[2] ? 1 : 2;
    }

    private double fan(double x, double y, double z, V from) {
        double l = from.z() - z,
                a = Math.atan2(x, Math.max(0.5, l + 6)),
                most = Math.atan2(fanWide, fanLong + 6),
                r = Math.hypot(x, l + 6) - 6,
                in = (a / most * 3.5 + 10) % 1;
        double end =
                fanLong * (1 - 0.1 * Math.abs(a / most))
                        - 1.3 * Math.pow(2 * Math.abs(in - 0.5), 2);
        return Math.max(
                Math.max(r - end, 1.2 - l),
                Math.max(
                        (Math.abs(a) - most) * Math.max(3, r + 6),
                        Math.abs(y - from.y() + 0.04 * l)
                                - Math.max(0.8 / scale, 1.15 - 0.03 * l)));
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(
                new UndergroundChamber.Way("breast", 0, -0.35, 1),
                new UndergroundChamber.Way("belly", 0, -1, 0.1),
                new UndergroundChamber.Way("back", 0, 1, 0));
    }

    @Override
    public int reach() {
        return (int) (cut[3] * scale) + 8;
    }

    @Override
    void planned() {
        for (Part q : parts)
            if (q.name.startsWith("wing_")
                    || q.name.equals("tail")
                    || q.name.startsWith("neck_")
                    || q.name.equals("head")
                    || q.name.startsWith("leg_"))
                for (long k : q.vox.keySet()) {
                    clear.add(key(kx(k), ky(k) + 1, kz(k)));
                }
    }

    @Override
    String paint(Part q, byte layer, int bx, int by, int bz, double u) {
        if (layer != TOP && layer != SIDE && layer != SUB) return null;
        double s = scale,
                x = (bx + 0.5) / s,
                y = (by - yShift + 0.5) / s,
                z = (bz + 0.5) / s,
                ax = Math.abs(x);
        if (q.name.startsWith("wing_")) {
            double c = across(ax, z);
            boolean under = !q.vox.containsKey(key(bx, by - 1, bz));
            if (ax > cut[2] + 4 || c > 0.47) {
                if (ax > cut[2] + 4) {
                    int at = 0;
                    double near = 1e9;
                    for (int i = 0; i < fingers.length; i++) {
                        double d = finger(fingers[i], ax, z);
                        if (d < near) {
                            near = d;
                            at = i;
                        }
                    }
                    double[] f = fingers[at];
                    double dx = f[2] - f[0],
                            dz = f[3] - f[1],
                            t = ((ax - f[0]) * dx + (z - f[1]) * dz) / (dx * dx + dz * dz);
                    return t > 0.9 ? skin.shaft(0) : dark(at);
                }
                return c > 0.9 ? skin.shaft(0) : dark((int) Math.floor(ax / feather));
            }
            if (under)
                return c < 0.1 ? skin.side.pick(0) : c > 0.4 ? skin.shaft(0) : skin.ruff.pick(0);
            return c < 0.12
                    ? skin.side.pick(0)
                    : c < 0.24 ? skin.side.pick(0.6) : c < 0.3 ? skin.side.pick(0) : skin.shaft(0);
        }
        if (q.name.equals("tail")) {
            double l = tailAt.z() - z,
                    a = Math.atan2(x, Math.max(0.5, l + 6)) / Math.atan2(fanWide, fanLong + 6),
                    in = (a * 3.5 + 10) % 1;
            return l > fanLong * 0.86
                    ? skin.shaft(0)
                    : l < 4 ? skin.side.pick(0) : dark((int) Math.floor(a * 3.5 + 10));
        }
        if (q.name.startsWith("neck_"))
            return skin.bare.pick(0.5 + 0.5 * noise.fbm(x * 0.3, y * 0.8 + z * 0.8, 4, 2));
        if (q.name.equals("head")) {
            if (z > beakAt.z() + 1.6)
                return z > beakAt.z() + 4.4 || y < beakAt.y() - 1.2
                        ? skin.eye.pick(0)
                        : skin.beak.pick(u);
            double e = Math.hypot(y - eyeAt.y(), z - eyeAt.z());
            if (ax > eyeAt.x() - 1.4 && e < 1.7)
                return e < 0.85 ? skin.eye.pick(0) : skin.iris.pick(u);
            return skin.bare.pick(u);
        }
        if (q.name.endsWith("_lower") || q.name.endsWith("_foot"))
            return q.sole && claw(x, z) ? skin.eye.pick(0) : skin.beak.pick(u);
        if (q.name.endsWith("_upper")) return skin.feather.pick(u);
        if (q.parent == null && layer != TOP) {
            double ry = y - (BODY + 1.8), rz = z - (long0 * 0.5 + 4.6);
            if (rz > -3.0 && Math.hypot(x, ry) < 7 && ry > -5.2) return skin.ruff.pick(u);
        }
        return null;
    }

    private String dark(int feather) {
        return skin.feather.pick((feather & 1) == 0 ? 0 : 0.999);
    }

    private boolean claw(double x, double z) {
        return Math.hypot(Math.abs(x) - 5.6, z - 1.4) > 6.3;
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        return true;
    }

    @Override
    public boolean marksThin() {
        return false;
    }
}
