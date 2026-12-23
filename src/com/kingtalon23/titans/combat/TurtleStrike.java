package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.TurtleBody;

import org.joml.Vector3d;

import java.util.List;

import javax.annotation.Nullable;

public final class TurtleStrike extends TitanAttack {
    private final TurtleBody k;
    private final double s, q;
    private final Vector3d from = new Vector3d();
    private boolean off;
    private int told, stage;
    private double fade = 1, real, puff;

    public int side;
    public final int limb;
    final boolean cued;
    public double pitch, roll, up, ahead;
    public final double[] joints = new double[6], bend = new double[5];
    public double open, arm, neck;

    public TurtleStrike(TurtleBody k, MoveLibrary.Move m, Vector3d at, boolean cued) {
        super(m);
        this.k = k;
        this.cued = cued;
        s = k.scale;
        q = Math.sqrt(s);
        target.set(at);
        strike.set(at);
        side = k.beside(at) >= 0 ? 1 : -1;
        limb = is("flipper") ? k.flipperFor(at) : is("stamp") ? k.footFor(at) : -1;
        if (limb >= 0) side = limb % 2 == 0 ? 1 : -1;
    }

    public boolean is(String name) {
        return move.name.equals(name);
    }

    public void tick(double dt) {
        real += dt;
        if (off) {
            if ((fade -= dt / (0.9 * q)) <= 0) {
                done = true;
                return;
            }
        } else t += dt / q;
        double f = KinematicRig.ease(fade);
        if (is("drown")) {
            if (!off) sinks(dt, f);
            else {
                roll *= f;
                bend[2] *= f;
            }
            return;
        }
        if (t >= move.end) {
            done = true;
            return;
        }
        if (!locked && t >= move.lock) locked = true;
        if (!locked && limb < 0 && t < 0.5 * move.lock) side = k.beside(target) >= 0 ? 1 : -1;
        if (!locked) strike.set(target);
        double[] b = move.body.isEmpty() ? new double[9] : KeyframedAttack.sample(move.body, t);
        pitch = f * b[0];
        roll = f * b[2] * side;
        up = f * b[3];
        ahead = off ? 0 : b[4];
        double in = KinematicRig.ease(t / 0.3) * KinematicRig.ease((move.end - t) / 0.8) * f;
        if (!move.reach.isEmpty()) {
            double[] v = KeyframedAttack.sample(move.reach, t);
            System.arraycopy(v, 0, joints, 0, 6);
            arm = in;
        }
        if (!move.neck.isEmpty()) {
            double[] v = KeyframedAttack.sample(move.neck, t);
            System.arraycopy(v, 0, bend, 0, 5);
            neck = in;
        }
        open = move.jaws.isEmpty() ? 0 : f * KeyframedAttack.sample(move.jaws, t)[0];
        while (!off && told < move.events.size() && t >= move.events.get(told).t()) {
            String what = move.events.get(told++).what();
            if (what.startsWith("sea "))
                k.shows.at(what.substring(4), new Vector3d(tip()), 1.6 * q);
            else if (what.equals("rolls")) k.foams(roll > 0 ? -1 : 1);
            else {
                if (what.equals("impact")) strike.set(k.onGround(tip()));
                event.accept(what);
            }
        }
    }

    private void sinks(double dt, double f) {
        boolean still = cued || k.over(target);
        if (stage == 0) {
            double u = real / move.with("warns", 6.2);
            k.stir = 0.4 + 0.6 * u;
            neck = KinematicRig.ease(real / 1.5);
            bend[0] = 10 * u;
            bend[1] = 8 * u;
            bend[2] = 6 * u;
            roll = f * 1.6 * Math.sin(2.1 * real) * u;
            if ((puff -= dt) <= 0) {
                puff = 0.45;
                k.shows.at("bubbles", k.face(), 1.8 * q);
                k.shows.at("ring", k.face(), 1.5 * q);
            }
            if (u < 1) return;
            if (!still) {
                done = true;
                k.stir = 0;
                k.log.accept("has got rid of them: it stays up");
                return;
            }
            stage = 1;
            t = 0;
            k.under = true;
            locked = true;
            k.log.accept(
                    String.format("goes under with them, %.1f s after it began to blow", real));
        } else if (stage == 1) {
            k.stir *= Math.exp(-dt);
            roll *= Math.exp(-2 * dt);
            neck = Math.max(0, neck - dt / q);
            if (!k.down() && t < 40 && (still || t < 6)) return;
            stage = 2;
            t = 0;
        } else if (stage == 2) {
            if (t < (still ? move.with("stays", 12) : 1.5)) return;
            stage = 3;
            t = 0;
            k.under = false;
            k.log.accept(
                    still
                            ? "has kept them down long enough and comes up"
                            : "they have let go of it: it comes up");
        } else if (k.afloat() && t > 3 || t > 60) done = true;
    }

    @Override
    public void abort() {
        off = true;
        if (is("drown")) {
            k.under = false;
            k.stir = 0;
        }
    }

    @Override
    public boolean aborted() {
        return off;
    }

    @Override
    public boolean striking() {
        return !off && !is("drown") && t >= move.hitFrom && t <= move.hitTo;
    }

    @Override
    public boolean lost(boolean holds) {
        return limb >= 0 ? k.has(limb) == 0 : is("snap") && !k.head.alive();
    }

    @Override
    public String with() {
        return is("snap") ? "beak" : limb >= 0 ? k.called(limb) : "shell";
    }

    @Override
    public boolean uses(String part) {
        return is("snap")
                ? part.endsWith("head") || part.endsWith("jaw") || part.contains("neck")
                : limb >= 0 && part.contains(TurtleBody.FOUR[limb]);
    }

    @Override
    public double reach(Vector3d p) {
        return switch (move.name) {
            case "flipper", "stamp" -> k.fromFlipper(limb, p);
            case "snap" -> k.fromNeck(p);
            case "wallow" -> k.fromShell(p);
            default -> 1e9;
        };
    }

    @Override
    public Vector3d tip() {
        return is("snap") || is("drown") ? k.face() : limb >= 0 ? k.tipOf(limb) : k.middle();
    }

    @Override
    @Nullable
    Vector3d way() {
        return is("snap") ? new Vector3d(strike).sub(k.hips()).mul(1, 0, 1) : null;
    }

    @Override
    public Vector3d from() {
        return from.set(k.middle());
    }

    @Override
    double left() {
        return Math.max(0, (move.hitFrom - t) * q);
    }

    @Override
    boolean shakes() {
        return is("shellroll");
    }

    static final List<String> ALL =
            List.of("flipper", "snap", "shellroll", "drown", "stamp", "wallow");
}
