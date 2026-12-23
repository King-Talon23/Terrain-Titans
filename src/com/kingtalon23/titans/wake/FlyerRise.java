package com.kingtalon23.titans.wake;

import com.kingtalon23.titans.body.FlyingBody;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class FlyerRise extends TitanRiseSequence {
    final FlyingBody body;
    private final Vector3d rest;
    private final double standing;
    private final List<Bone> neckBones = new ArrayList<>();
    private final List<Bone> tailBones = new ArrayList<>();
    private final List<Bone> wingL = new ArrayList<>(), wingR = new ArrayList<>();
    private final Bone head, jaw, hindL, hindR;
    private final List<Limb> legs = new ArrayList<>();
    private final Map<Limb, Vector3d> asleepLegs = new HashMap<>();
    private final double bodyMaxZ, bodyMinZ, bodyHalfW;

    public FlyerRise(TitanShape g, double hill) {
        super(g);
        body = (FlyingBody) g.kind.live().of(g, bones::get, g.seed);
        head = bones.get("head");
        jaw = bones.get("jaw");
        hindL = bones.get("hindwing_l");
        hindR = bones.get("hindwing_r");
        legs.addAll(body.limbs());

        for (TitanShape.Part q : g.parts) {
            if (q.parent == null) continue;
            String nm = q.name;
            if (nm.startsWith("neck_")) neckBones.add(bones.get(nm));
            else if (nm.startsWith("tail")) tailBones.add(bones.get(nm));
            else if (nm.startsWith("wing_l_")) wingL.add(bones.get(nm));
            else if (nm.startsWith("wing_r_")) wingR.add(bones.get(nm));
        }

        int top = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxX = 0;
        for (Map.Entry<Long, Byte> e : g.parts.get(0).vox.entrySet()) {
            if (e.getValue() == TitanShape.COVER || e.getValue() == TitanShape.VINE) continue;
            long q = e.getKey();
            top = Math.max(top, TitanShape.ky(q) + 1);
            maxZ = Math.max(maxZ, TitanShape.kz(q));
            minZ = Math.min(minZ, TitanShape.kz(q));
            maxX = Math.max(maxX, Math.abs(TitanShape.kx(q)));
        }
        crest = top;
        bodyMaxZ = maxZ;
        bodyMinZ = minZ;
        bodyHalfW = maxX;

        double h = KinematicRig.clamp(Math.min(hill, Math.max(5.0, (crest / s) * 0.34)), 4.5, 9.0);
        level = crest - (int) Math.round(h * s);

        TitanShape.V t = g.joint(g.parts.get(0));
        rest = new Vector3d(t.x(), t.y(), t.z());
        standing = rest.y;

        for (Limb l : legs) {
            Vector3d sh = new Vector3d(rest).add(l.upper.offset);
            asleepLegs.put(
                    l,
                    new Vector3d(
                            sh.x,
                            Math.min(sh.y - 0.55 * l.len, level - 5.0 * s),
                            sh.z + 0.1 * l.len));
        }
        sleep();
    }

    @Override
    TitanBody body() {
        return body;
    }

    @Override
    Vector3d middle() {
        return rest;
    }

    @Override
    boolean needs(String part) {
        return false;
    }

    @Override
    boolean elsewhere(Map<String, Double> held) {
        return false;
    }

    @Override
    boolean rougher() {
        if (rough >= 2) return false;
        rough++;
        return true;
    }

    private void hold(Limb l, Vector3d at, Quaterniond foot) {
        l.swinging = l.loose = l.reaching = false;
        l.contact = true;
        l.at.set(at);
        l.footRot.set(foot);
    }

    private void poseWings(double foldU, double flapRad) {
        for (int i = 0; i < wingL.size(); i++) {
            double down =
                    (i == 0 ? -52.0 : -14.0) * foldU
                            + (i == 0 ? Math.toDegrees(flapRad) : Math.toDegrees(flapRad) * 0.25);
            double sweep = (i == 0 ? -38.0 : -18.0) * foldU;
            wingL.get(i)
                    .local
                    .identity()
                    .rotateY(Math.toRadians(sweep))
                    .rotateZ(Math.toRadians(down));
        }
        for (int i = 0; i < wingR.size(); i++) {
            double down =
                    (i == 0 ? 52.0 : 14.0) * foldU
                            - (i == 0 ? Math.toDegrees(flapRad) : Math.toDegrees(flapRad) * 0.25);
            double sweep = (i == 0 ? 38.0 : 18.0) * foldU;
            wingR.get(i)
                    .local
                    .identity()
                    .rotateY(Math.toRadians(sweep))
                    .rotateZ(Math.toRadians(down));
        }
        if (hindL != null)
            hindL.local
                    .identity()
                    .rotateZ(Math.toRadians(-35.0 * foldU + Math.toDegrees(flapRad) * 0.5));
        if (hindR != null)
            hindR.local
                    .identity()
                    .rotateZ(Math.toRadians(35.0 * foldU - Math.toDegrees(flapRad) * 0.5));
    }

    @Override
    void sleep() {
        body.root.rot.identity();
        body.root.pos.set(rest);
        for (Bone nb : neckBones) nb.local.identity().rotateX(Math.toRadians(28));
        if (head != null) head.local.identity().rotateX(Math.toRadians(22));
        if (jaw != null) jaw.local.identity();
        for (Bone tb : tailBones) tb.local.identity().rotateX(Math.toRadians(-18));
        poseWings(1.0, 0.0);
        for (TitanShape.Part q : g.parts) if (q.parent != null) bones.get(q.name).follow();
        for (Map.Entry<Limb, Vector3d> e : asleepLegs.entrySet()) {
            hold(e.getKey(), e.getValue(), new Quaterniond());
            for (int i = 0; i < 10; i++) e.getKey().solve(new Quaterniond(), 0, 1);
        }
        for (TitanShape.Part q : g.parts) if (q.parent != null) bones.get(q.name).follow();
    }

    @Override
    Plan plan(Ground base) {
        Plan out = new Plan();
        double c = k * Math.max(7.2, seconds * 0.78) / 8.8, gy = level;
        double total = 8.4 * c;
        int N = Math.max(10, (int) Math.round(total * TPS));

        double advanceZ = 14.0 * s;
        double gyFin = base.top(0, rest.z + advanceZ, level);
        if (Double.isNaN(gyFin)) gyFin = gy;
        double standY = gyFin + standing + (legs.isEmpty() ? 10.0 * s : 1.0 * s);
        double apexY = Math.max(standY + 12.0 * s, gy + standing + 14.0 * s);

        double shakeAt = 6.2 * c, shakeDur = 1.2 * c;
        out.shakeAt = (int) Math.round(shakeAt * TPS);

        sleep();
        out.frames = new double[N][];
        Vector3d fp = new Vector3d();
        for (int i = 0; i < N; i++) {
            double t = i / (double) TPS;
            double riseU = KinematicRig.ease((t - 1.2 * c) / (3.4 * c));
            double settleU = KinematicRig.ease((t - 4.6 * c) / (1.8 * c));
            double curY = KinematicRig.lerp(rest.y, apexY, riseU);
            curY = KinematicRig.lerp(curY, standY, settleU);
            double curZ =
                    KinematicRig.lerp(
                            rest.z,
                            rest.z + advanceZ,
                            KinematicRig.ease((t - 1.8 * c) / (4.2 * c)));

            double pitchDeg =
                    -18.0 * Math.sin(KinematicRig.clamp((t - 1.0 * c) / (4.8 * c), 0, 1) * Math.PI);
            double rollRad = 0;
            double xOff = 0;
            if (t >= shakeAt && t <= shakeAt + shakeDur) {
                double u = (t - shakeAt) / shakeDur;
                double sh = Math.sin(u * 3.5 * 2 * Math.PI) * Math.sin(u * Math.PI);
                rollRad = sh * 0.14;
                xOff = sh * 0.9 * s;
            }

            body.root.pos.set(xOff, curY, curZ);
            body.root.rot.identity().rotateX(Math.toRadians(pitchDeg)).rotateZ(rollRad);

            double foldU = 1.0 - KinematicRig.ease((t - 0.8 * c) / (2.8 * c));
            double flap = 0;
            if (t >= 1.2 * c && t <= 6.2 * c) {
                double fu = (t - 1.2 * c) / (5.0 * c);
                flap = Math.sin(fu * 3.0 * 2 * Math.PI) * 0.42 * Math.sin(fu * Math.PI);
            }
            poseWings(foldU, flap);

            double neckU = KinematicRig.ease((t - 1.6 * c) / (2.8 * c));
            for (Bone nb : neckBones)
                nb.local.identity().rotateX(Math.toRadians(28 * (1.0 - neckU)));
            if (head != null) head.local.identity().rotateX(Math.toRadians(22 * (1.0 - neckU)));
            if (jaw != null) {
                double roar =
                        (t >= shakeAt && t <= shakeAt + shakeDur)
                                ? Math.sin(((t - shakeAt) / shakeDur) * Math.PI)
                                : 0;
                jaw.local.identity().rotateX(Math.toRadians(roar * 26));
            }
            for (Bone tb : tailBones)
                tb.local.identity().rotateX(Math.toRadians(-18 * (1.0 - neckU)));
            for (TitanShape.Part q : g.parts) if (q.parent != null) bones.get(q.name).follow();

            double legU = KinematicRig.ease((t - 3.0 * c) / (2.8 * c));
            for (Limb l : legs) {
                Vector3d aSleep = asleepLegs.get(l);
                Vector3d aStand =
                        new Vector3d(l.upper.offset.x, gyFin, rest.z + advanceZ + l.upper.offset.z);
                fp.set(aSleep).lerp(aStand, legU);
                hold(l, fp, new Quaterniond());
                for (int it = 0; it < 10; it++)
                    l.solve(new Quaterniond(body.root.rot), 0, 1.0 / TPS);
            }
            for (TitanShape.Part q : g.parts) if (q.parent != null) bones.get(q.name).follow();
            out.frames[i] = write();
        }

        out.stirEnds = (int) Math.round(0.8 * c * TPS);
        out.crackEnds = (int) Math.round(1.6 * c * TPS);
        out.beats.add(
                new Beat(
                        "burst",
                        (int) Math.round(1.0 * c * TPS),
                        new Vector3d(rest.x, gy, rest.z),
                        0.95));
        out.beats.add(
                new Beat(
                        "push",
                        (int) Math.round(2.4 * c * TPS),
                        new Vector3d(rest.x, gy, rest.z),
                        0.9));
        out.beats.add(
                new Beat("roar", out.shakeAt, new Vector3d(0, standY, rest.z + advanceZ), 1.0));
        out.beats.sort((a, b) -> a.tick() - b.tick());
        return out;
    }

    public static double digs(double x, double z, double hill) {
        double w = 28, back = 24, ahead = 28;
        if (Math.abs(x) > w || z < -back || z > ahead) return 0;
        double d = Math.hypot(x / w, z < 0 ? z / back : z / ahead);
        return d >= 1 ? 0 : Math.max(0, (1 - d * d) * 26);
    }

    @Override
    Box box() {
        int a = (int) Math.ceil(Math.max(46 * s, bodyHalfW + 38 * s));
        int down = (int) Math.ceil(Math.max(26 * s, standing + 12 * s));
        int upBox = (int) Math.ceil(Math.max(36 * s, g.height - crest + 26 * s));
        int back = (int) Math.ceil(Math.max(34 * s, -bodyMinZ + 18 * s));
        int front = (int) Math.ceil(Math.max(54 * s, bodyMaxZ + 38 * s));
        return new Box(-a, level - down, -back, a, crest + upBox, front);
    }
}
