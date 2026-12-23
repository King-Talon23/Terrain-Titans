package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class CrabShape extends TitanShape {
    public static final int PAIRS = 3;
    private static final double[] WAY = {56, 90, 124};

    private final Map<String, V[]> bent = new HashMap<>();
    private final Map<String, V[]> arms = new HashMap<>();
    public double hips, capY, capT, capRx, capRz, stemR, stemLow, clawL, clawR;
    private double lobe2, lobe3, ph2, ph3, tiltX, tiltZ;
    public final boolean ship;
    public double hl, hb, keelY, depth, holeX, holeR, mastX, mastH, mastLx, mastLz, lists;
    private final java.util.List<double[]> guns = new java.util.ArrayList<>();

    public CrabShape(TitanSkin skin, long seed, double scale, String cls) {
        this(TitanSpecies.CRAB, skin, seed, scale, cls);
    }

    public static CrabShape wreck(TitanSkin skin, long seed, double scale, String cls) {
        return new CrabShape(TitanSpecies.WRECK, skin, seed, scale, cls);
    }

    public static CrabShape scorpion(TitanSkin skin, long seed, double scale, String cls) {
        return new CrabShape(TitanSpecies.SCORPION, skin, seed, scale, cls);
    }

    public static CrabShape orebeetle(TitanSkin skin, long seed, double scale, String cls) {
        return new CrabShape(TitanSpecies.of("orebeetle"), skin, seed, scale, cls);
    }

    public static CrabShape cindercrab(TitanSkin skin, long seed, double scale, String cls) {
        return new CrabShape(TitanSpecies.of("cindercrab"), skin, seed, scale, cls);
    }

    private CrabShape(TitanSpecies kind, TitanSkin skin, long seed, double scale, String cls) {
        super(
                kind,
                skin,
                seed,
                scale,
                cls == null
                        ? TitanHealthConfig.classFor(
                                (kind == TitanSpecies.WRECK
                                                        || kind == TitanSpecies.SCORPION
                                                        || kind.id().equals("orebeetle")
                                                        || kind.id().equals("cindercrab")
                                                ? 26
                                                : 48)
                                        * scale)
                        : cls);
        ship = kind == TitanSpecies.WRECK;
        if (ship) {
            hull();
            return;
        }
        if (kind == TitanSpecies.SCORPION) {
            scorpionBody();
            return;
        }
        final double s = scale, thin = 0.82 / s;
        Random r = new Random(seed * 0x5DEECE66DL + 83);
        hips = lerp(r, 12.5, 14.2);
        double legs = lerp(r, 0.93, 1.1), thick = lerp(r, 0.92, 1.1);
        capRx = lerp(r, 14.5, 18);
        capRz = lerp(r, 12.5, 15.5);
        capT = lerp(r, 1.9, 2.6);
        capY = hips + lerp(r, 4.8, 5.8);
        stemR = lerp(r, 6.8, 8.2);
        stemLow = lerp(r, 2.6, 4.0);
        lobe2 = lerp(r, 0.03, 0.1);
        lobe3 = lerp(r, 0.02, 0.08);
        ph2 = lerp(r, 0, 6.3);
        ph3 = lerp(r, 0, 6.3);
        tiltX = lerp(r, -0.05, 0.05);
        tiltZ = lerp(r, -0.04, 0.04);
        boolean bigLeft = r.nextBoolean();
        double big = lerp(r, 1.08, 1.3), small = lerp(r, 0.74, 0.92);
        clawL = bigLeft ? big : small;
        clawR = bigLeft ? small : big;
        Random rv = new Random(seed * 0x9E3779B97F4A7C15L + 4404);
        double capK = lerp(rv, 0.85, 1.18),
                wavy = lerp(rv, 0.6, 3.2),
                dome = lerp(rv, 0.9, 1.7),
                oddClaw = lerp(rv, 0.9, 1.15);
        boolean isBeetle = kind.id().equals("orebeetle"), isCinder = kind.id().equals("cindercrab");
        capRx *= capK * (isBeetle ? 0.74 : 1.0);
        capRz *= capK * lerp(rv, 0.92, 1.08) * (isBeetle ? 1.18 : 1.0);
        capT *= dome * (isBeetle ? 2.2 : 1.0);
        lobe2 *= wavy;
        lobe3 *= wavy;
        if (isBeetle) {
            clawL = 0.68;
            clawR = 0.68;
        } else if (bigLeft) clawL *= oddClaw;
        else clawR *= oddClaw;
        variety =
                String.format(
                        "cap %.2f wide, %.2f thick, rim waves %.1f, big claw %.2f",
                        capK, dome, wavy, Math.max(clawL, clawR));

        Part body = part("body", null, new V(0, hips, 0), null, 0, 0, 0, 0.6, true);
        body.prims.add(
                Prim.form(
                        new V(0, (stemLow + capY) / 2 * s, 0),
                        new V(
                                stemR * 2 * s + 2,
                                ((capY - stemLow) / 2 + 3) * s + 2,
                                stemR * 2 * s + 2),
                        (x, y, z) -> s * stem(x / s, y / s, z / s)));
        body.prims.add(
                Prim.form(
                        new V(0, (capY + capT / 2) * s, 0),
                        new V(capRx * 1.3 * s + 2, (capT + 5) * s + 2, capRz * 1.3 * s + 2),
                        (x, y, z) -> s * cap(x / s, y / s, z / s)));
        if (isBeetle) {
            body.ell(
                    new V(0, (capY + 5.2) * s, -0.5 * s),
                    capRx * 0.88 * s,
                    7.6 * s,
                    capRz * 0.92 * s);
            V hornBase = new V(0, (capY + 2.2) * s, (capRz * 0.78) * s);
            V hornMid = new V(0, (capY + 6.8) * s, (capRz * 1.35) * s);
            V hornTip = new V(0, (capY + 14.5) * s, (capRz * 1.55) * s);
            body.cap(hornBase, hornMid, 3.1 * s, 2.2 * s);
            body.cap(hornMid, hornTip, 2.2 * s, 1.0 * s);
            for (int d = -1; d <= 1; d += 2)
                body.cap(
                        hornTip,
                        hornTip.add(new V(d * 3.2 * s, 3.0 * s, 1.8 * s)),
                        1.0 * s,
                        0.45 * s);
            double[][] ores = {
                {0, 11.8, -2},
                {-5.8, 9.5, -5.5},
                {5.8, 9.5, -5.5},
                {-5.2, 10.2, 4.2},
                {5.2, 10.2, 4.2}
            };
            for (double[] o : ores) {
                body.cap(
                        new V(o[0] * s, (capY + 5.5) * s, o[2] * s),
                        new V(o[0] * 1.25 * s, (capY + o[1] + 5.5) * s, o[2] * 1.15 * s),
                        2.3 * s,
                        0.85 * s);
            }
        } else if (isCinder) {
            for (int i = -2; i <= 2; i++)
                for (int j = -1; j <= 1; j++) {
                    body.cap(
                            new V(i * 4.5 * s, (capY + 1.5) * s, j * 5.0 * s),
                            new V(i * 5.6 * s, (capY + 7.5 - Math.abs(i) * 0.6) * s, j * 5.8 * s),
                            1.8 * s,
                            0.55 * s);
                }
        }

        for (int i = 0; i < PAIRS; i++)
            for (int d = -1; d <= 1; d += 2) {
                String n = leg(i, d);
                double a = Math.toRadians(WAY[i] + lerp(r, -3, 3)),
                        l = legs * (i == 1 ? 1.04 : i == 0 ? 0.98 : 0.95) * lerp(r, 0.98, 1.02),
                        up = Math.toRadians(lerp(r, 17, 21));
                V out = new V(d * Math.sin(a), 0, Math.cos(a)),
                        hip = new V(out.x() * stemR * 1.02, hips - 0.4, out.z() * stemR * 0.9);
                V ua = out.mul(Math.cos(up)).add(new V(0, Math.sin(up), 0)),
                        knee = hip.add(ua.mul(13.2 * l));
                double far = Math.hypot(knee.x(), knee.z()) + 5.2 * l;
                V tip = new V(out.x() * far, 0, out.z() * far), la = tip.sub(knee).norm();
                bent.put(n, new V[] {hip, knee, tip});
                Part th = part(n + "_upper", body, hip, ua, 1.7, 1.0, 2.6, 0.25, false);
                th.rootLen = 0.8;
                th.rootR = 0.35;
                th.seat = 0.5;
                V mid = hip.add(ua.mul(6.2 * l));
                th.cap(p(hip.add(ua.mul(1.6))), p(mid), 1.8 * thick, 2.25 * thick);
                th.cap(p(mid), p(knee.sub(ua.mul(0.2))), 2.25 * thick, 1.75 * thick);
                Part sh = part(n + "_lower", th, knee, la, 1.5, 0.9, 2.2, 0.2, false);
                sh.rootLen = 0.6;
                sh.rootR = 0.2;
                sh.seat = 0.35;
                sh.sole = true;
                V bend = knee.add(la.mul(6.5));
                sh.cap(p(knee.add(la.mul(1.1))), p(bend), 1.75 * thick, 1.85 * thick);
                sh.cap(p(bend), p(tip), 1.85 * thick, Math.max(0.85, thin));
            }

        for (int d = -1; d <= 1; d += 2) {
            String sd = d > 0 ? "l" : "r";
            double c = d > 0 ? clawL : clawR, k = 0.85 + 0.15 * c;
            V shoulder = new V(d * stemR * 0.5, hips + 1.4, stemR * 0.82),
                    ua = new V(d * 0.62, -0.04, 0.78).norm(),
                    elbow = shoulder.add(ua.mul(8.6 * k));
            V pa = new V(-d * 0.4, 0.0, 0.92).norm(), outer = new V(pa.z(), 0, -pa.x()).mul(d);
            double len = 5.4 * c, wide = 4.3 * c, deep = 1.9 * c;
            V mid = elbow.add(pa.mul(len)), front = mid.add(pa.mul(len * 0.82));
            V pin = front.add(outer.mul(wide * 0.5)).add(new V(0, 0.2 * c, 0)),
                    pinMid = front.add(pa.mul(4.4 * c)).add(outer.mul(wide * 0.62)),
                    pinTip = front.add(pa.mul(8.6 * c)).add(outer.mul(wide * 0.26));
            V fixBase = front.add(outer.mul(-wide * 0.4)),
                    fixMid = front.add(pa.mul(4.6 * c)).add(outer.mul(-wide * 0.62)),
                    fixTip = front.add(pa.mul(9.2 * c)).add(outer.mul(-wide * 0.3));
            arms.put(sd, new V[] {shoulder, elbow, pin, fixTip, pinTip});
            Part arm = part("arm_" + sd, body, shoulder, ua, 1.6, 0.9, 2.4, 0.2, false);
            arm.rootLen = 0.7;
            arm.rootR = 0.3;
            arm.seat = 0.5;
            arm.cap(p(shoulder.add(ua.mul(1.4))), p(elbow), 1.7 * k, 1.95 * k);
            Part claw = part("claw_" + sd, arm, elbow, pa, 1.6, 0.8, 2.2, 0.25, false);
            claw.rootLen = 0.6;
            claw.rootR = 0.3;
            claw.seat = 0.45;
            final V m0 = mid, a0 = pa, o0 = outer;
            final double l0 = len, w0 = wide, t0 = deep;
            claw.prims.add(
                    Prim.form(
                            m0.mul(s),
                            new V((l0 + w0) * s + 2, (t0 + 2) * s + 2, (l0 + w0) * s + 2),
                            (x, y, z) -> s * shelf(x / s, y / s, z / s, m0, a0, o0, l0, w0, t0)));
            claw.cap(
                    p(elbow.add(pa.mul(0.8)).add(new V(0, -0.3 * c, 0))),
                    p(mid.sub(pa.mul(len * 0.15)).add(new V(0, -0.2 * c, 0))),
                    2.5 * k,
                    2.2 * c);
            claw.cap(p(fixBase), p(fixMid), 1.75 * c, 1.45 * c);
            claw.cap(p(fixMid), p(fixTip), 1.45 * c, Math.max(0.75, thin));
            final V f0 = front, fb = fixBase;
            final double wd = wide;
            claw.only =
                    (x, y, z) -> {
                        double dx = x / s - f0.x(),
                                dz = z / s - f0.z(),
                                u = dx * a0.x() + dz * a0.z(),
                                w = dx * o0.x() + dz * o0.z();
                        return u < 0.9 || w < 0.05 * wd;
                    };
            Part pincer =
                    part(
                            "pincer_" + sd,
                            claw,
                            pin,
                            pinTip.sub(pin).norm(),
                            1.2,
                            0.7,
                            1.7,
                            0.15,
                            false);
            pincer.rootLen = 0.5;
            pincer.rootR = 0.2;
            pincer.seat = 0.35;
            pincer.cap(p(pin.add(pinMid.sub(pin).norm().mul(0.9))), p(pinMid), 1.6 * c, 1.4 * c);
            pincer.cap(p(pinMid), p(pinTip), 1.4 * c, Math.max(0.75, thin));
        }

        for (int d = -1; d <= 1; d += 2) {
            double x = d * (isBeetle ? 3.4 : lerp(r, 2.6, 3.6)),
                    z = capRz * (isBeetle ? 0.82 : 0.72),
                    y = isBeetle ? capY + 1.4 : top(x, z) - 0.8;
            V at = new V(x, y, z),
                    ax =
                            isBeetle
                                    ? new V(d * 0.25, 0.15, 0.95).norm()
                                    : new V(d * 0.12, 0.92, 0.37).norm();
            V end = at.add(ax.mul(isBeetle ? 1.4 : 5.2));
            Part e = part("eye_" + (d > 0 ? "l" : "r"), body, at, ax, 1.1, 0.6, 1.5, 0.05, false);
            e.rootLen = 0.4;
            e.rootR = 0.2;
            e.seat = 0.3;
            if (!isBeetle) e.cap(p(at.add(ax.mul(0.6))), p(end), 0.95, 0.85);
            e.ell(p(end.add(ax.mul(0.5))), 1.35, 1.25, 1.35);
        }
        proportions =
                String.format(
                        "cap %.0f wide, %.0f deep and %.1f thick, legs %.2f long, left claw %.2f,"
                                + " right claw %.2f",
                        2 * capRx, 2 * capRz, capT, legs, clawL, clawR);
        for (Part q : parts) if (q.parent != null) q.deep = 1.5 * s;
        for (Part q : parts)
            q.holds =
                    q.parent == null
                            ? "back"
                            : q.name.startsWith("leg_")
                                    ? "legs"
                                    : q.name.startsWith("eye_") ? "head" : "arms";
        grow(body, (int) Math.ceil((capY - 1.5) * s), (int) Math.floor((hips - 4) * s));
        drips();
    }

    private void scorpionBody() {
        final double s = scale, thin = 0.82 / s;
        Random r = new Random(seed * 0x5DEECE66DL + 613);
        hips = lerp(r, 9.2, 10.4);
        capY = hips + 4.4;
        capT = 2.6;
        capRx = 8.4;
        capRz = 14.2;
        stemR = 6.2;
        stemLow = 3.2;
        double legs = lerp(r, 0.92, 1.06), thick = lerp(r, 0.88, 1.04);
        clawL = lerp(r, 1.05, 1.22);
        clawR = lerp(r, 1.05, 1.22);

        Part body = part("body", null, new V(0, hips, 0), null, 0, 0, 0, 0.45, true);
        body.ell(p(0, hips + 1.4, 3.8), 7.6, 3.8, 9.2);
        body.ell(p(0, hips + 2.0, -3.5), 6.8, 3.6, 8.0);
        body.ell(p(0, hips + 2.2, -10.0), 5.0, 3.0, 5.4);
        V t0 = new V(0, hips + 2.8, -13.0);
        V t1 = new V(0, hips + 9.8, -17.8);
        V t2 = new V(0, hips + 18.8, -14.8);
        V t3 = new V(0, hips + 24.4, -6.2);
        V t4 = new V(0, hips + 24.8, 3.2);
        V stingerTip = new V(0, hips + 19.6, 8.6);
        body.cap(p(t0), p(t1), 3.6, 3.2);
        body.cap(p(t1), p(t2), 3.2, 2.8);
        body.cap(p(t2), p(t3), 2.8, 2.4);
        body.cap(p(t3), p(t4), 2.4, 2.9);
        body.ell(p(t4), 3.2, 2.8, 3.6);
        body.cap(p(t4), p(stingerTip), 1.9, 0.65);

        double[] zOff = {6.2, -0.5, -7.2};
        double[] angDeg = {54, 88, 122};
        for (int i = 0; i < PAIRS; i++)
            for (int d = -1; d <= 1; d += 2) {
                String n = leg(i, d);
                double a = Math.toRadians(angDeg[i]),
                        l = legs * (i == 1 ? 1.02 : 0.96),
                        up = Math.toRadians(18);
                V out = new V(d * Math.sin(a), 0, Math.cos(a));
                V hip = new V(d * 6.4, hips - 0.3, zOff[i]);
                V ua = out.mul(Math.cos(up)).add(new V(0, Math.sin(up), 0)),
                        knee = hip.add(ua.mul(10.8 * l));
                double far = Math.hypot(knee.x() - hip.x(), knee.z() - hip.z()) + 4.4 * l;
                V tip = new V(hip.x() + out.x() * far, 0, hip.z() + out.z() * far),
                        la = tip.sub(knee).norm();
                bent.put(n, new V[] {hip, knee, tip});
                Part th = part(n + "_upper", body, hip, ua, 1.4, 0.9, 2.2, 0.2, false);
                th.rootLen = 0.7;
                th.rootR = 0.3;
                th.seat = 0.45;
                th.cap(p(hip.add(ua.mul(1.3))), p(knee.sub(ua.mul(0.2))), 1.6 * thick, 1.5 * thick);
                Part sh = part(n + "_lower", th, knee, la, 1.3, 0.8, 1.9, 0.15, false);
                sh.rootLen = 0.5;
                sh.rootR = 0.2;
                sh.seat = 0.35;
                sh.sole = true;
                sh.cap(p(knee.add(la.mul(0.9))), p(tip), 1.5 * thick, Math.max(0.8, thin));
            }

        for (int d = -1; d <= 1; d += 2) {
            String sd = d > 0 ? "l" : "r";
            double c = d > 0 ? clawL : clawR, k = 0.9 + 0.12 * c;
            V shoulder = new V(d * 5.2, hips + 1.0, 10.6),
                    ua = new V(d * 0.58, -0.05, 0.81).norm(),
                    elbow = shoulder.add(ua.mul(8.2 * k));
            V pa = new V(-d * 0.36, 0.0, 0.93).norm(), outer = new V(pa.z(), 0, -pa.x()).mul(d);
            double len = 4.8 * c, wide = 3.4 * c, deep = 2.2 * c;
            V mid = elbow.add(pa.mul(len)), front = mid.add(pa.mul(len * 0.8));
            V pin = front.add(outer.mul(wide * 0.48)),
                    pinMid = front.add(pa.mul(4.0 * c)).add(outer.mul(wide * 0.6)),
                    pinTip = front.add(pa.mul(8.2 * c)).add(outer.mul(wide * 0.2));
            V fixBase = front.add(outer.mul(-wide * 0.4)),
                    fixMid = front.add(pa.mul(4.2 * c)).add(outer.mul(-wide * 0.58)),
                    fixTip = front.add(pa.mul(8.6 * c)).add(outer.mul(-wide * 0.22));
            arms.put(sd, new V[] {shoulder, elbow, pin, fixTip, pinTip});
            Part arm = part("arm_" + sd, body, shoulder, ua, 1.5, 0.9, 2.2, 0.18, false);
            arm.rootLen = 0.7;
            arm.rootR = 0.3;
            arm.seat = 0.45;
            arm.cap(p(shoulder.add(ua.mul(1.2))), p(elbow), 1.6 * k, 1.9 * k);
            Part claw = part("claw_" + sd, arm, elbow, pa, 1.5, 0.8, 2.0, 0.2, false);
            claw.rootLen = 0.6;
            claw.rootR = 0.3;
            claw.seat = 0.45;
            claw.ell(p(mid), wide * 0.95, deep, len * 1.15);
            claw.cap(p(fixBase), p(fixMid), 1.5 * c, 1.2 * c);
            claw.cap(p(fixMid), p(fixTip), 1.2 * c, Math.max(0.75, thin));
            Part pincer =
                    part(
                            "pincer_" + sd,
                            claw,
                            pin,
                            pinTip.sub(pin).norm(),
                            1.1,
                            0.7,
                            1.6,
                            0.12,
                            false);
            pincer.rootLen = 0.5;
            pincer.rootR = 0.2;
            pincer.seat = 0.35;
            pincer.cap(p(pin.add(pinMid.sub(pin).norm().mul(0.8))), p(pinMid), 1.4 * c, 1.15 * c);
            pincer.cap(p(pinMid), p(pinTip), 1.15 * c, Math.max(0.75, thin));
        }

        for (int d = -1; d <= 1; d += 2) {
            V at = new V(d * 2.4, hips + 3.2, 11.4), ax = new V(d * 0.1, 0.5, 0.86).norm();
            Part e = part("eye_" + (d > 0 ? "l" : "r"), body, at, ax, 0.8, 0.4, 1.2, 0.04, false);
            e.rootLen = 0.3;
            e.rootR = 0.15;
            e.seat = 0.25;
            e.ell(p(at.add(ax.mul(0.9))), 1.1, 1.0, 1.1);
        }
        proportions = String.format("tar scorpion legs %.2f, claws %.2f", legs, clawL);
        for (Part q : parts) if (q.parent != null) q.deep = 1.4 * s;
        for (Part q : parts)
            q.holds =
                    q.parent == null
                            ? "back"
                            : q.name.startsWith("leg_")
                                    ? "legs"
                                    : q.name.startsWith("eye_") ? "head" : "arms";
        grow(body, (int) Math.ceil((hips + 4.5) * s), (int) Math.floor((hips - 2.0) * s));
    }

    private void hull() {
        final double s = scale, thin = 0.82 / s;
        Random r = new Random(seed * 0x5DEECE66DL + 191);
        hl = lerp(r, 17, 19);
        hb = lerp(r, 7.3, 7.9);
        depth = lerp(r, 10.4, 11.2);
        keelY = lerp(r, 4.4, 5.0);
        hips = keelY + 1.2;
        stemLow = keelY;
        capY = keelY + depth;
        holeX = lerp(r, -2.5, 0.5);
        holeR = lerp(r, 3.4, 4.2);
        mastX = lerp(r, 5, 7);
        mastH = lerp(r, 9, 12);
        mastLx = lerp(r, -0.12, 0.22);
        mastLz = -lerp(r, 0.08, 0.25);
        lists = r.nextBoolean() ? 1 : -1;
        double legs = lerp(r, 0.95, 1.08), thick = lerp(r, 0.92, 1.08);
        boolean bigLeft = r.nextBoolean();
        double big = lerp(r, 1.1, 1.3), small = lerp(r, 0.78, 0.92);
        clawL = bigLeft ? big : small;
        clawR = bigLeft ? small : big;

        Part body = part("body", null, new V(0, hips, 0), null, 0, 0, 0, 0.3, true);
        double top = capY + 2;
        body.prims.add(
                Prim.form(
                        new V(0, (keelY + top) / 2 * s, 0),
                        new V((hl + 1) * s + 2, ((top - keelY) / 2 + 1) * s + 2, (hb + 1) * s + 2),
                        (x, y, z) -> s * hullAt(x / s, y / s, z / s, x, z)));
        V foot = new V(mastX, deck(mastX) - 1.5, 0),
                head = foot.add(new V(mastLx, 1, mastLz).norm().mul(mastH));
        body.cap(p(foot), p(head), 1.05, 0.8);
        V yard = foot.add(head.sub(foot).mul(0.68));
        body.cap(p(yard), p(yard.add(new V(0.15, -0.35, 1).norm().mul(lerp(r, 4, 6)))), 0.5, 0.42);
        V bow = new V(hl - 1.2, gun(hl - 1.2) - 0.8, 0);
        body.cap(
                p(bow),
                p(bow.add(new V(1, 0.42, lerp(r, -0.1, 0.1)).norm().mul(lerp(r, 3.5, 5)))),
                0.62,
                0.48);

        double[] along = {0.56, 0, -0.56}, splay = {0.5, 0.02, -0.46};
        for (int i = 0; i < PAIRS; i++)
            for (int d = -1; d <= 1; d += 2) {
                String n = leg(i, d);
                double x = along[i] * hl + lerp(r, -0.4, 0.4),
                        l = legs * (i == 1 ? 1.04 : 0.98) * lerp(r, 0.98, 1.02),
                        up = Math.toRadians(lerp(r, 16, 20));
                V out = new V(splay[i], 0, d).norm(), hip = new V(x, hips + 0.3, d * beam(x) * 0.7);
                V ua = out.mul(Math.cos(up)).add(new V(0, Math.sin(up), 0)),
                        knee = hip.add(ua.mul(8.6 * l));
                double kx = knee.x() + out.x() * 3.4 * l, kz = knee.z() + out.z() * 3.4 * l;
                V tip = new V(kx, 0, kz), la = tip.sub(knee).norm();
                bent.put(n, new V[] {hip, knee, tip});
                Part th = part(n + "_upper", body, hip, ua, 1.5, 1.0, 2.3, 0.2, false);
                th.rootLen = 0.8;
                th.rootR = 0.35;
                th.seat = 0.5;
                V mid = hip.add(ua.mul(4.2 * l));
                th.cap(p(hip.add(ua.mul(1.4))), p(mid), 1.5 * thick, 1.85 * thick);
                th.cap(p(mid), p(knee.sub(ua.mul(0.2))), 1.85 * thick, 1.45 * thick);
                Part sh = part(n + "_lower", th, knee, la, 1.3, 0.9, 2.0, 0.15, false);
                sh.rootLen = 0.6;
                sh.rootR = 0.2;
                sh.seat = 0.35;
                sh.sole = true;
                V bend = knee.add(la.mul(3.6));
                sh.cap(p(knee.add(la.mul(1.0))), p(bend), 1.45 * thick, 1.55 * thick);
                sh.cap(p(bend), p(tip), 1.55 * thick, Math.max(0.8, thin));
            }

        for (int d = -1; d <= 1; d += 2) {
            String sd = d > 0 ? "l" : "r";
            double c = d > 0 ? clawL : clawR, k = 0.85 + 0.15 * c;
            V shoulder = new V(d * 4.2, keelY + 2.6, beam(d * 4.2) * 0.72),
                    ua = new V(d * 0.32, -0.12, 0.94).norm(),
                    elbow = shoulder.add(ua.mul(6.6 * k));
            V pa = new V(-d * 0.34, 0.0, 0.94).norm(), outer = new V(pa.z(), 0, -pa.x()).mul(d);
            double len = 4.0 * c, wide = 3.0 * c, deep = 2.4 * c;
            V mid = elbow.add(pa.mul(len)), front = mid.add(pa.mul(len * 0.8));
            V pin = front.add(outer.mul(wide * 0.5)).add(new V(0, 0.3 * c, 0)),
                    pinMid = front.add(pa.mul(3.6 * c)).add(outer.mul(wide * 0.6)),
                    pinTip = front.add(pa.mul(7.0 * c)).add(outer.mul(wide * 0.22));
            V fixBase = front.add(outer.mul(-wide * 0.4)),
                    fixMid = front.add(pa.mul(3.8 * c)).add(outer.mul(-wide * 0.6)),
                    fixTip = front.add(pa.mul(7.6 * c)).add(outer.mul(-wide * 0.26));
            arms.put(sd, new V[] {shoulder, elbow, pin, fixTip, pinTip});
            Part arm = part("arm_" + sd, body, shoulder, ua, 1.4, 0.9, 2.1, 0.15, false);
            arm.rootLen = 0.7;
            arm.rootR = 0.3;
            arm.seat = 0.5;
            arm.cap(p(shoulder.add(ua.mul(1.3))), p(elbow), 1.45 * k, 1.75 * k);
            Part claw = part("claw_" + sd, arm, elbow, pa, 1.4, 0.8, 2.0, 0.2, false);
            claw.rootLen = 0.6;
            claw.rootR = 0.3;
            claw.seat = 0.45;
            final V m0 = mid, a0 = pa, o0 = outer;
            final double l0 = len, w0 = wide, t0 = deep;
            claw.prims.add(
                    Prim.form(
                            m0.mul(s),
                            new V((l0 + w0) * s + 2, (t0 + 2) * s + 2, (l0 + w0) * s + 2),
                            (x, y, z) -> s * palm(x / s, y / s, z / s, m0, a0, o0, l0, w0, t0)));
            claw.cap(p(elbow.add(pa.mul(0.7))), p(mid.sub(pa.mul(len * 0.2))), 2.0 * k, 2.3 * c);
            claw.cap(p(fixBase), p(fixMid), 1.55 * c, 1.3 * c);
            claw.cap(p(fixMid), p(fixTip), 1.3 * c, Math.max(0.75, thin));
            final V f0 = front;
            final double wd = wide;
            claw.only =
                    (x, y, z) -> {
                        double dx = x / s - f0.x(),
                                dz = z / s - f0.z(),
                                u = dx * a0.x() + dz * a0.z(),
                                w = dx * o0.x() + dz * o0.z();
                        return u < 0.9 || w < 0.05 * wd;
                    };
            Part pincer =
                    part(
                            "pincer_" + sd,
                            claw,
                            pin,
                            pinTip.sub(pin).norm(),
                            1.1,
                            0.7,
                            1.6,
                            0.12,
                            false);
            pincer.rootLen = 0.5;
            pincer.rootR = 0.2;
            pincer.seat = 0.35;
            pincer.cap(p(pin.add(pinMid.sub(pin).norm().mul(0.9))), p(pinMid), 1.45 * c, 1.25 * c);
            pincer.cap(p(pinMid), p(pinTip), 1.25 * c, Math.max(0.75, thin));
        }

        for (int d = -1; d <= 1; d += 2) {
            double x = holeX + d * lerp(r, 1.3, 1.8), z = beam(x) * 0.45, y = deck(x) - 2.6;
            V at = new V(x, y, z), ax = new V(d * 0.1, 0.8, 0.6).norm(), end = at.add(ax.mul(3.6));
            Part e = part("eye_" + (d > 0 ? "l" : "r"), body, at, ax, 0.9, 0.5, 1.3, 0.04, false);
            e.rootLen = 0.4;
            e.rootR = 0.2;
            e.seat = 0.3;
            e.cap(p(at.add(ax.mul(0.5))), p(end), 0.8, 0.72);
            e.ell(p(end.add(ax.mul(0.5))), 1.15, 1.05, 1.15);
        }
        for (double gx : new double[] {-7.2 + lerp(r, -0.6, 0.6), 7.2 + lerp(r, -0.6, 0.6)})
            for (int d = -1; d <= 1; d += 2) guns.add(new double[] {gx, d});
        proportions =
                String.format(
                        "hull %.0f long, %.0f wide and %.1f deep, mast %.0f, legs %.2f long, left"
                                + " claw %.2f, right claw %.2f",
                        2 * hl, 2 * hb, depth, mastH, legs, clawL, clawR);
        for (Part q : parts) if (q.parent != null) q.deep = 1.5 * s;
        for (Part q : parts)
            q.holds =
                    q.parent == null
                            ? "back"
                            : q.name.startsWith("leg_")
                                    ? "legs"
                                    : q.name.startsWith("eye_") ? "head" : "arms";
        grow(body, (int) Math.floor((capY - 3.2) * s), (int) Math.floor((keelY + 1) * s));
        fits();
        dress();
    }

    private double u(double x) {
        return x / hl;
    }

    public double beam(double x) {
        double u = u(x);
        return u > 0
                ? hb * Math.pow(Math.max(0, 1 - Math.pow(u, 2.4)), 0.75)
                : hb * Math.pow(Math.max(0, 1 - Math.pow(u, 6)), 0.5) * (1 - 0.12 * u * u);
    }

    public double keel(double x) {
        double u = Math.abs(u(x));
        return keelY + (x > 0 ? 2.8 : 1.4) * u * u * u;
    }

    public double gun(double x) {
        double u = u(x);
        return capY
                + 2.4 * u * u
                + (u > 0
                        ? 1.6 * u * u * u * u
                        : 2.2 * KinematicRig.ease(KinematicRig.clamp((-u - 0.55) / 0.2, 0, 1)));
    }

    double deck(double x) {
        return gun(x) - 1.1;
    }

    public double wide(double x, double y) {
        double t = KinematicRig.clamp((y - keel(x)) / (gun(x) - keel(x)), 0, 1);
        return beam(x) * Math.pow(t, 0.34) * (1 - 0.05 * Math.max(0, t - 0.75) / 0.25);
    }

    public boolean hole(double x, double y, double z) {
        double a = Math.atan2(y - deck(x), x - holeX),
                rr = holeR * (1 + 0.22 * noise.fbm(a * 1.3, 4.1, 0, 2));
        return Math.abs(x - holeX) < rr
                && z > -0.6
                && y > deck(x) - 2.6 + 0.8 * Math.max(0, (Math.abs(x - holeX) / rr) - 0.6);
    }

    public boolean torn(double x, double y, double z, double w) {
        if (z > 0 || -z < w - 1.1 || Math.abs(u(x)) > 0.8 || y < keel(x) + 2.5 || y > deck(x) - 0.4)
            return false;
        return noise.fbm(x * 0.16, y * 0.34, 7.3, 2) > 0.22;
    }

    boolean rib(int bx, double x, double y, double z) {
        return Math.floorMod(bx, 3) == 0 && (Math.abs(z) > wide(x, y) - 1.5 || y > deck(x) - 0.6);
    }

    private double hullAt(double x, double y, double z, double bx, double bz) {
        if (Math.abs(u(x)) > 1.05) return 1;
        double w = wide(x, y),
                d =
                        Math.max(
                                Math.max(Math.abs(z) - w, keel(x) - y),
                                Math.max(y - gun(x), (x < 0 ? -x - 0.97 * hl : x - hl)));
        d = Math.max(d, Math.min(y - deck(x), w - 1.0 - Math.abs(z)));
        if (d <= 0 && (hole(x, y, z) || torn(x, y, z, w)) && !rib((int) Math.floor(bx), x, y, z))
            return 0.5;
        return d;
    }

    private static double palm(
            double x,
            double y,
            double z,
            V mid,
            V along,
            V out,
            double len,
            double wide,
            double deep) {
        double dx = x - mid.x(),
                dy = y - mid.y(),
                dz = z - mid.z(),
                u = (dx * along.x() + dz * along.z()) / len,
                w = (dx * out.x() + dz * out.z()) / wide,
                h = dy / (0.5 * deep);
        return (Math.sqrt(u * u + w * w + h * h) - 1) * Math.min(Math.min(len, wide), 0.5 * deep);
    }

    private void fits() {
        Part body = parts.get(0);
        Map<Long, String> all = new HashMap<>();
        for (Part q : parts) all.putAll(q.blocks);
        double s = scale;
        for (int gi = 0; gi < guns.size(); gi++) {
            double[] g = guns.get(gi);
            double x = g[0], d = g[1], y = deck(x) - 2.0;
            int bx = (int) Math.floor(x * s), by = (int) Math.floor(y * s + yShift), dz = (int) d;
            int z0 = (int) Math.floor(d * (wide(x, y) - 1.2) * s);
            for (int i = 0; i < 2; i++) {
                long k = key(bx, by, z0 + dz * i);
                body.blocks.put(k, "Metal_Goblin_Iron");
                all.put(k, "Metal_Goblin_Iron");
            }
            int zl = z0 + 2 * dz;
            for (int ax = -1; ax <= 1; ax++)
                for (int ay = -1; ay <= 1; ay++) {
                    long k = key(bx + ax, by + ay, zl);
                    body.blocks.remove(k);
                    body.vox.remove(k);
                    all.remove(k);
                }
            Part lid =
                    part(
                            "port_" + gi,
                            body,
                            new V(
                                    (bx + 0.5) / s,
                                    (by + 2 - yShift) / s,
                                    (zl + (dz > 0 ? 0 : 1)) / s),
                            new V(dz, 0, 0),
                            0.5,
                            0.5,
                            0,
                            0,
                            false);
            lid.spare = true;
            lid.holds = "back";
            lid.deep = 0;
            for (int ax = -1; ax <= 1; ax++)
                for (int ay = -1; ay <= 1; ay++) {
                    long k = key(bx + ax, by + ay, zl);
                    String b = ax == 0 && ay == 0 ? "Wood_Darkwood_Planks" : "Wood_Redwood_Planks";
                    lid.blocks.put(k, b);
                    lid.vox.put(k, SIDE);
                    all.put(k, b);
                }
            for (int i = 0; i < 2; i++) {
                long k = key(bx, by + 1, z0 + (int) d * (i + 1));
                if (body.blocks.containsKey(k)
                        && !body.vox.containsKey(key(bx, by + 2, z0 + (int) d * (i + 1)))) {
                    body.blocks.remove(k);
                    body.vox.remove(k);
                }
            }
        }
        Random r = new Random(seed * 31 + 5);
        List<long[]> floor = new java.util.ArrayList<>();
        for (long k : body.vox.keySet()) {
            int x = kx(k), y = ky(k), z = kz(k);
            double px = (x + 0.5) / s, py = (y - yShift + 0.5) / s, pz = (z + 0.5) / s;
            if (!hole(px, py + 1 / s, pz)
                    || all.containsKey(key(x, y + 1, z))
                    || all.containsKey(key(x, y + 2, z))
                    || rib(x, px, py + 1 / s, pz)) continue;
            floor.add(new long[] {x, y, z});
        }
        floor.sort((a, b) -> Long.compare(a[0] * 7919 + a[2], b[0] * 7919 + b[2]));
        java.util.Collections.shuffle(floor, r);
        int n = 0, most = (int) Math.max(3, Math.round(6 * s));
        for (long[] f : floor) {
            if (n >= most) break;
            long k = key((int) f[0], (int) f[1] + 1, (int) f[2]);
            if (all.containsKey(key((int) f[0] + 1, (int) f[1] + 1, (int) f[2]))
                    && all.containsKey(key((int) f[0] - 1, (int) f[1] + 1, (int) f[2]))) continue;
            String b =
                    r.nextDouble() < 0.6 ? "Furniture_Ancient_Barrel" : "Furniture_Ancient_Crate";
            body.blocks.put(k, b);
            all.put(k, b);
            n++;
        }
        int[][] faces = {{0, 0, 1, 4}, {0, 0, -1, 6}, {1, 0, 0, 5}, {-1, 0, 0, 7}};
        for (long k : List.copyOf(body.vox.keySet())) {
            int x = kx(k), y = ky(k), z = kz(k);
            double px = (x + 0.5) / s, py = (y - yShift + 0.5) / s;
            if (Math.abs(px) > hl
                    || py > keel(px) + 0.55 * (gun(px) - keel(px))
                    || Math.floorMod(Noise.mix(seed * 131 + k), 100) >= 22) continue;
            for (int[] f : faces) {
                long o = key(x + f[0], y, z + f[2]);
                if (all.containsKey(o) || body.vox.containsKey(o)) continue;
                body.blocks.put(o, "Plant_Barnacles");
                body.rot.put(o, f[3]);
                all.put(o, "Plant_Barnacles");
                break;
            }
        }
        V foot = new V(mastX, deck(mastX) - 1.5, 0),
                head = foot.add(new V(mastLx, 1, mastLz).norm().mul(mastH)),
                yard = foot.add(head.sub(foot).mul(0.68));
        V end = yard.add(new V(0.15, -0.35, 1).norm().mul(3.5));
        int rx = (int) Math.floor(end.x() * s),
                rz = (int) Math.floor(end.z() * s),
                ry = (int) Math.floor(end.y() * s + yShift) - 1;
        for (int i = 0;
                i < (int) Math.round(3 * s) + 1 && !all.containsKey(key(rx, ry - i, rz));
                i++) {
            body.blocks.put(key(rx, ry - i, rz), "Deco_Rope");
            all.put(key(rx, ry - i, rz), "Deco_Rope");
        }
    }

    private void dress() {
        Map<Long, String> all = new HashMap<>();
        for (Part q : parts) all.putAll(q.blocks);
        double s = scale;
        int[][] faces = {{0, 0, 1, 4}, {0, 0, -1, 6}, {1, 0, 0, 5}, {-1, 0, 0, 7}};
        String tangled = leg(1, -1) + "_upper";
        for (Part q : parts) {
            if (!q.name.startsWith("leg_") || !q.name.endsWith("_upper")) continue;
            V[] b = bent.get(q.name.substring(0, 6));
            V a = new V(b[0].x() * s, b[0].y() * s + yShift, b[0].z() * s),
                    e = new V(b[1].x() * s, b[1].y() * s + yShift, b[1].z() * s),
                    d = e.sub(a);
            double l = d.len();
            for (long k : List.copyOf(q.vox.keySet())) {
                int x = kx(k), y = ky(k), z = kz(k);
                double t = new V(x + 0.5, y + 0.5, z + 0.5).sub(a).dot(d) / (l * l);
                long h = Noise.mix(seed * 733 + k);
                if (t > 0.6
                        && !all.containsKey(key(x, y - 1, z))
                        && !q.vox.containsKey(key(x, y - 1, z))
                        && Math.floorMod(h, 100) < 40) {
                    int n = 2 + (int) Math.floorMod(h >> 8, 4L);
                    for (int i = 1; i <= n && !all.containsKey(key(x, y - i, z)); i++) {
                        long o = key(x, y - i, z);
                        q.blocks.put(o, "Plant_Seaweed_Wet_Stack");
                        all.put(o, "Plant_Seaweed_Wet_Stack");
                    }
                    continue;
                }
                if (t < 0.15 || t > 0.9) continue;
                long up = key(x, y + 1, z);
                if (Math.floorMod(h >> 4, 100) < 9
                        && !all.containsKey(up)
                        && !q.vox.containsKey(up)) {
                    String sh =
                            Math.floorMod(h >> 12, 3L) == 0
                                    ? "Deco_Coral_Shell_Swirly"
                                    : "Deco_Coral_Shell";
                    q.blocks.put(up, sh);
                    all.put(up, sh);
                    continue;
                }
                if (Math.floorMod(h >> 16, 100) >= 24) continue;
                for (int[] f : faces) {
                    long o = key(x + f[0], y, z + f[2]);
                    if (all.containsKey(o) || q.vox.containsKey(o)) continue;
                    q.blocks.put(o, "Plant_Barnacles");
                    q.rot.put(o, f[3]);
                    all.put(o, "Plant_Barnacles");
                    break;
                }
            }
            if (!q.name.equals(tangled)) continue;
            V lowest = null;
            for (long k : List.copyOf(q.vox.keySet())) {
                int x = kx(k), y = ky(k), z = kz(k);
                double t = new V(x + 0.5, y + 0.5, z + 0.5).sub(a).dot(d) / (l * l);
                if (!(Math.abs(t - 0.42) < 0.5 / l || Math.abs(t - 0.56) < 0.5 / l)) continue;
                for (int[] f :
                        new int[][] {
                            {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}, {1, 0, 0}, {-1, 0, 0}
                        }) {
                    long o = key(x + f[0], y + f[1], z + f[2]);
                    if (all.containsKey(o) || q.vox.containsKey(o)) continue;
                    q.blocks.put(o, "Deco_Rope");
                    all.put(o, "Deco_Rope");
                    if (f[1] == -1 && (lowest == null || y - 1 < lowest.y()))
                        lowest = new V(x, y - 1, z);
                }
            }
            if (lowest != null)
                for (int i = 1; i <= (int) Math.round(3 * s) + 1; i++) {
                    long o = key((int) lowest.x(), (int) lowest.y() - i, (int) lowest.z());
                    if (all.containsKey(o)) break;
                    q.blocks.put(o, "Deco_Iron_Chains_Vertical");
                    all.put(o, "Deco_Iron_Chains_Vertical");
                }
        }
    }

    private @javax.annotation.Nullable String crust(int bx, int by, int bz, double much) {
        double s = scale,
                m = 0.5 + 0.5 * noise.fbm(bx * 0.28 / s + 5, by * 0.28 / s, bz * 0.28 / s - 3, 2);
        if (m > 1 - much * 0.95) {
            long h = Math.floorMod(Noise.mix(seed * 191 + key(bx, by, bz)), 100);
            return h < 24
                    ? "Rock_Calcite_Cobble"
                    : h < 36 ? "Rock_Basalt_Cobble" : "Plant_Coral_Block_Dead";
        }
        return null;
    }

    public static String leg(int pair, int side) {
        return "leg_" + (side > 0 ? "l" : "r") + (pair + 1);
    }

    private static double sq(double v) {
        return v * v;
    }

    private double rim(double x, double z) {
        double a = Math.atan2(z / capRz, x / capRx);
        return Math.hypot(x / capRx, z / capRz)
                / (1 + lobe2 * Math.cos(2 * a + ph2) + lobe3 * Math.cos(3 * a + ph3));
    }

    private double under(double x, double z) {
        return capY + tiltX * x + tiltZ * z - 1.8 * sq(Math.max(0, 1 - rim(x, z)));
    }

    private double top(double x, double z) {
        double p = rim(x, z);
        return capY + capT + tiltX * x + tiltZ * z + 1.3 * Math.max(0, 1 - p * p);
    }

    private double cap(double x, double y, double z) {
        return Math.max(
                (rim(x, z) - 1) * 0.9 * Math.min(capRx, capRz),
                Math.max(under(x, z) - y, y - top(x, z)));
    }

    private double stem(double x, double y, double z) {
        double u = KinematicRig.clamp((y - stemLow) / (capY - stemLow), 0, 1),
                rr = stemR * (0.86 + 0.14 * u + 0.45 * sq(Math.max(0, u - 0.7) / 0.3));
        if (y < stemLow + 2) rr *= Math.sqrt(Math.max(0.05, (y - stemLow) / 2));
        return Math.max(Math.hypot(x / 1.1, z / 0.92) - rr, Math.max(stemLow - y, y - capY - 1));
    }

    private static double shelf(
            double x,
            double y,
            double z,
            V mid,
            V along,
            V out,
            double len,
            double wide,
            double deep) {
        double dx = x - mid.x(),
                dz = z - mid.z(),
                u = (dx * along.x() + dz * along.z()) / len,
                w = (dx * out.x() + dz * out.z()) / wide,
                e = u * u + w * w,
                h = deep * (1 - 0.45 * e);
        return Math.max(
                (Math.sqrt(e) - 1) * Math.min(len, wide) * 0.9,
                Math.max(y - (mid.y() + 0.35 * deep), mid.y() - h - y));
    }

    public V[] bent(String leg) {
        V[] b = bent.get(leg), o = new V[3];
        for (int i = 0; i < 3; i++) o[i] = blocks(b[i]);
        return o;
    }

    public V[] arm(String side) {
        V[] b = arms.get(side), o = new V[5];
        for (int i = 0; i < 5; i++) o[i] = blocks(b[i]);
        return o;
    }

    private V blocks(V v) {
        return new V(v.x() * scale, v.y() * scale + yShift, v.z() * scale);
    }

    public V middle() {
        return new V(0, hips * scale + yShift, 0);
    }

    public int gunCount() {
        return guns.size();
    }

    public List<double[]> guns() {
        List<double[]> o = new java.util.ArrayList<>();
        for (double[] g : guns) {
            double y = deck(g[0]) - 2.0;
            o.add(
                    new double[] {
                        g[0] * scale,
                        y * scale + yShift + 0.5,
                        g[1] * (wide(g[0], y) + 1.8) * scale,
                        g[1]
                    });
        }
        return o;
    }

    public String limb(int pair, int side) {
        return ship
                ? (side > 0 ? "starboard " : "port ")
                        + new String[] {"fore", "middle", "aft"}[pair]
                        + " leg"
                : (side > 0 ? "left " : "right ")
                        + new String[] {"front", "middle", "back"}[pair]
                        + " leg";
    }

    public double belly() {
        return stemLow * scale + yShift;
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(new UndergroundChamber.Way("belly", 0, -1, 0));
    }

    @Override
    public int reach() {
        return (int) ((ship ? 30 : 34) * scale) + 6;
    }

    @Override
    void planned() {
        for (Part q : parts)
            if (q.parent != null)
                for (long k : q.vox.keySet()) clear.add(key(kx(k), ky(k) + 1, kz(k)));
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        return q.parent == null && (ship || (y - yShift + 0.5) / scale > capY - 3);
    }

    private String planks(
            Part q, byte layer, int bx, int by, int bz, double x, double y, double z, double u) {
        boolean in =
                Math.abs(u(x)) <= 1.02
                        && y <= gun(x) + 0.3
                        && y >= keel(x) - 0.6
                        && Math.abs(z) <= wide(x, y) + 0.6;
        if (!in) return "Wood_Oak_Trunk";
        if (layer == CORE) return "Soil_Gravel_Sand";
        if (hole(x, y + 1 / scale, z)
                || hole(x, y, z)
                || Math.abs(z) > wide(x, y) - 1.6
                        && (torn(x, y, z + Math.signum(z) * 0.9, wide(x, y))
                                || torn(x, y, z, wide(x, y))))
            return rib(bx, x, y, z) && !(layer == TOP && y < deck(x) - 2.4)
                    ? "Wood_Oak_Trunk"
                    : "Soil_Gravel_Sand";
        if (layer == TOP && y > deck(x) - 0.9 && y < deck(x) + 0.6)
            return Math.floorMod(bz, 2) == 0 ^ u > 0.72
                    ? "Wood_Darkwood_Planks"
                    : "Wood_Deadwood_Planks";
        double t = (y - keel(x)) / (gun(x) - keel(x)),
                m =
                        0.5
                                + 0.5
                                        * noise.fbm(
                                                bx * 0.11 / scale + 3,
                                                by * 0.25 / scale,
                                                bz * 0.11 / scale,
                                                2);
        if (t > 0.78 && t < 0.92) return "Wood_Redwood_Planks";
        if (t < 0.42 && m < 0.33) return "Plant_Moss_Block_Green";
        if (t < 0.38 || m > 0.7) return "Wood_Darkwood_Planks";
        return "Wood_Deadwood_Planks";
    }

    private void drips() {
        if (skin.tip.isEmpty()) return;
        String drip = skin.tip.names.get(skin.tip.names.size() - 1);
        Map<Long, String> all = new HashMap<>();
        for (Part q : parts) all.putAll(q.blocks);
        for (Part q : parts) {
            boolean cap = q.parent == null, shelf = q.name.startsWith("claw_");
            if (!cap && !shelf) continue;
            for (long k : List.copyOf(q.blocks.keySet())) {
                int x = kx(k), y = ky(k), z = kz(k);
                long below = key(x, y - 1, z), h = Noise.mix(seed * 977 + k);
                if (all.containsKey(below)
                        || all.containsKey(key(x, y - 2, z))
                        || Math.floorMod(h, 100) >= (cap ? 8 : 14)) continue;
                double px = (x + 0.5) / scale,
                        pz = (z + 0.5) / scale,
                        py = (y - yShift + 0.5) / scale;
                if (cap && (py < capY - 1.5 || rim(px, pz) < 0.45)) continue;
                q.blocks.put(below, drip);
                q.rot.put(below, 8);
            }
        }
    }

    @Override
    String paint(Part q, byte layer, int bx, int by, int bz, double u) {
        double s = scale, x = (bx + 0.5) / s, y = (by - yShift + 0.5) / s, z = (bz + 0.5) / s;
        if (ship && q.parent == null) return planks(q, layer, bx, by, bz, x, y, z, u);
        if (layer == NECK) return skin.band.pick(u);
        boolean open = !q.vox.containsKey(key(bx, by - 1, bz));
        if (q.name.startsWith("eye_"))
            return (kind.id().equals("orebeetle") || by + 0.5 - joint(q).y() > 4.2 * s)
                    ? skin.eye.pick(0)
                    : skin.band.pick(u);
        if (layer == CORE) return null;
        if (q.parent == null) {
            if (kind.id().equals("orebeetle")) {
                if (y > capY + 11.2 && z < capRz * 0.85)
                    return u < 0.55 ? "Rock_Crystal_Yellow_Block" : "Rock_Crystal_Cyan_Block";
                if (y > capY + 8.5
                        && z < capRz * 0.85
                        && Math.abs(noise.fbm(x * 0.16, y * 0.16, z * 0.16, 2)) < 0.14)
                    return "Ore_Gold_Basalt";
                if (z > capRz * 0.92 && y > capY + 2.0) return "Rock_Basalt";
                return null;
            }
            boolean cap =
                    y > under(x, z) - 0.6 && (y > capY - 0.8 || Math.hypot(x, z) > stemR * 1.25);
            if (cap) {
                if (layer == TOP) return null;
                if (open || y < under(x, z) + 1.0) return skin.belly.pick(u);
                return y > top(x, z) - 1.4 ? skin.top.pick(u) : skin.scute.pick(u);
            }
            if (Math.abs(noise.fbm(bx * 0.05 / s + 11, by * 0.35 / s, bz * 0.05 / s - 7, 2)) < 0.07)
                return skin.accent.pick(u);
            return null;
        }
        if (ship && q.name.startsWith("claw_")) {
            V[] a = arms.get(q.name.substring(5));
            double tip = new V(x, y, z).sub(a[3]).len();
            if (tip < 2.2) return "Rock_Calcite";
            if (tip < 3.4) return "Rock_Calcite_Cobble";
            if (open) return skin.belly.pick(u);
            if (layer == TOP || !open) {
                String c = crust(bx, by, bz, 0.4);
                if (c != null) return c;
            }
            return layer == TOP ? skin.scute.pick(u) : skin.leg.pick(u);
        }
        if (q.name.startsWith("claw_")) {
            V[] a = arms.get(q.name.substring(5));
            V tip = a[3], front = a[2];
            if (new V(x, y, z).sub(tip).len() < 2.6) return skin.beak.pick(0);
            if (layer == TOP)
                return new V(x, y, z).sub(front).len() < 3 ? skin.scute.pick(u) : null;
            if (open) return skin.belly.pick(u);
            return y > a[1].y() - 0.5 ? skin.scute.pick(u) : skin.leg.pick(u);
        }
        if (q.name.startsWith("pincer_")) {
            V tip = arms.get(q.name.substring(7))[4];
            double t = new V(x, y, z).sub(tip).len();
            return ship
                    ? t < 2.2 ? "Rock_Calcite" : t < 3.4 ? "Rock_Calcite_Cobble" : skin.leg.pick(u)
                    : t < 2.6 ? skin.beak.pick(0) : skin.leg.pick(u);
        }
        if (q.name.startsWith("arm_")) {
            if (ship) {
                String c = crust(bx, by, bz, 0.5);
                if (c != null) return c;
            }
            return skin.leg.pick(u);
        }
        if (q.name.startsWith("leg_")) {
            V[] b = bent.get(q.name.substring(0, 6));
            boolean upper = q.name.endsWith("_upper");
            V a = upper ? b[0] : b[1], e = upper ? b[1] : b[2], d = e.sub(a);
            double t = new V(x, y, z).sub(a).dot(d) / d.dot(d), l = d.len();
            if (!upper && (1 - t) * l < 2.4) return skin.beak.pick(0);
            if (ship && layer != CORE) {
                String c =
                        crust(
                                bx,
                                by,
                                bz,
                                upper
                                        ? (t > 0.1 && t < 0.95 ? 0.75 : 0.5)
                                        : t < 0.35 ? 0.35 : 0.12);
                if (c != null) return c;
            }
            return upper && (1 - t) * l < 2 || !upper && t * l < 1.6
                    ? skin.band.pick(u)
                    : skin.leg.pick(u);
        }
        return null;
    }
}
