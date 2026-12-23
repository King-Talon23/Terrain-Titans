package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

public final class CentipedeShape extends SerpentineShape {
    public static final int SEGS = 7;
    static final double SEG_LEN = 12.0;
    static final double CLEAR = 6.5;
    static final double THICK = 4.6;
    static final double WIDE = 6.6;
    static final double HEAD_LEN = 14.0;
    static final double TAIL_LEN = 12.0;

    private final double front;
    private final double[] zRing = new double[SEGS + 2];
    private final Part headPart, pincerL, pincerR, tailPart;
    private final List<Part> legParts = new ArrayList<>();

    public CentipedeShape(TitanSkin skin, long seed, double scale, @Nullable String cls) {
        super(
                TitanSpecies.CENTIPEDE,
                skin,
                seed,
                scale,
                cls == null ? TitanHealthConfig.classFor(36 * scale) : cls);
        final double s = scale;
        double totalLen = HEAD_LEN + SEGS * SEG_LEN + TAIL_LEN;
        front = totalLen * 0.5 - HEAD_LEN;
        for (int i = 0; i <= SEGS; i++) zRing[i] = -i * SEG_LEN;
        zRing[SEGS + 1] = -(SEGS * SEG_LEN + TAIL_LEN);

        heart = SEGS / 2;
        names = new String[SEGS + 1];
        for (int i = 0; i < SEGS; i++) names[i] = "seg_" + i;
        names[SEGS] = "tail";
        variety = "armored scolopendra, 14 animated legs";
        proportions =
                String.format(
                        "%d plates, %.0f long, %.0f high, 14 legs",
                        SEGS, totalLen * s, (CLEAR + THICK) * s);

        double cy = CLEAR + THICK * 0.5;
        Part[] seg = new Part[SEGS + 1];
        double rootZ = front + 0.5 * (zRing[heart] + zRing[heart + 1]);
        seg[heart] = part(names[heart], null, new V(0, cy, rootZ), null, 0, 0, 0, 0.9, true);

        for (int i = heart - 1; i >= 0; i--) seg[i] = link(seg[i + 1], i, i + 1, 1);
        for (int i = heart + 1; i <= SEGS; i++) seg[i] = link(seg[i - 1], i, i, -1);

        headPart =
                part(
                        "head",
                        seg[0],
                        new V(0, cy, front),
                        new V(0, 0, 1),
                        2.4,
                        1 / s,
                        0,
                        0.55,
                        false);
        headPart.rootLen = 1.6;
        headPart.rootR = 0.1;
        headPart.seat = -0.2;
        headPart.holds = "head";
        headPart.ell(new V(0, cy, front + 6.2), 7.2, 2.5, 6.8);
        headPart.ell(new V(0, cy + 1.4, front + 5.0), 5.6, 1.4, 5.2);
        for (int d = -1; d <= 1; d += 2) {
            V a0 = new V(d * 4.0, cy + 1.2, front + 10.5);
            V a1 = new V(d * 10.5, cy + 4.8, front + 17.5);
            V a2 = new V(d * 16.5, cy + 3.2, front + 24.5);
            headPart.cap(a0, a1, 1.05, 0.78);
            headPart.cap(a1, a2, 0.78, 0.52);
            headPart.ell(new V(d * 5.8, cy + 0.8, front + 9.2), 1.6, 1.3, 1.8);
        }

        pincerL = makePincer(headPart, 1, cy);
        pincerR = makePincer(headPart, -1, cy);

        for (int i = 0; i < SEGS; i++) {
            Part q = seg[i];
            double zMid = front + 0.5 * (zRing[i] + zRing[i + 1]);
            double taper = i == 0 ? 0.92 : i == SEGS - 1 ? 0.88 : 1.0;
            double w = WIDE * taper;
            q.ell(new V(0, cy, zMid), w, THICK * 0.48, SEG_LEN * 0.46);
            q.ell(new V(0, cy + THICK * 0.34, zMid), w * 0.72, 1.25, SEG_LEN * 0.42);
            for (int d = -1; d <= 1; d += 2) {
                q.cap(
                        new V(d * w * 0.85, cy + 0.6, zMid + 3.2),
                        new V(d * w * 0.96, cy + 0.3, zMid - 3.2),
                        1.25,
                        1.15);
            }
            q.tallest = (int) Math.round(6 * Math.sqrt(s));
            q.holds = "back";

            for (int d = -1; d <= 1; d += 2) {
                String lname = (d > 0 ? "leg_l" : "leg_r") + i;
                Part leg =
                        part(
                                lname,
                                q,
                                new V(d * (w * 0.88), cy - 0.6, zMid),
                                new V(d, 0, 0),
                                1.2,
                                1 / s,
                                0,
                                0.0,
                                false);
                leg.rootLen = 1.0;
                leg.rootR = 0.1;
                leg.seat = 0.0;
                leg.holds = "legs";
                V hip = new V(d * (w * 0.88), cy - 0.6, zMid);
                V knee = new V(d * (w + 6.4), cy + 3.2, zMid);
                V ankle = new V(d * (w + 10.4), CLEAR * 0.52, zMid);
                V foot = new V(d * (w + 11.8), 0.5, zMid);
                leg.cap(hip, knee, 1.55, 1.35);
                leg.cap(knee, ankle, 1.35, 1.05);
                leg.cap(ankle, foot, 1.05, 0.68);
                legParts.add(leg);
            }
        }

        tailPart = seg[SEGS];
        double tz = front + zRing[SEGS] - 3.5;
        tailPart.ell(new V(0, cy, tz), 4.6, 2.0, 4.8);
        for (int d = -1; d <= 1; d += 2) {
            V c0 = new V(d * 3.2, cy + 0.2, tz - 3.0);
            V c1 = new V(d * 8.6, cy + 2.4, tz - 10.5);
            V c2 = new V(d * 5.2, cy + 1.0, tz - 17.5);
            tailPart.cap(c0, c1, 1.45, 1.1);
            tailPart.cap(c1, c2, 1.1, 0.6);
        }
        tailPart.holds = "legs";
        tailPart.tallest = 3;

        grow(seg[heart], (int) Math.ceil((CLEAR + THICK) * s), 0);
    }

