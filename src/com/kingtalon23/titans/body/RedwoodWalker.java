package com.kingtalon23.titans.body;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.shape.RedwoodShape;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3i;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

public final class RedwoodWalker extends BipedalWalker {
    public interface Land {
        void uproot(Vector3d foot, double r);

        void effect(String kind, Vector3d at, double power);

        void dust(String kind, Vector3d at, double size);

        void seen(double x, double z, double reach);

        boolean fire(Vector3d at, double r);

        void burns(String part, Vector3d at, double r, double hp);

        void scorch(TitanPart p, Vector3i at, double r);

        void plate(
                TitanPart p,
                Vector3i at,
                double r,
                @Nullable
                        com.hypixel.hytale.component.Ref<
                                        com.hypixel.hytale.server.core.universe.world.storage
                                                .EntityStore>
                                by);
    }

    public Land land =
            new Land() {
                @Override
                public void uproot(Vector3d foot, double r) {}

                @Override
                public void effect(String kind, Vector3d at, double power) {}

                @Override
                public void dust(String kind, Vector3d at, double size) {}

                @Override
                public void seen(double x, double z, double reach) {}

                @Override
                public boolean fire(Vector3d at, double r) {
                    return false;
                }

                @Override
                public void burns(String part, Vector3d at, double r, double hp) {}

                @Override
                public void scorch(TitanPart p, Vector3i at, double r) {}

                @Override
                public void plate(
                        TitanPart p,
                        Vector3i at,
                        double r,
                        @Nullable
                                com.hypixel.hytale.component.Ref<
                                                com.hypixel.hytale.server.core.universe.world
                                                        .storage.EntityStore>
                                        by) {}
            };

    private static final Map<String, Double> N = new HashMap<>();
    public static Pattern FIRE = Pattern.compile("Flame|Fire"),
            FLAME = Pattern.compile("Flamethrower");

    public static double n(String k, double d) {
        return N.getOrDefault(k, d);
    }

    public static void load() {
        BipedalWalker.load();
        N.clear();
        try (InputStream in =
                RedwoodWalker.class.getResourceAsStream("/titans/moves/redwood.json")) {
            if (in == null) {
                TitanEngine.log(
                        "moves/redwood.json missing: the Redwood Walker uses built-in numbers");
                return;
            }
            JsonObject o =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonObject();
            if (o.has("tree"))
                for (var e : o.getAsJsonObject("tree").entrySet()) {
                    if (e.getKey().equals("fireWeapons"))
                        FIRE = Pattern.compile(e.getValue().getAsString());
                    if (e.getKey().equals("flameWeapons"))
                        FLAME = Pattern.compile(e.getValue().getAsString());
                    else if (e.getValue().isJsonPrimitive()
                            && e.getValue().getAsJsonPrimitive().isNumber())
                        N.put(e.getKey(), e.getValue().getAsDouble());
                }
        } catch (Exception e) {
            TitanEngine.log(
                    "moves/redwood.json: no numbers for the tree (" + e + "); using built-in ones");
        }
    }

    private final double s, q;
    private final Limb[] feet;
    private boolean sleep, seated;
    private double slept = 0;
    private double stir, time, creak, rootsOut, sunk, fireCheck, seenAt, groundAt;
    private final boolean[] pulled = new boolean[2];
    private final List<double[]> smoulders = new ArrayList<>();
    private final Map<Bone, Quaterniond> lay = new HashMap<>(), rest = new HashMap<>();

    public RedwoodWalker(TitanShape g, Function<String, Bone> bone, long seed) {
        super(g, bone, seed);
        s = g.scale;
        q = Math.sqrt(s);
        feet = new Limb[] {legR, legL};
    }

    @Override
    public boolean asleep() {
        return sleep || slept > 0;
    }

    @Override
    public boolean sleeping() {
        return sleep;
    }

    @Override
    public boolean wakesNear() {
        return false;
    }

    @Override
    public void bedded(boolean first) {
        if (sleep) return;
        sleep = true;
        slept = 0;
        seated = false;
        halt();
        if (action != null) action.abort();
        action = null;
        started = false;
    }

    @Override
    public void stirs(double more) {
        stir = KinematicRig.clamp(more, 0, 1);
    }

    @Override
    public void rouse(@Nullable Vector3d at) {
        if (at != null) {
            look.set(at);
            hasLook = true;
        }
        if (!sleep) return;
        sleep = false;
        slept = 1e-6;
        stir = 1;
        pulled[0] = pulled[1] = false;
        TitanEngine.log(
                "REDWOOD: wakes"
                        + (at == null ? "" : ", somebody at " + TitanEngine.formatVector(at))
                        + "; pulls its roots out of the ground");
        land.effect("creak", new Vector3d(head.pos), 1);
    }

    @Override
    public double bears(Vector3d at) {
        return n("climbWakes", 4);
    }

    @Override
    public boolean feels(Vector3d at) {
        return sleep && roots(at, 0.6);
    }

    @Override
    public boolean wakesAt(Vector3d at) {
        return sleep && roots(at, 1);
    }

