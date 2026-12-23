package com.kingtalon23.titans.world;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.TitanBody;

import org.joml.Vector3d;

import java.util.Random;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.annotation.Nullable;

public final class BaseBoundaryGuard {
    enum Step {
        NO,
        COMES,
        LOOKS,
        WARNS,
        WAITS,
        GOES,
        OUT
    }

    private final TitanBody k;
    private final Random rng;
    private final Consumer<String> log;
    private final Function<Double, Vector3d> away;
    private final Consumer<Vector3d> warns;
    private final double s, q;
    Step step = Step.NO;
    private double time, t, until, again, shut = -1, hold = -1;
    private final Vector3d at = new Vector3d(), dest = new Vector3d();

    public BaseBoundaryGuard(
            TitanBody k,
            long seed,
            Consumer<String> log,
            Function<Double, Vector3d> away,
            Consumer<Vector3d> warns) {
        this.k = k;
        this.log = log;
        this.away = away;
        this.warns = warns;
        rng = new Random(seed * 53 + 3);
        s = k.scale;
        q = Math.sqrt(s);
    }

    static double n(String key, double d) {
        return BaseProtectionRules.n("edge", key, d);
    }

    public boolean busy() {
        return step != Step.NO;
    }

    public static boolean spares(TitanBody k, Vector3d at) {
        if (k.ban == null || k.ban.none()) return false;
        if (k.ban.house(at.x, at.z) < BaseProtectionRules.of(k.shape.kind, "blow", 16, k.scale))
            return true;
        if (!k.hunts()) return false;
        Vector3d c = k.centre();
        double x = at.x - c.x,
                z = at.z - c.z,
                d = Math.max(1, Math.hypot(x, z)),
                on = BaseProtectionRules.of(k.shape.kind, "carries", 30, k.scale);
        return !k.ban.free(c.x, c.z, at.x + x / d * on, at.z + z / d * on, 0);
    }

    public boolean shut() {
        return time < shut;
    }

    public String now() {
        return switch (step) {
            case NO -> "";
            case COMES -> "comes as far as it goes: they are where somebody lives";
            case LOOKS -> "looks at them from outside";
            case WARNS -> "shows them that it is angry";
            case WAITS -> "waits whether they come out";
            case GOES -> "goes its way";
            case OUT -> "gets away from where somebody lives";
        };
    }

    public void stop() {
        if (busy()) {
            k.eases();
            step = Step.NO;
        }
    }

    public void open() {
        stop();
        shut = -1;
    }

    private void to(Step next, double seconds) {
        step = next;
        t = 0;
        until = seconds;
        again = 0;
    }

    private double house() {
        return k.ban.house(k.centre().x, k.centre().z);
    }

    public boolean tick(@Nullable Vector3d they, boolean hurt, double dt) {
        time += dt;
        t += dt;
        if (k.ban == null || k.ban.none()) {
            stop();
            return false;
        }
        Vector3d c = k.centre();
        boolean inside = k.ban.far(c.x, c.z) < (k.steers() ? -25 : -2) * s - 2;
        if (step == Step.OUT || inside && step == Step.NO && time > hold) return out(inside, dt);
        if (they != null) at.set(they);
        else if (step != Step.NO && step != Step.GOES) {
            stop();
            return false;
        }
        if (they != null && hurt && step != Step.GOES && house() < n("awayHurt", 130) * s) {
            goes(n("awayHurt", 130) * s - house() + 15 * s, true);
            return busy();
        }
        double[] e = k.ban.edge(c.x, c.z, at.x, at.z, k.steers() ? k.ban.round : 1);
        double far = e == null ? 0 : Math.hypot(e[0] - c.x, e[1] - c.z);
        switch (step) {
            case NO -> {
                if (they == null || shut()) return false;
                k.stays();
                if (far < n("comes", 120) * s + 20) {
                    to(Step.COMES, n("seconds", 45));
                    log.accept(
                            String.format(
                                    "they are where somebody lives, %.0f blocks off: it goes no"
                                            + " nearer than %.0f blocks to the house",
                                    Math.hypot(at.x - c.x, at.z - c.z), k.ban.berth));
                } else to(Step.LOOKS, n("looks", 2.2) * q);
            }
            case COMES -> {
                k.hasLook = true;
                k.look.set(at).add(0, 1.4, 0);
                if (far < k.nearly() || t > until || t > 1.5 && !k.going()) {
                    k.stays();
                    to(Step.LOOKS, n("looks", 2.2) * q);
                    return true;
                }
                if ((again -= dt) <= 0) {
                    again = 1;
                    k.nears(at);
                }
                k.sprint = far > n("slow", 35) * s + k.nearly();
            }
            case LOOKS, WARNS, WAITS -> {
                k.hasLook = true;
                k.look.set(at).add(0, 1.4, 0);
                if (step != Step.WARNS && (again -= dt) <= 0) {
                    again = 0.5;
                    k.turnsTo(at);
                }
                if (t < until) return true;
                if (step == Step.LOOKS) {
                    to(Step.WARNS, 2.6 * q);
                    k.warnsFrom(at);
                    warns.accept(at);
                } else if (step == Step.WARNS) {
                    k.eases();
                    to(
                            Step.WAITS,
                            KinematicRig.lerp(n("waitFrom", 3), n("waitTo", 6), rng.nextDouble())
                                    * q);
                } else goes(n("away", 80) * s, false);
            }
            case GOES -> {
                if (t > until
                        || t > 2 && !k.going()
                        || Math.hypot(dest.x - c.x, dest.z - c.z) < k.nearly()) {
                    k.stays();
                    stop();
                }
            }
            default -> {}
        }
        return busy();
    }

    private void goes(double far, boolean hurt) {
        k.eases();
        k.hasLook = false;
        shut = time + n("lets", 90);
        Vector3d p = away.apply(far);
        log.accept(
                p == null
                        ? "lets them be"
                        : String.format(
                                hurt
                                        ? "is shot at from where somebody lives: goes out of their"
                                                + " reach, to %.0f %.0f"
                                        : "they do not come out: it goes its way, to %.0f %.0f",
                                p.x,
                                p.z));
        if (p == null) {
            step = Step.NO;
            return;
        }
        dest.set(p);
        k.leavesFor(p);
        k.sprint = hurt;
        to(Step.GOES, n("seconds", 45));
    }

    private boolean out(boolean inside, double dt) {
        Vector3d c = k.centre();
        if (step != Step.OUT) {
            stop();
            if (!k.steers()) k.stays();
            to(Step.OUT, n("seconds", 45) * q);
            log.accept("is where somebody lives: gets out of there first");
        }
        if (!inside && k.ban.far(c.x, c.z) >= 0 || t > until) {
            if (t > until) hold = time + 25;
            k.stays();
            step = Step.NO;
            return false;
        }
        k.hasLook = false;
        if ((again -= dt) <= 0) {
            again = 1.5;
            double[] o = k.ban.out(c.x, c.z, k.ban.round + 3 + k.nearly());
            k.leavesFor(new Vector3d(o[0], c.y, o[1]));
            k.sprint = true;
        }
        return true;
    }
}
