package com.kingtalon23.titans.behavior;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.core.TitanEngine;

import org.joml.Vector3d;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.BiConsumer;

import javax.annotation.Nullable;

public final class CombatLearning {
    private static final Map<String, Double> N = new HashMap<>();

    public static void load() {
        try (InputStream in = CombatLearning.class.getResourceAsStream("/titans/learning.json")) {
            if (in == null) {
                TitanEngine.log("learning.json missing from the jar; using built-in numbers");
                return;
            }
            for (Map.Entry<String, JsonElement> g :
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonObject()
                            .entrySet())
                if (g.getValue() instanceof JsonObject o)
                    for (Map.Entry<String, JsonElement> e : o.entrySet())
                        if (!e.getKey().startsWith("_") && MoveLibrary.scalar(e.getValue()))
                            N.put(g.getKey() + "." + e.getKey(), MoveLibrary.num(e.getValue()));
        } catch (Exception e) {
            TitanEngine.log("learning.json failed to load (" + e + "); using built-in numbers");
        }
    }

    public static double n(String key, double d) {
        return N.getOrDefault(key, d);
    }

    private static final class Loss {
        final String name;
        final TitanBody.Member of;
        final boolean leg, arm;
        double skill;
        int tries, told;
        final Vector3d dropped = new Vector3d();

        Loss(String name, TitanBody.Member of) {
            this.name = name;
            this.of = of;
            leg = of.carries();
            arm = of.strikes();
        }
    }

    private final TitanBody w;
    private final double s, q, rate, hitch, lean, kneel, high, pace, arms, p1, p2;
    private final int habit;
    private final Random rng;
    private final Map<String, Loss> lost = new HashMap<>();
    private int[] state = {};
    public BiConsumer<String, String> say = (kind, text) -> {};
    public int stumbles;
    private double time, last = -99, distrust, blind = -99;
    private double at = 9, dur = 1, rollTo, pitchTo, yawTo, sideTo, dropTo, steps;
    @Nullable private Limb phantom;
    private double still, push = 9;
    public double pitch, roll, yaw, side, up;
    private double glance, nextGlance = 3;
    @Nullable private Vector3d glanceAt;

    public CombatLearning(TitanBody w, long seed) {
        this.w = w;
        s = w.scale;
        q = Math.sqrt(s);
        rng = new Random(seed * 31 + 17);
        rate = between("skill.rateFrom", 0.8, "skill.rateTo", 1.3);
        hitch = n("style.hitch", 0.16) * (2 * rng.nextDouble() - 1);
        lean = n("style.leanDegrees", 3) * (2 * rng.nextDouble() - 1);
        kneel = between("style.kneelFrom", 9, "style.kneelTo", 18);
        high = between("style.highFrom", 0.58, "style.highTo", 0.67);
        pace = between("style.speedFrom", 1.1, "style.speedTo", 1.35);
        arms = n("style.armsOut", 12) * rng.nextDouble();
        habit = 1 + rng.nextInt(2);
        p1 = rng.nextDouble() * 6;
        p2 = rng.nextDouble() * 6;
    }

    private double between(String a, double da, String b, double db) {
        return KinematicRig.lerp(n(a, da), n(b, db), rng.nextDouble());
    }

    public boolean missing() {
        return !lost.isEmpty();
    }

    public double skill() {
        double k = 1;
        for (Loss l : lost.values()) k = Math.min(k, l.skill);
        return k;
    }

    public double clumsy() {
        double u = 0;
        for (Loss l : lost.values()) u = Math.max(u, (1 - l.skill) * (l.leg ? 1 : 0.65));
        return Math.max(u, n("skill.afterHeal", 0.6) * distrust);
    }

    public boolean stumbling() {
        return at < dur || still > 0 && w.lying();
    }

    public boolean still() {
        return still > 0;
    }

