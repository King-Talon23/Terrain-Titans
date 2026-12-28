package com.kingtalon23.titans.body;

import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.physics.GroundPhysics;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.Random;
import java.util.function.BiConsumer;

public final class TortoiseGait {
    public static final int[] ORDER = {0, 3, 1, 2};

    public interface Floor {
        double at(double x, double z);
    }

    final Limb[] leg;
    final Vector3d[] rest;
    private final double s;
    private final Random rng;

    public enum Pace {
        SHELL(1, 0.82, 1),
        BEAR(0.76, 0.76, 0.26),
        LYNX(0.62, 0.69, 0.09),
        RAM(0.67, 0.71, 0.16);
        final double duration, overlap, scatter;

        Pace(double d, double o, double jitter) {
            duration = d;
            overlap = o;
            scatter = jitter;
        }
    }

    public Pace pace = Pace.SHELL;
    private boolean paired;
    int next;
    double since = 9, rock;

    public TortoiseGait(Limb[] leg, Vector3d[] rest, double scale, Random rng) {
        this.leg = leg;
        this.rest = rest;
        s = scale;
        this.rng = rng;
    }

    void reset() {
        next = 0;
        since = 9;
        paired = false;
    }

    double beat(double step) {
        return 1 + 0.3 * Math.sin(Math.PI * KinematicRig.clamp(since / step, 0, 1));
    }

    double error(int i, Vector3d pos, double yaw) {
        Vector3d p = new Vector3d(rest[i]).rotateY(yaw);
        return Math.hypot(p.x + pos.x - leg[i].at.x, p.z + pos.z - leg[i].at.z);
    }

    public void feet(
            double dt,
            boolean busy,
            boolean can,
            Vector3d pos,
            double yaw,
            double v,
            double turn,
            double most,
            double step,
            double hip,
            double lifts,
            Floor floor,
            double none,
            BiConsumer<Limb, Double> landed) {
        feet(
                dt,
                busy,
                can,
                pos,
                yaw,
                v,
                turn,
                most,
                step,
                hip,
                lifts,
                (x, z, near) -> floor.at(x, z),
                null,
                none,
                landed);
    }