    private Part makePincer(Part head, int d, double cy) {
        String nm = d > 0 ? "pincer_l" : "pincer_r";
        V base = new V(d * 4.8, cy - 0.5, front + 10.2);
        Part p = part(nm, head, base, new V(0, 0, 1), 1.3, 1 / scale, 0, 0.2, false);
        p.rootLen = 1.2;
        p.rootR = 0.1;
        p.seat = 0.0;
        p.holds = "head";
        V mid = new V(d * 10.6, cy - 0.8, front + 16.5);
        V tip = new V(d * 4.2, cy - 1.2, front + 22.8);
        p.cap(base, mid, 1.9, 1.45);
        p.cap(mid, tip, 1.45, 0.7);
        return p;
    }

    private Part link(Part up, int i, int ring, int way) {
        double cy = CLEAR + THICK * 0.5;
        Part q =
                part(
                        names[i],
                        up,
                        new V(0, cy, front + zRing[ring]),
                        new V(0, 0, way),
                        2.2,
                        1 / scale,
                        0,
                        0.75,
                        true);
        q.rootLen = 1.4;
        q.rootR = 0.1;
        q.seat = -0.2;
        return q;
    }

    @Override
    public V[] spine() {
        V[] v = new V[zRing.length + 1];
        double s = scale, cy = (CLEAR + THICK * 0.5) * s + yShift;
        v[0] = new V(0, cy, (front + HEAD_LEN * 0.75) * s);
        for (int i = 0; i < zRing.length; i++) v[i + 1] = new V(0, cy, (front + zRing[i]) * s);
        return v;
    }

    @Override
    public double back(int i) {
        return (CLEAR + THICK) * scale;
    }

    @Override
    public List<Jaw> jaws() {
        return List.of(new Jaw("pincer_l", 0, 26), new Jaw("pincer_r", 180, 26));
    }

    @Override
    public double broad() {
        return 0.9;
    }

    @Override
    public double deep() {
        return 24;
    }

    @Override
    public double longest() {
        return (HEAD_LEN + SEGS * SEG_LEN + TAIL_LEN) * scale;
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(new UndergroundChamber.Way("top carapace", 0, 1, 0.05));
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        return q == headPart || q == pincerL || q == pincerR || legParts.contains(q);
    }

    @Override
    @Nullable
    String paint(Part q, byte layer, int bx, int by, int bz, double u) {
        double s = scale, x = (bx + 0.5) / s, y = (by - yShift + 0.5) / s, z = (bz + 0.5) / s;
        if (legParts.contains(q)) {
            if (y > CLEAR + THICK * 0.45) return skin.eye.pick(0);
            if (y < 2.2) return skin.beak.pick(0.9);
            return skin.scute.pick(Math.abs(x) > WIDE + 7.5 ? 0.9 : 0.1);
        }
        if (q == pincerL || q == pincerR) {
            return z > front + 18.0 ? skin.eye.pick(0) : skin.beak.pick(0.8);
        }
        if (q == headPart) {
            if (z > front + 12.5 && Math.abs(x) > 4.5) return skin.eye.pick(0);
            if (Math.abs(x) > 4.6 && z > front + 7.6 && z < front + 10.8) return skin.eye.pick(0);
            return layer == TOP ? skin.top.pick(u) : skin.skull.pick(u);
        }
        if (q == tailPart && z < front + zRing[SEGS] - 8.5) {
            return z < front + zRing[SEGS] - 14.0 ? skin.eye.pick(0) : skin.beak.pick(0.8);
        }
        if (layer == TOP)
            return Math.abs(x) > WIDE * 0.65 ? skin.scute.pick(0.9) : skin.top.pick(u);
        if (layer == SIDE) return y < CLEAR + 1.4 ? skin.scute.pick(0.1) : skin.side.pick(u);
        return null;
    }
}