    public double speed() {
        if (at < dur) return 0;
        if (lost.isEmpty()) return 1;
        return w.upright()
                ? KinematicRig.lerp(n("clumsy.speedOneArm", 0.75), 1, 1 - clumsy())
                : KinematicRig.lerp(n("clumsy.speed", 0.55), pace, skill());
    }

    public boolean runs() {
        return lost.isEmpty() || clumsy() < 0.35;
    }

    public double rhythm(boolean one) {
        double u = clumsy();
        return lost.isEmpty() && u == 0
                ? 1
                : 1
                        + n("clumsy.uneven", 0.22) * u * (2 * rng.nextDouble() - 1)
                        + hitch * skill() * (one ? 1 : -1);
    }

    public double reach() {
        double u = clumsy();
        return u == 0 ? 1 : 1 - n("clumsy.uneven", 0.22) * u * 1.4 * rng.nextDouble();
    }

    public double kneelPitch() {
        return KinematicRig.lerp(13, kneel, skill());
    }

    public double kneelHeight() {
        return KinematicRig.lerp(0.62, high, skill());
    }

    public double leans() {
        return lost.isEmpty() ? 0 : lean * skill();
    }

    public double armsOut() {
        return lost.isEmpty()
                ? 0
                : n("clumsy.armsOut", 26) * Math.max(clumsy(), at < dur ? 1 : 0) + arms * skill();
    }

    public double phantom(Limb l) {
        return l == phantom && at < dur ? KinematicRig.bump(Math.min(1, at / dur * 1.3)) : 0;
    }

    @Nullable
    public Vector3d looksAt() {
        return glance > 0 ? glanceAt : null;
    }

    public double[] miss() {
        double k = skill(),
                p =
                        time < blind
                                ? 0.8
                                : KinematicRig.lerp(
                                        n("clumsy.missFrom", 0.34), n("clumsy.missTo", 0.05), k);
        if (lost.isEmpty() || rng.nextDouble() > p) return new double[2];
        double far = n("clumsy.missBlocks", 8) * s * (0.7 + 0.6 * rng.nextDouble()),
                a = rng.nextDouble() * Math.PI * 2;
        return new double[] {Math.cos(a) * far, Math.sin(a) * far};
    }

    public String status() {
        if (lost.isEmpty()) return "whole";
        StringBuilder b = new StringBuilder();
        for (Loss l : lost.values())
            b.append(b.isEmpty() ? "" : ", ")
                    .append(String.format("without %s %.2f", l.name, l.skill));
        return b
                + (stumbling() ? ", stumbling" : "")
                + String.format(
                        " | learns at %.2f, style: lean %.1f deg, hitch %.2f, speed %.2f",
                        rate, lean, hitch, pace);
    }

    public boolean set(double k) {
        for (Loss l : lost.values()) {
            l.skill = KinematicRig.clamp(k, 0, 1);
            l.told = (int) (l.skill * 4);
        }
        return !lost.isEmpty();
    }

    public void did(String what, boolean well) {
        distrust = Math.max(0, distrust - 1 / n("skill.healSteps", 4));
        boolean moves = !what.equals("swing");
        for (Loss l : lost.values()) {
            l.skill =
                    Math.min(
                            1,
                            l.skill
                                    + rate
                                            * q
                                            * n("skill." + what, 0.08)
                                            * (well ? 1 : n("skill.fail", 2))
                                            * (l.leg == moves ? 1 : n("skill.other", 0.5)));
            if ((int) (l.skill * 4 + 1e-9) > l.told) {
                l.told = (int) (l.skill * 4 + 1e-9);
                say.accept("SKILL", String.format("%.2f without %s", l.told / 4.0, l.name));
            }
        }
        if (!moves || !w.limps() || at < dur || time - last < 5) return;
        for (Loss l : lost.values())
            if (l.leg
                    && l.tries < habit
                    && l.skill > 0.1
                    && l.skill < n("clumsy.tries", 0.3)
                    && rng.nextDouble() < 0.6) {
                l.tries++;
                double to = l.of.side();
                slip(l.of.limb(), to * 0.8, 0.7, 0);
                say.accept(
                        "STUMBLE",
                        "puts its weight on " + l.name + ", which is gone, and nearly falls");
                did("step", false);
                return;
            }
    }