    void feet(
            double dt,
            boolean busy,
            boolean can,
            Vector3d pos,
            double yaw,
            double v,
            double turn,
            double most,
            double step,
            double hip,
            double lifts,
            KinematicRig.Ground world,
            @javax.annotation.Nullable TitanBody.Clear clear,
            double none,
            BiConsumer<Limb, Double> landed) {
        since += dt;
        boolean animal = pace != Pace.SHELL;
        double speed = KinematicRig.clamp(Math.abs(v) / (5 * Math.sqrt(s)), 0, 1.7);
        paired = animal && speed > (paired ? 1.02 : 1.13) && Math.abs(turn) < most * 0.65;
        boolean trot = paired;
        int airborne = 0, healthy = 0;
        for (Limb l : leg) {
            if (!l.alive()) continue;
            healthy++;
            boolean had = l.contact;
            l.advance(dt);
            if (!had && l.contact) {
                landed.accept(l, 0d);
                if (clear != null) {
                    GroundPhysics.FootSample fs =
                            GroundPhysics.sampleFoot(
                                    world, l.at.x, l.at.z, l.at.y + 4 * s, yaw, l, 6 * s);
                    if (fs.grounded() && fs.needsCrush())
                        clear.at(l.at.x, l.at.z, Math.max(1.4, l.half * 0.85), fs.y() + 0.5);
                }
                rock = 1;
            }
            if (l.swinging && !l.contact) airborne++;
            if (!animal) busy |= l.swinging && l.u() < 0.82;
        }
        if (busy || !can) return;
        if (animal) {
            step *= pace.duration * KinematicRig.clamp(1.12 - 0.14 * speed, 0.86, 1.12);
            double gap = trot && healthy == 4 ? ((next & 1) == 1 ? 0.12 : 1.06) : pace.overlap;
            if (since < gap * step || airborne >= Math.max(1, healthy - 2)) return;
        }
        int pick = -1;
        double far = 0;
        boolean walks = Math.abs(v) > 0.15 * s || Math.abs(turn) > 0.2 * most;
        for (int k = 0; k < 4; k++) {
            int i = ORDER[(next + k) % 4];
            Limb l = leg[i];
            if (!l.alive() || l.swinging) continue;
            if (walks || l.loose) {
                pick = i;
                break;
            }
            double e = error(i, pos, yaw);
            if (e > 3.5 * s && e > far) {
                far = e;
                pick = i;
            }
        }
        if (pick < 0) return;
        Limb l = leg[pick];
        double ahead = v * step,
                round = yaw + turn * step,
                x = pos.x + Math.sin(yaw) * ahead,
                z = pos.z + Math.cos(yaw) * ahead,
                reach = walks ? 1.35 * step : 0;
        if (animal && walks)
            reach = 0.5 * step * ((trot && healthy == 4 ? 2.36 : 4 * pace.overlap) - 1);
        Vector3d p = new Vector3d(rest[pick]);
        double jitter = 1.6 * s * pace.scatter;
        p.rotateY(round + turn * reach)
                .add(
                        x + Math.sin(round) * v * reach + (rng.nextDouble() - 0.5) * jitter,
                        0,
                        z + Math.cos(round) * v * reach + (rng.nextDouble() - 0.5) * jitter);
        if (animal) {
            l.quick =
                    pace == Pace.LYNX
                            ? (trot ? 0.13 : 0)
                            : KinematicRig.clamp(0.16 * speed + (trot ? 0.22 : 0), 0, 0.55);
            lifts *= pace == Pace.LYNX ? 0.67 : pace == Pace.RAM ? 0.89 : 0.78;
        }
        double maxDrop = hip * 1.45 + 3.0 * s;
        GroundPhysics.FootSample fs =
                GroundPhysics.sampleFoot(world, p.x, p.z, pos.y - hip + 4 * s, round, l, maxDrop);
        if (fs.grounded()) {
            p.y = fs.y() + 0.15 * s;
            double apex =
                    GroundPhysics.arcPeak(
                            world,
                            l.at,
                            p,
                            pos.y - hip + 4 * s,
                            lifts * s * (0.85 + 0.3 * rng.nextDouble()));
            l.swing(
                    p,
                    GroundPhysics.footRot(round, fs.pitch(), fs.roll()),
                    apex,
                    step,
                    0.1,
                    0,
                    0,
                    0);
        } else {
            Vector3d pull = new Vector3d(p).lerp(new Vector3d(pos.x, p.y, pos.z), 0.45);
            GroundPhysics.FootSample rim =
                    GroundPhysics.sampleFoot(
                            world, pull.x, pull.z, pos.y - hip + 4 * s, round, l, maxDrop);
            if (rim.grounded()) {
                pull.y = rim.y() + 0.15 * s;
                double apex =
                        GroundPhysics.arcPeak(
                                world, l.at, pull, pos.y - hip + 4 * s, lifts * 0.7 * s);
                l.swing(
                        pull,
                        GroundPhysics.footRot(round, rim.pitch(), rim.roll()),
                        apex,
                        step,
                        0.1,
                        0,
                        0,
                        0);
            } else {
                p.y = pos.y - hip - 2.5 * s;
                l.swing(
                        p,
                        new Quaterniond().rotationY(round),
                        Math.max(p.y, l.at.y) + lifts * 0.3 * s,
                        step,
                        0.1,
                        0,
                        0,
                        0);
            }
        }
        for (int k = 0; k < 4; k++) if (ORDER[k] == pick) next = (k + 1) % 4;
        since = 0;
    }

    double[] lean(double dt, double q, double lost) {
        double sx = 0, sz = 0, miss = 0;
        for (int i = 0; i < 4; i++) {
            int side = i % 2 == 0 ? 1 : -1;
            if (!leg[i].alive()) miss -= side * lost;
            else if (leg[i].swinging) {
                double u = KinematicRig.bump(leg[i].u());
                sx += side * u;
                sz += (i < 2 ? 1 : -1) * u;
            }
        }
        rock *= Math.exp(-2.2 * dt / q);
        return new double[] {sx, sz, miss};
    }
}
