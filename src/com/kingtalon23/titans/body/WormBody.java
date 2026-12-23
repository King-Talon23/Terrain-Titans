package com.kingtalon23.titans.body;

import com.kingtalon23.titans.behavior.TitanBehavior;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.behavior.WormLife;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.BurrowController;

import org.joml.Vector3d;

import java.util.function.Function;

import javax.annotation.Nullable;

public final class WormBody extends SerpentBody {
    private static final double HIGH = 22, SLOPE = 72, LEVEL = 10;
    private final double through;
    public boolean lies;

    public WormBody(TitanShape shape, Function<String, Bone> bone, long seed) {
        super(shape, bone, seed);
        double d = 0;
        while (rises(d) < -0.8 * g.back(1) / s) d += 0.5;
        through = d;
    }

    @Override
    double rises(double d) {
        double deep = g.deep();
        if (bowing())
            return -deep
                    + (deep + HIGH)
                            * (KinematicRig.ease(d / SLOPE)
                                    - KinematicRig.ease((d - SLOPE - LEVEL) / SLOPE));
        return -deep
                + (deep + 12) * KinematicRig.ease(d / SLOPE)
                - 12 * KinematicRig.ease((d - SLOPE) / 42);
    }

    private boolean bowing() {
        return under == Under.COMES ? arches : !lies;
    }

    private boolean gaped;

    @Override
    void tick(double dt, KinematicRig.Ground ground) {
        super.tick(dt, ground);
        chases += dt;
        if (under != Under.NO) up = 0;
        else if (v < 1) up += dt;
        if (under != Under.COMES) gaped = false;
        else if (!gaped && gone() > through - 12) {
            gaped = true;
            opens(1, 2.4 * q);
            shows.at("hiss", face(), 1.5 * q);
        }
    }

    private double up;

    public boolean rested(boolean ridden) {
        return up > BurrowController.rule("worm", "up", 12) * q * (ridden ? 2 : 1);
    }

    @Override
    public void atOnce() {
        if (under == Under.NO && v < 1) up = 1e9;
    }

    @Override
    public boolean listens() {
        return true;
    }

    @Override
    boolean lurksBelow() {
        return under == Under.IS;
    }

    @Override
    public boolean fits(MoveLibrary.Move m, Vector3d a, Vector3d moves) {
        return (under != Under.NO
                        || !m.name.equals("burst") && !m.name.equals("breach")
                        || rested(false))
                && super.fits(m, a, moves);
    }

    @Override
    public double suits(MoveLibrary.Move m, Vector3d a) {
        return m.name.equals("burst") || m.name.equals("breach") ? 1 : super.suits(m, a);
    }

    @Override
    public TitanAttack start(MoveLibrary.Move m, Vector3d a) {
        chases = 0;
        if (m.name.equals("breach")) lies = true;
        else if (m.name.equals("burst")) lies = false;
        return super.start(m, a);
    }

    private double chases;

    @Override
    boolean reaches(Vector3d a, boolean strikes) {
        if (!strikes) return super.reaches(a, false);
        double far = runUp(true) * s,
                x = tip().x + Math.sin(way()) * far,
                z = tip().z + Math.cos(way()) * far;
        if (Math.hypot(a.x - x, a.z - z)
                > (6 + Math.min(12, 1.2 * Math.max(0, chases / q - 4))) * s) return false;
        a.x = x;
        a.z = z;
        return true;
    }

    @Override
    public void gives() {
        if (under == Under.GOES || under == Under.IS) {
            lies = false;
            dive((Vector3d) null);
        }
    }

    @Override
    double comes(double d) {
        return d < through - 13 ? BurrowController.rule("worm", "comes", 12) : 19;
    }

    @Override
    double oldFrom() {
        return 40;
    }

    @Override
    public double jowl() {
        return 6.5;
    }

    public void hums() {
        digs.hums(new Vector3d(joints()[1].x, tipLand(), joints()[1].z));
    }

    @Override
    double out() {
        return through;
    }

    @Override
    double over() {
        return arches ? 2 * SLOPE + LEVEL : SLOPE + 42;
    }

    @Override
    double runUp(boolean strikes) {
        return through + 9;
    }

    @Override
    double stillFor() {
        return BurrowController.rule("worm", "still", 1.4) * Math.min(1.2, q / 1.41);
    }

    @Override
    boolean bows() {
        return !lies;
    }

    @Override
    public String lurking() {
        return "burst";
    }

    @Override
    public TitanBehavior life(TitanMind mind, TitanBehavior.Around around, long seed) {
        return new WormLife(mind, this, around, seed);
    }

    public void breach(@Nullable Vector3d at) {
        Vector3d to = at == null ? ahead(60) : new Vector3d(at);
        lies = false;
        if (under == Under.NO) dive(to);
        else burstsAt(to);
    }

    public void heads(Vector3d p) {
        roam = new Vector3d(outside(p));
    }

    @Override
    public void stays() {
        if (under == Under.NO) super.stays();
        else roam = null;
    }

    @Override
    public boolean going() {
        return under == Under.NO ? hasGoal : roam != null || under == Under.GOES;
    }

    @Override
    public void nears(Vector3d a) {
        lies = false;
        if (under == Under.NO) dive((Vector3d) null);
        heads(a);
    }

    @Override
    public void leavesFor(Vector3d p) {
        nears(p);
    }

    @Override
    public void warnsFrom(Vector3d a) {
        if (under == Under.NO) super.warnsFrom(a);
        else hums();
    }

    public boolean swimming() {
        return under == Under.GOES || under == Under.COMES || roam != null || v > 0.5;
    }

    @Override
    public String cues() {
        return "arch, under, dive, out, up, look, coil, yawn, run";
    }

    @Override
    @Nullable
    public String cue(String what, Vector3d by) {
        switch (what) {
            case "arch":
                breach(by);
                return "comes up "
                        + (by == null ? "ahead" : "at " + TitanEngine.formatVector(by))
                        + ", in one bow over the land";
            case "out":
                lies = true;
                break;
            case "under":
                {
                    lies = false;
                    roam = null;
                    super.cue(what, by);
                    if (by != null) heads(by);
                    return "goes through the rock"
                            + (by == null
                                    ? " and stays there"
                                    : " to under " + TitanEngine.formatVector(by));
                }
            case "dive":
                lies = false;
                break;
            case "sleep":
            case "wake":
            case "ridge":
                return null;
            default:
        }
        return super.cue(what, by);
    }

    @Override
    public String posture() {
        if (under == Under.COMES && arches) return "standing over the land in a bow";
        return under == Under.NO && rests ? "lying on the land" : super.posture();
    }
}
