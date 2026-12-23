package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.MantisBody;

import org.joml.Vector3d;

import javax.annotation.Nullable;

public final class MantisStrike extends TitanAttack {
    private final MantisBody k;
    private final double s, q;
    private boolean off, hopped;
    private double fade = 1;
    private int told;
    final int side;
    private final int hopSide;
    public double pitch,
            yaw,
            roll,
            up,
            ahead,
            aside,
            headPitch,
            headYaw,
            headRoll,
            weight,
            raise,
            cock,
            snap,
            reach,
            hold;

    public MantisStrike(MantisBody k, MoveLibrary.Move m, Vector3d at) {
        super(m);
        this.k = k;
        s = k.scale;
        q = Math.sqrt(s);
        target.set(at);
        strike.set(at);
        side = k.frame(at).x >= 0 ? 1 : -1;
        hopSide = -side;
    }

    double with(String name, double d) {
        return move.with(name, d);
    }

    boolean is(String name) {
        return move.name.equals(name);
    }

    public void tick(double dt) {
        if (off) {
            if ((fade -= dt / (0.6 * q)) <= 0) {
                done = true;
                return;
            }
        } else if (is("hop") && hopped && k.leapT >= 0)
            t = Math.min(t + dt / q, Math.max(t, with("landAt", 0.6)));
        else t += dt / q;
        if (t >= move.end) {
            done = true;
            return;
        }
        if (!locked) {
            strike.set(target);
            if (t >= move.lock) locked = true;
        }
        double f = KinematicRig.ease(fade), d = Math.PI / 180;
        double[] b = move.body.isEmpty() ? new double[9] : KeyframedAttack.sample(move.body, t);
        pitch = f * b[0] * d;
        yaw = f * b[1] * d * side;
        roll = f * b[2] * d * side;
        up = f * b[3] * s;
        ahead = f * b[4] * s;
        aside = f * b[5] * s * side;
        headPitch = b[7] * d;
        headYaw = b[8] * d * side;
        headRoll = 0;
        double[] a =
                move.scythes.isEmpty() ? new double[5] : KeyframedAttack.sample(move.scythes, t);
        raise = f * a[0];
        cock = f * a[1];
        snap = f * a[2];
        reach = f * a[3];
        hold = f * a[4];
        weight = f * KinematicRig.clamp(Math.min(t / 0.3, (move.end - t) / 0.5), 0, 1);
        if (is("hop") && !hopped && !off && t >= with("springAt", 0.3)) {
            hopped = true;
            String no = k.hopTo(hopSide, with("far", 34) * s, target);
            if (no != null) {
                k.log.accept("does not hop: " + no);
                abort();
            }
        }
        if ((is("scythe") || is("grab")) && t < move.lock + 0.2 && !off) {
            Vector3d o = k.frame(new Vector3d(strike).add(0, 1, 0));
            headYaw =
                    KinematicRig.lerp(
                            headYaw, KinematicRig.clamp(Math.atan2(o.x, o.z), -0.6, 0.6), 0.5);
        }
        while (!off && told < move.events.size() && t >= move.events.get(told).t()) {
            String what = move.events.get(told++).what();
            switch (what) {
                case "hiss" -> k.land.sound("SFX_Scarak_Fighter_Alerted", k.muzzle());
                case "rattle" -> {
                    k.land.sound("SFX_Scarak_Seeker_Alerted", k.muzzle());
                    k.land.sound("SFX_Wood_Hit", k.middle());
                }
                case "whoosh" -> k.land.sound("SFX_Fen_Stalker_Attack_Swing", k.forePaws());
                case "chop" -> {
                    Vector3d p = k.forePaws();
                    double gy = k.top(p.x, p.z);
                    strike.set(p.x, gy, p.z);
                    k.land.sound("SFX_Fen_Stalker_Attack_Swipe", p);
                    k.land.sound("SFX_Golem_Earth_Swing_Impact", p);
                    k.land.dust("step", strike, 0.9 * q);
                    event.accept("impact");
                }
                case "snatch" -> k.land.sound("SFX_Fen_Stalker_Attack_Swipe", k.caught());
                case "bite" -> {
                    k.land.sound("SFX_Fen_Stalker_Eat", k.muzzle());
                    k.land.sound("SFX_Wood_Hit", k.muzzle());
                }
                default -> event.accept(what);
            }
        }
    }