    public boolean wrongArm() {
        for (Loss l : lost.values())
            if (l.arm && l.tries < habit && l.skill < n("clumsy.tries", 0.3)) {
                l.tries++;
                double to = l.of.side();
                slip(l.of.limb(), -to * 0.8, 0.8, -to * 16);
                say.accept(
                        "STUMBLE", "swings with " + l.name + ", which is gone, and sways after it");
                did("swing", false);
                return true;
            }
        return false;
    }

    public double pause() {
        double u = clumsy();
        return u > 0 && rng.nextDouble() < n("clumsy.pause", 0.3) * u
                ? n("clumsy.pauseSeconds", 0.9) * q * (0.5 + rng.nextDouble())
                : 0;
    }

    private int level(Bone... b) {
        for (int i = 0; i < b.length; i++) if (b[i] != null && !b[i].alive()) return b.length - i;
        return 0;
    }

    private static String own(Bone b) {
        return b.name.substring(b.name.lastIndexOf('.') + 1);
    }

    public void tick(double dt) {
        time += dt;
        List<TitanBody.Member> all = new ArrayList<>(w.members());
        all.add(new TitanBody.Member("head", new Bone[] {w.head}, null, 0, false, false));
        if (state.length == 0) {
            state = new int[all.size()];
            java.util.Arrays.fill(state, -1);
        }
        Bone gone = null;
        TitanBody.Member of = null;
        int worst = 0;
        for (int i = 0; i < state.length; i++) {
            Bone[] b = all.get(i).bones();
            int now = level(b), was = state[i];
            state[i] = now;
            if (was < 0 || now == was) {
                if (was < 0 && now > 0)
                    lost.put(own(b[b.length - now]), new Loss(own(b[b.length - now]), all.get(i)));
                continue;
            }
            lost.values()
                    .removeIf(l -> {
                        for (Bone x : b) if (own(x).equals(l.name)) return true;
                        return false;
                    });
            if (now < was) {
                distrust = 1;
                say.accept("SKILL", own(b[0]) + " is back, it does not trust it yet");
                if (now == 0) continue;
            }
            Bone x = b[b.length - now];
            double before =
                    lost.isEmpty()
                            ? 0
                            : lost.values().stream().mapToDouble(l -> l.skill).average().orElse(0);
            for (Loss l : lost.values()) l.skill *= 0.5;
            for (Loss l : lost.values()) l.told = (int) (l.skill * 4);
            Loss l = new Loss(own(x), all.get(i));
            l.skill = n("skill.keep", 0.35) * before;
            l.dropped.set(x.pos);
            l.dropped.y = w.groundY() + 2 * s;
            lost.put(l.name, l);
            if (now > was && (gone == null || all.get(i).carries())) {
                gone = x;
                of = all.get(i);
                worst = now;
            }
        }
        if (gone != null) stumble(gone, of, worst);
        move(dt);
    }

