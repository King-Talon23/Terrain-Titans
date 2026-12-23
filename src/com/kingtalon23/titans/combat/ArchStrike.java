package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.ArchWalker;
import com.kingtalon23.titans.body.KinematicRig;

import org.joml.Vector3d;

import javax.annotation.Nullable;

public final class ArchStrike extends TitanAttack {
    private final ArchWalker k;
    private final KeyframedAttack a;
    private final double s, q;
    public final int side;
    private final Vector3d from = new Vector3d();

    public ArchStrike(ArchWalker k, MoveLibrary.Move m, Vector3d at) {
        super(m);
        this.k = k;
        s = k.s;
        q = k.q;
        target.set(at);
        strike.set(at);
        from.set(k.feet());
        side =
                is("stomp")
                        ? (Math.hypot(at.x - k.foot(1).x, at.z - k.foot(1).z)
                                        < Math.hypot(at.x - k.foot(-1).x, at.z - k.foot(-1).z)
                                ? 1
                                : -1)
                        : k.frame(at).x >= 0 ? 1 : -1;
        a = new KeyframedAttack(m, k, side > 0, at);
        a.event = this::did;
    }

    public boolean is(String name) {
        return move.name.equals(name);
    }

    public void sync() {
        t = a.t;
        locked = a.locked;
        done = a.done;
        if (!locked)
            strike.set(
                    is("stomp")
                            ? foot()
                            : is("crush") ? k.feet() : is("shake") ? k.topAt() : a.strike);
    }

    private void did(String what) {
        Vector3d f = foot();
        switch (what) {
            case "grit" -> {
                k.land.dust("trickle", new Vector3d(f).add(0, 3 * s, 0), q);
                k.land.sound("SFX_Sand_Land", f);
            }
            case "slide" -> {
                k.land.dust("trickle", k.endAt(-side), 1.4 * q);
                k.land.sound("SFX_Sand_Walk", k.endAt(-side));
            }
            case "rain" -> {
                Vector3d u = k.underAt();
                for (int i = -1; i <= 1; i++)
                    k.land.dust(
                            "trickle",
                            new Vector3d(u)
                                    .add(
                                            i * 6 * s * Math.cos(k.yaw()),
                                            0,
                                            -i * 6 * s * Math.sin(k.yaw())),
                            q);
                k.land.sound("SFX_Sand_Land", u);
            }
            case "pour" -> {
                k.land.dust("trickle", k.topAt(), 1.4 * q);
                for (int i = -1; i <= 1; i += 2) k.land.dust("trickle", k.endAt(i), q);
                k.land.sound("SFX_Golem_Sand_Hurt", k.topAt());
            }
            case "swing" -> k.land.sound("SFX_Golem_Sand_Swing", k.endAt(side));
            case "thud" -> {
                k.land.sound("SFX_Golem_Sand_Stomp_Impact", is("crush") ? k.feet() : f);
                if (is("crush")) k.land.effect("slam", k.feet(), 0.8);
            }
            default -> {}
        }
        event.accept(what);
    }

    public double lift() {
        return move.legs.isEmpty() || a.aborted() ? 0 : KeyframedAttack.sample(move.legs, t)[0];
    }

    public double sweepAlong() {
        return move.wings.isEmpty() || a.aborted() ? 0 : KeyframedAttack.sample(move.wings, t)[0];
    }

    public double tuck() {
        return move.jaws.isEmpty() || a.aborted() ? 0 : KeyframedAttack.sample(move.jaws, t)[0];
    }

    Vector3d foot() {
        return k.foot(side);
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
        return !is("shake") && (!k.legL.alive() || !k.legR.alive());
    }

    @Override
    public String with() {
        return switch (move.name) {
            case "stomp" -> "foot";
            case "shake" -> "back";
            default -> "span";
        };
    }

    @Override
    public boolean uses(String name) {
        String part = name.substring(name.lastIndexOf('.') + 1);
        return switch (move.name) {
            case "stomp" -> part.startsWith(side > 0 ? "leg_l_" : "leg_r_");
            case "sweep" -> part.startsWith(side > 0 ? "leg_l_" : "leg_r_");
            case "crush" -> part.equals("torso");
            default -> false;
        };
    }

    @Override
    public double reach(Vector3d p) {
        double arm = MoveLibrary.rule("hit", "armRadius", 4.5) * s;
        return switch (move.name) {
            case "stomp" -> {
                Vector3d f = foot();
                yield Math.hypot(p.x - f.x, p.z - f.z)
                        + Math.max(0, p.y - f.y - 3 * s)
                        - move.with("footRadius", 9) * s
                        + arm;
            }
            case "sweep" -> {
                KinematicRig.Limb l = side > 0 ? k.legL : k.legR;
                yield CombatMoveSelector.toSegment(
                                p, l.lower.pos, l.end != null ? l.end.pos : l.lower.pos)
                        - move.with("legRadius", 7) * s
                        + arm;
            }
            case "crush" -> {
                Vector3d in = k.frame(p), u = k.frame(k.underAt());
                double out =
                        Math.max(0, Math.abs(in.x) - (k.arch.apart() - 4 * s))
                                + Math.max(0, Math.abs(in.z) - 9 * s);
                yield in.y > u.y ? 1e9 : out - arm * 0.5;
            }
            default -> 1e9;
        };
    }

    @Override
    public Vector3d tip() {
        return switch (move.name) {
            case "stomp" -> foot();
            case "sweep" -> {
                KinematicRig.Limb l = side > 0 ? k.legL : k.legR;
                yield l.end != null ? new Vector3d(l.end.pos) : k.endAt(side);
            }
            case "crush" -> k.underAt();
            default -> k.topAt();
        };
    }

    @Override
    Vector3d lands() {
        return is("stomp") ? foot() : is("crush") ? k.feet() : strike;
    }

    @Override
    @Nullable
    Vector3d way() {
        if (!is("sweep")) return null;
        Vector3d fwd = new Vector3d(Math.sin(k.yaw()), 0, Math.cos(k.yaw()));
        return fwd.mul(move.with("turn", 1) >= 0 ? 1 : -1);
    }

    @Override
    public Vector3d from() {
        return is("crush") ? k.underAt() : from.set(k.feet());
    }

    @Override
    double left() {
        return Math.max(0, (move.hitFrom - t) * q);
    }

    @Override
    boolean shakes() {
        return is("shake") || is("crush");
    }
}