    public double drive() {
        if (off) return Double.NaN;
        double from = with("stepFrom", 0.5), to = move.hitFrom;
        return (is("scythe") || is("grab")) && t > from && t < to
                ? with("step", 0)
                        * s
                        / q
                        * Math.sin(Math.PI * KinematicRig.clamp((t - from) / (to - from), 0, 1))
                : 0;
    }

    public boolean whips() {
        return !off
                && (is("scythe") || is("grab"))
                && t > move.hitFrom - 0.4
                && t < move.hitTo + 0.3;
    }

    public boolean holdsFeet() {
        return !off && !is("hop");
    }

    public boolean turns() {
        return !off && !is("hop") && !is("threat") && t < move.lock + 0.3;
    }

    @Override
    public void abort() {
        off = true;
    }

    @Override
    public boolean gouges() {
        return !off && is("scythe");
    }

    @Override
    public boolean aborted() {
        return off;
    }

    @Override
    boolean secret() {
        return t < 0.3;
    }

    @Override
    public boolean striking() {
        return !off && t >= move.hitFrom && t <= move.hitTo;
    }

    @Override
    boolean shakes() {
        return false;
    }

    @Override
    boolean riders() {
        return false;
    }

    @Override
    boolean grips() {
        return is("grab") && !off && k.arm(1) && k.arm(-1);
    }

    @Override
    boolean holds() {
        return is("grab") && !off && t < with("drops", 3.3) && k.arm(1) && k.arm(-1);
    }

    @Override
    Vector3d grip() {
        return k.caught();
    }

    @Override
    boolean firm() {
        return false;
    }

    @Override
    public boolean lost(boolean holds) {
        return switch (move.name) {
            case "scythe" -> !k.horns();
            case "grab" -> !(k.arm(1) && k.arm(-1));
            case "hop" -> k.legs() < 4;
            default -> false;
        };
    }

    @Override
    public String with() {
        return switch (move.name) {
            case "scythe", "grab" -> "scythes";
            case "threat" -> "display";
            default -> "legs";
        };
    }

    @Override
    public boolean uses(String part) {
        String p = MantisBody.part(part);
        return (is("scythe") || is("grab")) && p.startsWith("arm_");
    }

    @Override
    public double reach(Vector3d p) {
        double hit = MoveLibrary.rule("hit", "armRadius", 4.5) * s;
        return switch (move.name) {
            case "scythe" -> {
                double best = 1e9;
                for (int sd = -1; sd <= 1; sd += 2)
                    if (k.arm(sd))
                        best =
                                Math.min(
                                        best,
                                        Math.min(
                                                seg(p, k.knee(sd), k.onArm(sd, 1)),
                                                seg(p, k.onArm(sd, 0), k.onArm(sd, 1))));
                yield best - with("blade", 3) * s + hit;
            }
            case "grab" -> k.caught().distance(p) - with("arms", 6) * s + hit;
            default -> 1e9;
        };
    }

    private static double seg(Vector3d p, Vector3d a, Vector3d b) {
        Vector3d ab = new Vector3d(b).sub(a), ap = new Vector3d(p).sub(a);
        double u = KinematicRig.clamp(ap.dot(ab) / Math.max(1e-6, ab.lengthSquared()), 0, 1);
        return ab.mul(u).add(a).distance(p);
    }

    @Override
    public Vector3d tip() {
        return is("scythe") ? k.pawAt(side) : is("grab") ? k.caught() : k.pos;
    }

    @Override
    Vector3d lands() {
        return is("scythe") ? k.forePaws() : is("grab") ? k.caught() : strike;
    }

    @Override
    @Nullable
    Vector3d way() {
        return is("threat") || is("hop") ? null : new Vector3d(k.ahead()).add(0, -0.3, 0);
    }

    @Override
    public Vector3d from() {
        return k.pos;
    }

    @Override
    double left() {
        return Math.max(0, (move.hitFrom - t) * q);
    }
}