    private void stumble(Bone x, TitanBody.Member of, int much) {
        Limb l = of.limb();
        boolean again = time - last < n("stumble.again", 5), leg = of.carries(), eyes = x == w.head;
        TitanBody.Fall fall = leg ? w.falls(of) : null;
        boolean other = leg && fall.bare();
        last = time;
        stumbles++;
        double yw = w.yaw(), tx, tz, left = of.side() == 0 ? rng.nextBoolean() ? 1 : -1 : of.side();
        boolean air = leg && l != null && l.swinging && !l.contact;
        Vector3d m = new Vector3d();
        int k = 0;
        for (Limb o : w.supports())
            if (o != l && o.alive() && (!o.swinging || o.contact)) {
                m.add(o.at);
                k++;
            }
        steps = 0;
        phantom = null;
        yawTo = 0;
        String how;
        if (leg) {
            if (k > 0) m.div(k);
            else m.set(w.centre());
            double dx = w.centre().x - m.x, dz = w.centre().z - m.z;
            tx = KinematicRig.clamp((dx * Math.cos(yw) - dz * Math.sin(yw)) / (6 * s), -1, 1);
            tz =
                    KinematicRig.clamp(
                            (dx * Math.sin(yw) + dz * Math.cos(yw) + 0.5 * q * w.speed()) / (7 * s),
                            -0.5,
                            1);
            if (tx * left < 0.55) tx = 0.55 * left;
            if (air) {
                tz = Math.max(tz, 0.85);
                tx *= 0.6;
            }
            if (much == 1 && !air) {
                tx *= 0.6;
                tz *= 0.6;
            }
            how = fall.how();
        } else {
            tx =
                    -left
                            * n("stumble.armDegrees", 11)
                            / n("stumble.rollDegrees", 17)
                            * (eyes ? 0.8 : much == 1 ? 0.6 : 1);
            tz = eyes ? 0.35 : 0.15;
            boolean stands = w.upright();
            steps = stands ? -left * n("stumble.sideSteps", 5) * s * (again ? 0.4 : 1) : 0;
            how =
                    stands
                            ? "steps to the side"
                            : w.lying() ? "jerks on the ground" : "sags and holds itself";
            if (eyes) blind = time + n("stumble.headSeconds", 4) * q;
        }
        double hard = Math.min(1, Math.hypot(tx, tz)),
                share = again ? n("stumble.shortShare", 0.35) : 1;
        dur =
                again
                        ? n("stumble.shortSeconds", 0.7)
                        : Math.min(
                                n("stumble.most", 3),
                                KinematicRig.lerp(
                                                n("stumble.from", 1.5), n("stumble.to", 2.8), hard)
                                        * KinematicRig.clamp(q, 0.85, 1.1));
        if (leg) {
            double m1 = Math.max(1, Math.hypot(tx, tz));
            tx /= m1;
            tz /= m1;
        }
        begin(tx * share, tz * share, 0);
        if (leg && !other) {
            double f = n("stumble.legTip", 2);
            rollTo *= f;
            pitchTo *= f;
            sideTo *= 0.5 + 0.5 * f;
            dropTo *= 0.5 + 0.5 * f;
            top = n("stumble.legTop", 0.17);
        }
        if (leg && fall.flat()) {
            still = again ? 0.3 : n("stumble.lieSeconds", 1.1);
            dur = Math.min(dur, 0.6);
        }
        Loss now = lost.get(own(x));
        glanceAt = null;
        glance = 0;
        nextGlance = dur * 0.6;
        String side = Math.abs(tx) < 0.2 ? "" : tx > 0 ? "left" : "right",
                fore = tz > 0.4 ? "forward" : tz < -0.2 ? "back" : "";
        say.accept(
                "STUMBLE",
                String.format(
                        "lost %s%s, tips %s%s%s, %s, %.1f s%s",
                        own(x),
                        !leg ? "" : air ? " in the middle of a step" : " while it stood on it",
                        side,
                        !side.isEmpty() && !fore.isEmpty() ? " and " : "",
                        fore,
                        how,
                        leg && still > 0 ? dur + still : dur,
                        again ? " (short: cut again at once)" : ""));
        if (now != null) now.tries = 0;
    }

    private void slip(@Nullable Limb l, double tx, double tz, double turn) {
        dur = n("stumble.slipSeconds", 1.1) * KinematicRig.clamp(q, 0.85, 1.3);
        double k = n("stumble.slipShare", 0.55);
        steps = 0;
        phantom = l;
        begin(tx * k, tz * k, turn);
    }