    private boolean roots(Vector3d at, double more) {
        for (Limb l : feet) {
            Vector3d f = l.end != null ? l.end.pos : l.lower.pos;
            if (Math.hypot(at.x - f.x, at.z - f.z) < n("roots", 14) * s * more + 1
                    && Math.abs(at.y - f.y) < 8 * s + 3) return true;
        }
        return false;
    }

    @Override
    public boolean feelsFire() {
        return true;
    }

    @Override
    public double weaponDamageMultiplier(String weapon, String block) {
        if (weapon == null || !FIRE.matcher(weapon).find()) return 1;
        return n("fireTimes", 2.5)
                * (RedwoodShape.bark(block)
                        ? TitanHealthConfig.tableHp(block)
                                / Math.max(1, TitanHealthConfig.tableHp("Wood_Redwood_Trunk_Full"))
                        : 1);
    }

    @Override
    public void onPartStruck(
            TitanPart p,
            Vector3i at,
            String block,
            String weapon,
            boolean broke,
            @Nullable
                    com.hypixel.hytale.component.Ref<
                                    com.hypixel.hytale.server.core.universe.world.storage
                                            .EntityStore>
                            by) {
        if (weapon != null && FIRE.matcher(weapon).find()) {
            land.scorch(p, at, n("scorch", 1.6) * q + 0.5);
            Vector3d w =
                    p.rot.transform(new Vector3d(at.x + 0.5, at.y + 0.5, at.z + 0.5).sub(p.pivot))
                            .add(p.pos);
            smouldersAt(w.x, w.y, w.z);
            return;
        }
        if (broke && RedwoodShape.bark(block)) land.plate(p, at, n("plate", 2.6) * q + 0.6, by);
    }

    @Override
    void tick(double dt, Ground world) {
        dt = KinematicRig.clamp(dt, 1e-3, 0.1);
        time += dt;
        if ((seenAt -= dt) <= 0) {
            seenAt = 1;
            land.seen(root.pos.x, root.pos.z, 40 * s);
        }
        smoulder(dt);
        if (sleep) {
            sleeps(dt, world);
            return;
        }
        if (slept > 0) {
            pulls(dt, world);
            return;
        }
        super.tick(dt, world);
        if ((fireCheck -= dt) <= 0) {
            fireCheck = 0.5;
            burnsFeet(0.5);
        }
    }

    private void sleeps(double dt, Ground world) {
        seat(world);
        double wind = n("windDegrees", 0.7) + stir * n("stirDegrees", 4), fq = 0.35 + 0.5 * stir;
        Quaterniond h =
                new Quaterniond(lay.get(head))
                        .rotateX(Math.toRadians(wind * Math.sin(time * fq * 2.1)))
                        .rotateZ(Math.toRadians(wind * 0.7 * Math.sin(time * fq * 1.37 + 1)));
        head.local.set(h);
        for (Limb a : new Limb[] {armL, armR}) {
            double side = a == armL ? 1 : -1;
            a.upper
                    .local
                    .set(lay.get(a.upper))
                    .rotateZ(Math.toRadians(side * wind * 0.5 * Math.sin(time * fq * 1.7 + side)));
        }
        follow();
        if (stir > 0.05 && (creak -= dt) <= 0) {
            creak = n("creakEvery", 5) * (1.2 - stir) * (0.7 + 0.6 * TitanEngine.rng.nextDouble());
            land.effect("creak", new Vector3d(head.pos), 0.4 + 0.6 * stir);
            land.dust(
                    "needles",
                    new Vector3d(head.pos)
                            .add(
                                    (TitanEngine.rng.nextDouble() - 0.5) * 12 * s,
                                    -6 * s,
                                    (TitanEngine.rng.nextDouble() - 0.5) * 12 * s),
                    q);
        }
    }

    private void seat(Ground world) {
        if (seated) return;
        double soles = root.pos.y + pelvis.y - restHeight,
                g = world.top(root.pos.x, root.pos.z, soles + 2);
        groundAt = Double.isNaN(g) ? soles : g;
        sunk = Double.isNaN(g) ? 0 : n("sink", 3) * s;
        if (!Double.isNaN(g)) root.pos.y += g - sunk - soles;
        seated = true;
        for (Bone b : bones()) {
            rest.put(b, new Quaterniond());
            lay.put(b, new Quaterniond());
        }
        for (Limb a : new Limb[] {armL, armR}) {
            double side = a == armL ? 1 : -1;
            lay.get(a.upper).rotateZ(side * Math.toRadians(n("layArm", 18)));
            lay.get(a.lower).rotateZ(side * Math.toRadians(n("layForearm", 70)));
        }
        for (Limb l : feet)
            lay.get(l.upper).rotateZ(-(l == legL ? 1 : -1) * Math.toRadians(n("layThigh", 2.5)));
        for (Bone b : bones()) b.local.set(lay.get(b));
        follow();
    }

