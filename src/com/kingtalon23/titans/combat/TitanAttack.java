package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.KinematicRig;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.annotation.Nullable;

public abstract class TitanAttack {
    public final MoveLibrary.Move move;
    public final Vector3d target = new Vector3d();
    public final Vector3d strike = new Vector3d();
    public double t;
    public boolean locked, done;
    public Consumer<String> event = s -> {};
    @Nullable Supplier<Vector3d> self;
    final Vector3d outward = new Vector3d(0, 0, 1);
    @Nullable Vector3d gripAt;
    @Nullable KinematicRig.Limb on;

    public TitanAttack(MoveLibrary.Move move) {
        this.move = move;
        toss = move.toss;
    }

    public abstract void abort();

    public abstract boolean aborted();

    void handoff() {
        done = true;
    }

    boolean secret() {
        return false;
    }

    public abstract boolean striking();

    public abstract boolean lost(boolean holds);

    public abstract String with();

    public abstract boolean uses(String part);

    public abstract double reach(Vector3d p);

    public abstract Vector3d tip();

    Vector3d lands() {
        return strike;
    }

    @Nullable
    Vector3d way() {
        return null;
    }

    public abstract Vector3d from();

    double left() {
        return 0;
    }

    boolean air;

    boolean shakes() {
        return false;
    }

    boolean riders() {
        return false;
    }

    public boolean ploughs() {
        return false;
    }

    public boolean gouges() {
        return false;
    }

    boolean grinds() {
        return false;
    }

    boolean grips() {
        return false;
    }

    boolean holds() {
        return false;
    }

    Vector3d grip() {
        return tip();
    }

    boolean firm() {
        return false;
    }

    double flows(Vector3d p) {
        return 0;
    }

    @Nullable final MoveLibrary.Toss toss;
    double waitAt = 9e9;
    final Vector3d load = new Vector3d();
    final Quaterniond loadRot = new Quaterniond();
    double size;
    double turns = 2, skew;
    double steep = 0.5;
    final Vector3d launch = new Vector3d(), spin = new Vector3d(), landing = new Vector3d();
    boolean planned, released, shortOf;
    double fly;

    boolean carrying() {
        return false;
    }

    void carry() {}

    Vector3d hands() {
        return tip();
    }
}
