package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.WhaleBody;

import org.joml.Vector3d;

import javax.annotation.Nullable;

public final class DuneStrike extends TitanAttack {
    private final WhaleBody k;
    private final double s, q;
    private boolean off;
    private int told;
    private double fade = 1;
    public double pitch, up, ahead;
    public final double[] tail = new double[4];

    public DuneStrike(WhaleBody k, MoveLibrary.Move m, Vector3d at) {
        super(m);
        this.k = k;
        s = k.scale;
        q = Math.sqrt(s);
        target.set(at);
        strike.set(at);
    }

    public boolean is(String name) {
        return move.name.equals(name);
    }

    private boolean bursts() {
        return move.name.endsWith("breach");
    }

    private boolean frost() {
        return move.name.equals("frostblow");
    }

    public void tick(double dt) {
        if (off) {
            if ((fade -= dt / (1.2 * q)) <= 0) {
                done = true;
                return;
            }
        } else t += dt / q;
        if (t >= move.end) {
            done = true;
            return;
        }
        if (!locked && t >= move.lock) locked = true;
        if (!locked) strike.set(target);
        double f = KinematicRig.ease(fade);
        double[] b = move.body.isEmpty() ? new double[9] : KeyframedAttack.sample(move.body, t);
        pitch = f * b[0];
        up = f * b[3];
        ahead = off ? 0 : b[4];
        if (!move.tail.isEmpty()) {
            double[] v = KeyframedAttack.sample(move.tail, t);
            for (int i = 0; i < 4; i++) tail[i] = f * v[i];
        }
        while (!off && told < move.events.size() && t >= move.events.get(told).t()) {
            String what = move.events.get(told++).what();
            Vector3d at = new Vector3d(tip());
            at.y = Double.isNaN(k.surface()) ? at.y : k.surface();
            if (what.equals("dig")) k.hole(at, move.with("hole", 12) * s, move.with("holeDeep", 4));
            else if (what.startsWith("sand ") || what.startsWith("ice "))
                k.show(
                        what.substring(what.indexOf(' ') + 1),
                        frost() ? k.frostAt() : at,
                        move.with("size", 2.4) * q);
            else {
                if (what.equals("impact")) strike.set(at);
                event.accept(what);
            }
        }
    }

    @Override
    public void abort() {
        off = true;
    }

    @Override
    public boolean aborted() {
        return off;
    }

    @Override
    public boolean striking() {
        return !off && t >= move.hitFrom && t <= move.hitTo;
    }

    @Override
    public boolean lost(boolean holds) {
        return bursts() ? !k.head.alive() : frost() ? false : !k.flukeAlive();
    }

    @Override
    public String with() {
        return bursts() ? "head" : frost() ? "breath" : "fluke";
    }

    @Override
    public boolean uses(String part) {
        return bursts()
                ? part.endsWith("head") || part.endsWith("jaw") || part.endsWith("back_1")
                : frost()
                        ? part.endsWith("back_1")
                        : part.endsWith("fluke") || part.endsWith("stock");
    }

    @Override
    public double reach(Vector3d p) {
        if (frost()) {
            Vector3d c = k.frostAt();
            return Math.abs(p.y - c.y) > move.with("frostHigh", 10) * s
                    ? 1e9
                    : Math.max(0, Math.hypot(p.x - c.x, p.z - c.z) - move.with("frostR", 20) * s);
        }
        return bursts() ? k.fromFront(p) : is("flukeslam") || is("iceslam") ? k.fromFluke(p) : 1e9;
    }

    @Override
    public Vector3d tip() {
        return bursts() ? k.snout() : frost() ? k.frostAt() : k.flukeTip();
    }

    @Override
    @Nullable
    Vector3d way() {
        return bursts() ? new Vector3d(0, 0, 0).set(strike).sub(k.centre()).mul(1, 0, 1) : null;
    }

    @Override
    public Vector3d from() {
        return tip();
    }

    @Override
    double left() {
        return Math.max(0, (move.hitFrom - t) * q);
    }

    @Override
    boolean shakes() {
        return false;
    }
}