    private void pulls(double dt, Ground world) {
        seat(world);
        slept += dt;
        double warn = n("wakeWarn", 1.6) * q, pull = n("pullSeconds", 2.4) * q, t = slept;
        double sway = KinematicRig.bump(Math.min(1, t / (warn + 2 * pull))),
                lift = KinematicRig.ease(t / (warn + pull));
        head.local.set(lay.get(head)).rotateX(Math.toRadians(5 * sway * Math.sin(t * 2.6)));
        for (Limb a : new Limb[] {armL, armR}) {
            a.upper.local.set(lay.get(a.upper)).slerp(rest.get(a.upper), lift);
            a.lower.local.set(lay.get(a.lower)).slerp(rest.get(a.lower), lift);
        }
        for (int i = 0; i < 2; i++) {
            Limb l = feet[i];
            double u = (t - warn - i * pull) / pull,
                    k = KinematicRig.bump(KinematicRig.clamp(u, 0, 1));
            if (u > 0.08 && !pulled[i]) {
                pulled[i] = true;
                Vector3d f = new Vector3d(l.end != null ? l.end.pos : l.lower.pos);
                f.y = groundAt;
                land.uproot(f, n("crater", 9) * s);
                land.effect("uproot", f, 1);
            }
            l.upper
                    .local
                    .set(lay.get(l.upper))
                    .slerp(rest.get(l.upper), KinematicRig.clamp(u, 0, 1))
                    .rotateX(Math.toRadians(-n("pullThigh", 38) * k));
            l.lower.local.set(lay.get(l.lower)).rotateX(Math.toRadians(n("pullKnee", 70) * k));
            if (l.end != null)
                l.end.local.set(lay.get(l.end)).rotateX(Math.toRadians(-n("pullFoot", 22) * k));
            if (u >= 1 && rootsOut < i + 1) {
                root.pos.y += sunk / 2;
                rootsOut = i + 1;
                land.effect("step", new Vector3d(l.end != null ? l.end.pos : l.lower.pos), 0.6);
            }
        }
        follow();
        if (t > warn + 2 * pull + 0.1) {
            for (Bone b : bones()) b.local.set(rest.get(b));
            follow();
            slept = 0;
            rootsOut = 0;
            sunk = 0;
            seated = false;
            started = false;
            TitanEngine.log("REDWOOD: stands on its root-feet");
        }
    }

    private void burnsFeet(double dt) {
        if (asleep()) return;
        for (Limb l : feet) {
            if (!l.alive() || l.end == null) continue;
            Vector3d f = new Vector3d(l.at);
            if (!land.fire(f, l.half + 1)) continue;
            land.burns(l.end.name, f, l.half + 1.5, n("fireHp", 30) * dt);
            smouldersAt(f.x, f.y + 1.5 * s, f.z);
        }
    }

    private void smouldersAt(double x, double y, double z) {
        for (double[] m : smoulders)
            if (Math.abs(m[0] - x) + Math.abs(m[1] - y) + Math.abs(m[2] - z) < 2.5 * s + 1) {
                m[3] = n("smoulder", 6);
                return;
            }
        smoulders.add(new double[] {x, y, z, n("smoulder", 6)});
        if (smoulders.size() > 8) smoulders.remove(0);
    }

    private void smoulder(double dt) {
        for (int i = smoulders.size() - 1; i >= 0; i--) {
            double[] m = smoulders.get(i);
            double was = m[3];
            m[3] -= dt;
            if (Math.floor(was) != Math.floor(m[3]))
                land.dust("smoulder", new Vector3d(m[0], m[1], m[2]), q);
            if (m[3] <= 0) smoulders.remove(i);
        }
    }

    private List<Bone> bones() {
        List<Bone> l = new ArrayList<>();
        for (Bone b :
                new Bone[] {
                    legL.upper,
                    legL.lower,
                    legL.end,
                    legR.upper,
                    legR.lower,
                    legR.end,
                    armL.upper,
                    armL.lower,
                    armR.upper,
                    armR.lower,
                    head
                }) if (b != null) l.add(b);
        return l;
    }

    private void follow() {
        for (Bone b : bones()) if (b != null && b.parent != null) b.follow();
    }

    @Override
    public String cues() {
        return "sleep, wake";
    }

    @Override
    @Nullable
    public String cue(String what, Vector3d by) {
        switch (what) {
            case "sleep":
                if (asleep()) return "is asleep already";
                if (!standing()) return "cannot stand still as a tree now";
                bedded(true);
                return "sinks its roots into the ground and is a tree again";
            case "wake":
                if (!sleeping()) return "is awake already";
                rouse(by);
                return "creaks, sways and pulls its roots out of the ground";
            default:
                return null;
        }
    }

    @Override
    public String posture() {
        return sleep ? "ASLEEP" : slept > 0 ? "UPROOTING" : super.posture();
    }

    @Override
    public String status() {
        return sleep
                ? String.format("asleep as a tree, stir %.2f", stir)
                : slept > 0
                        ? String.format("pulling its roots out, %.1f s", slept)
                        : super.status();
    }
}