    private void begin(double tx, double tz, double turn) {
        at = 0;
        top = 0.26;
        pitch0 = pitch;
        roll0 = roll;
        yaw0 = yaw;
        side0 = side;
        up0 = up;
        double d = Math.PI / 180;
        rollTo = -tx * n("stumble.rollDegrees", 17) * d;
        pitchTo = tz * n("stumble.pitchDegrees", 19) * d;
        yawTo = turn * d;
        sideTo = tx * n("stumble.sideBlocks", 2.2) * s;
        dropTo = -Math.min(1, Math.hypot(tx, tz)) * n("stumble.dropBlocks", 1.8) * s;
    }

    private double top = 0.26;
    private double pitch0, roll0, yaw0, side0, up0;
    private double wobble;

    private void move(double dt) {
        double f = 0, rest = 0;
        if (at < dur) {
            double u0 = at / dur;
            at += dt;
            double u = Math.min(1, at / dur);
            f =
                    u < top
                            ? KinematicRig.ease(u / top)
                            : (1 - KinematicRig.ease((u - top) / (1 - top)))
                                    * Math.cos(Math.PI * 1.3 * (u - top) / (1 - top));
            rest = u < top ? 1 - KinematicRig.ease(u / top) : 0;
            if (steps != 0) {
                double by = steps * (KinematicRig.ease(u / 0.5) - KinematicRig.ease(u0 / 0.5));
                w.centre().add(by * Math.cos(w.yaw()), 0, -by * Math.sin(w.yaw()));
                w.hurries();
            }
        }
        if (w.lying() && w.flat()) {
            if (still > 0) {
                still -= dt;
                if (still <= 0) push = 0;
            }
        }
        push += dt / (1.3 * q);
        double u = w.lying() ? 0 : clumsy(), t = time / q, d = Math.PI / 180;
        wobble += (u - wobble) * (1 - Math.exp(-2 * dt));
        double a = 0.65 * Math.sin(1.4 * t + p1) + 0.35 * Math.sin(2.1 * t + p2),
                b = 0.6 * Math.sin(1.1 * t + p2) + 0.4 * Math.sin(1.8 * t + p1);
        roll = f * rollTo + rest * roll0 + wobble * n("clumsy.rollDegrees", 4.5) * a * d;
        pitch =
                f * pitchTo
                        + rest * pitch0
                        + wobble * n("clumsy.pitchDegrees", 2.6) * b * d
                        - (w.lying() && push < 1
                                ? KinematicRig.bump(push) * n("stumble.chestUpDegrees", 7) * d
                                : 0);
        yaw = f * yawTo + rest * yaw0;
        side = f * sideTo + rest * side0 - wobble * n("clumsy.sideBlocks", 1.2) * a * s;
        up = Math.min(0, f) * 0 + Math.max(0, f) * dropTo + rest * up0;
        glance -= dt;
        if (lost.isEmpty() || (nextGlance -= dt) > 0) return;
        nextGlance =
                n("clumsy.lookEvery", 6) * q * (0.6 + 0.8 * rng.nextDouble()) / Math.max(0.15, u);
        Loss worst = null;
        for (Loss l : lost.values()) if (worst == null || l.skill < worst.skill) worst = l;
        if (worst == null || worst.skill > 0.7 || worst.of.bones()[0] == w.head) return;
        Bone[] own = worst.of.bones();
        glance = n("clumsy.lookSeconds", 1.1) * q;
        glanceAt =
                time - last > 4
                                && rng.nextDouble() < 0.4
                                && worst.dropped.distance(w.centre().x, w.groundY(), w.centre().z)
                                        < 40 * s
                        ? worst.dropped
                        : own[own[0].alive() ? Math.min(1, own.length - 1) : 0].pos;
    }

    List<Double> style() {
        return new ArrayList<>(List.of(rate, hitch, lean, kneel, high, pace));
    }
}
