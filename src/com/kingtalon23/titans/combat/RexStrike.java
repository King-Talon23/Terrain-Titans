package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.RexWalker;

import org.joml.Vector3d;

import java.util.List;

import javax.annotation.Nullable;

public final class RexStrike extends TitanAttack {
    private final RexWalker k;
    private final KeyframedAttack a;
    private final double s, q;
    public final int side;
    private final Vector3d from = new Vector3d();

    public RexStrike(RexWalker k, MoveLibrary.Move m, Vector3d at) {
        super(m);
        this.k = k;
        s = k.scale;
        q = Math.sqrt(s);
        target.set(at);
        strike.set(at);
        from.set(k.centre());
        side = k.frame(at).x >= 0 ? 1 : -1;
        a = new KeyframedAttack(m, k, side > 0, at);
        a.event = this::did;
    }

    boolean is(String name) {
        return move.name.equals(name);
    }

    public void sync() {
        t = a.t;
        locked = a.locked;
        done = a.done;
        if (!locked || is("bite"))
            strike.set(
                    is("stomp")
                            ? foot()
                            : is("roar")
                                    ? new Vector3d(k.centre().x, k.groundY(), k.centre().z)
                                    : a.strike);
    }

    private void did(String what) {
        switch (what) {
            case "snap" -> k.land.sound("SFX_Rex_Bite", k.snout());
            case "growl" -> k.land.sound("SFX_Rex_Hurt", k.snout());
            case "roar" -> {
                k.land.sound("SFX_Rex_Alerted", k.snout());
                k.land.shed(k.heartAt(), 9 * s);
            }
            case "thud" -> k.land.sound("SFX_Rex_Walk", foot());
            default -> {}
        }
        event.accept(what);
    }

    public double jaws() {
        return a.aborted() || move.jaws.isEmpty() ? 0 : KeyframedAttack.sample(move.jaws, t)[0];
    }

    @Nullable
    public double[] tail() {
        if (move.tail.isEmpty()) return null;
        double[] v = KeyframedAttack.sample(move.tail, t).clone();
        v[4] *= side;
        return v;
    }

    public double shake() {
        if (!is("bite") || a.aborted()) return 0;
        double u =
                KinematicRig.clamp(
                        Math.min(
                                (t - move.with("shakeFrom", 2.0)) / 0.25,
                                (move.with("drops", 3.6) - t) / 0.3),
                        0,
                        1);
        return u
                * Math.toRadians(move.with("shake", 16))
                * Math.sin(2 * Math.PI * move.with("hz", 2.6) * t);
    }

    public double lift() {
        return move.legs.isEmpty() || a.aborted() ? 0 : KeyframedAttack.sample(move.legs, t)[0];
    }

    Vector3d foot() {
        KinematicRig.Limb l = side > 0 ? k.legL : k.legR;
        return new Vector3d(l.at.x, k.groundY(), l.at.z);
    }

    @Override
    public void abort() {
        a.abort();
    }

    @Override
    public boolean aborted() {
        return a.aborted();
    }

    @Override
    boolean secret() {
        return t < 0.3;
    }

    @Override
    public boolean striking() {
        return !a.aborted() && t >= move.hitFrom && t <= move.hitTo;
    }

    @Override
    public boolean lost(boolean holds) {
        return switch (move.name) {
            case "bite" -> !k.jaws();
            case "tailsweep" -> !k.hasTail();
            case "stomp" -> !k.legL.alive() || !k.legR.alive();
            case "roar" -> !k.head.alive();
            default -> false;
        };
    }

    @Override
    public String with() {
        return switch (move.name) {
            case "bite" -> "jaws";
            case "tailsweep" -> "tail";
            case "stomp" -> "foot";
            default -> "roar";
        };
    }

    @Override
    public boolean uses(String part) {
        part = part.substring(part.lastIndexOf('.') + 1);
        return switch (move.name) {
            case "bite" -> part.equals("head") || part.equals("jaw");
            case "tailsweep" -> part.startsWith("tail");
            case "stomp" -> part.startsWith(side > 0 ? "leg_l_" : "leg_r_");
            default -> false;
        };
    }

    @Override
    public double reach(Vector3d p) {
        double arm = MoveLibrary.rule("hit", "armRadius", 4.5) * s;
        return switch (move.name) {
            case "bite" ->
                    CombatMoveSelector.toSegment(p, k.chin(), k.snout())
                            - move.with("jawRadius", 2.4) * s
                            + arm;
            case "tailsweep" -> {
                List<Vector3d> l = k.tailLine();
                double d = 1e9;
                for (int i = 0; i + 1 < l.size(); i++)
                    d = Math.min(d, CombatMoveSelector.toSegment(p, l.get(i), l.get(i + 1)));
                yield d - move.with("tailRadius", 2.2) * s + arm;
            }
            case "stomp" ->
                    Math.hypot(p.x - strike.x, p.z - strike.z)
                            + Math.max(0, Math.abs(p.y - strike.y) - 3)
                            - move.with("footRadius", 5) * s
                            + arm;
            case "roar" ->
                    Math.hypot(p.x - k.snout().x, p.z - k.snout().z)
                            - move.with("roar", 16) * s
                            + arm;
            default -> 1e9;
        };
    }

    @Override
    public Vector3d tip() {
        return switch (move.name) {
            case "tailsweep" -> k.tailTip();
            case "stomp" -> foot();
            default -> k.snout();
        };
    }

    @Override
    Vector3d lands() {
        return is("stomp") ? foot() : strike;
    }

    @Override
    @Nullable
    Vector3d way() {
        Vector3d left = new Vector3d(Math.cos(k.yaw()), 0, -Math.sin(k.yaw()));
        return switch (move.name) {
            case "tailsweep" -> left.mul(side);
            case "bite" -> new Vector3d(Math.sin(k.yaw()), 0, Math.cos(k.yaw()));
            default -> null;
        };
    }

    @Override
    public Vector3d from() {
        return is("roar") ? k.snout() : from.set(k.centre());
    }

    @Override
    double left() {
        return Math.max(0, (move.hitFrom - t) * q);
    }

    @Override
    boolean shakes() {
        return is("stomp") || is("roar");
    }

    @Override
    public boolean gouges() {
        return is("tailsweep") && !a.aborted();
    }

    @Override
    boolean grips() {
        return is("bite") && !a.aborted() && k.jaws();
    }

    @Override
    boolean holds() {
        return is("bite") && !a.aborted() && t < move.with("drops", 3.6) && k.jaws();
    }

    @Override
    Vector3d grip() {
        return new Vector3d(k.snout()).lerp(k.chin(), 0.5);
    }
}
