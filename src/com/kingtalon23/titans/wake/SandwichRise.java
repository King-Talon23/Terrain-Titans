package com.kingtalon23.titans.wake;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.SandwichBody;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.shape.SandwichShape;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Vector3d;

public final class SandwichRise extends TitanRiseSequence {
    final SandwichBody body;
    private final Vector3d rest;
    private final double halfH;

    public SandwichRise(TitanShape g, double hill) {
        super(g);
        body = (SandwichBody) g.kind.live().of(g, bones::get, g.seed);
        TitanShape.V t = g.joint(g.parts.get(0));
        rest = new Vector3d(t.x(), t.y(), t.z());
        halfH = SandwichShape.HALF_H * s;

        int top = Integer.MIN_VALUE;
        for (long q : g.parts.get(0).vox.keySet()) {
            top = Math.max(top, TitanShape.ky(q) + 1);
        }
        crest = top;
        level = crest + (int) Math.ceil(1.5 * s);
    }

    @Override
    TitanBody body() {
        return body;
    }

    @Override
    Vector3d middle() {
        return new Vector3d(rest.x, level, rest.z);
    }

    @Override
    boolean needs(String part) {
        return "body".equals(part);
    }

    @Override
    void sleep() {
        Bone root = bones.get("body");
        root.pos.set(rest);
        root.rot.identity();
        Bone gl = bones.get("glasses");
        if (gl != null) {
            gl.local.identity();
            gl.follow();
        }
    }

    @Override
    Plan plan(Ground base) {
        double c = Math.max(0.75, Math.sqrt(s));
        double totalSec = 3.8 * c;
        int N = (int) Math.round(totalSec * TPS) + 1;
        Plan out = new Plan();
        out.frames = new double[N][];
        out.shakeAt = (int) Math.round(2.75 * c * TPS);

        double standZ = rest.z + 24.0 * s;
        double groundFin = base.top(rest.x, standZ, level + 8 * s);
        if (Double.isNaN(groundFin)) groundFin = level;
        double standY = groundFin + (SandwichShape.HALF_H + 1.2) * s;
        double apexY = Math.max(level + 26.0 * s, standY + 18.0 * s);

        Bone root = bones.get("body");
        double tRum = 0.85 * c;
        double tPopEnd = 2.35 * c;

        for (int i = 0; i < N; i++) {
            double t = i / (double) TPS;
            if (t < tRum) {
                double u = t / tRum;
                double w = Math.sin(u * Math.PI * 6) * Math.toRadians(3.5) * u;
                root.pos.set(rest.x, rest.y + 0.5 * s * u, rest.z);
                root.rot.identity().rotateZ(w);
            } else if (t < tPopEnd) {
                double u = (t - tRum) / (tPopEnd - tRum);
                double arc = Math.sin(Math.PI * u);
                double y =
                        KinematicRig.lerp(rest.y, standY, KinematicRig.ease(u))
                                + (apexY - Math.max(rest.y, standY)) * Math.pow(arc, 0.85);
                double z = KinematicRig.lerp(rest.z, standZ, KinematicRig.ease(u));
                double pitch = 2.0 * Math.PI * KinematicRig.ease(u);
                root.pos.set(rest.x, y, z);
                root.rot.identity().rotateX(pitch);
            } else {
                double u = Math.min(1.0, (t - tPopEnd) / Math.max(0.1, totalSec - tPopEnd));
                double decay = Math.exp(-3.5 * u);
                double wobble = Math.sin(u * Math.PI * 4.0) * Math.toRadians(14.0) * decay;
                double lift = Math.abs(Math.sin(wobble)) * SandwichShape.HALF_W * s * 0.35;
                root.pos.set(rest.x, standY + lift, standZ);
                root.rot.identity().rotateZ(wobble);
            }
            Bone gl = bones.get("glasses");
            if (gl != null) {
                gl.local.identity();
                gl.follow();
            }
            out.frames[i] = write();
        }

        out.stirEnds = (int) Math.round(0.85 * c * TPS);
        out.crackEnds = (int) Math.round(1.15 * c * TPS);
        out.beats.add(
                new Beat(
                        "burst",
                        (int) Math.round(0.95 * c * TPS),
                        new Vector3d(rest.x, level, rest.z),
                        1.0));
        out.beats.add(
                new Beat(
                        "push",
                        (int) Math.round(1.15 * c * TPS),
                        new Vector3d(rest.x, level + 4 * s, rest.z),
                        1.0));
        out.beats.add(
                new Beat(
                        "step",
                        (int) Math.round(tPopEnd * TPS),
                        new Vector3d(rest.x, groundFin, standZ),
                        0.95));
        out.beats.sort((a, b) -> a.tick() - b.tick());
        return out;
    }

    public static double digs(double x, double z, double hill) {
        double w = 18, d = 16;
        if (Math.abs(x) > w || Math.abs(z) > d) return 0;
        double r = Math.hypot(x / w, z / d);
        return r >= 1 ? 0 : Math.max(0, (1 - r * r) * 34);
    }

    @Override
    Box box() {
        int a = (int) Math.ceil(28 * s);
        int down = (int) Math.ceil(40 * s);
        int up = (int) Math.ceil(50 * s);
        return new Box(-a, level - down, -a, a, crest + up, (int) Math.ceil(52 * s));
    }
}
