package com.kingtalon23.titans.body;

import com.kingtalon23.titans.behavior.CombatLearning;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.combat.ImprovisedAttacks;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.physics.GroundPhysics;
import com.kingtalon23.titans.shape.SandwichShape;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Vector3d;

import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;

import javax.annotation.Nullable;

public final class SandwichBody extends TitanBody {
    private final double s, q;
    private final double halfW, halfH, halfT;
    @Nullable private final Bone glasses;
    private final Vector3d pos = new Vector3d();
    private double yaw, gY = Double.NaN, v;
    private boolean flipped;
    private double glassSlide;
    private double flopPitch, waddleRoll, jumpY, waddlePhase;
    @Nullable private FlopAttack act;

    public SandwichBody(TitanShape g, Function<String, Bone> bone, long seed) {
        super(g, bone, "body");
        s = scale;
        q = Math.sqrt(s);
        halfW = SandwichShape.HALF_W * s;
        halfH = SandwichShape.HALF_H * s;
        halfT = SandwichShape.HALF_T * s;
        glasses = bone.apply("glasses");
        learn = new CombatLearning(this, seed);
    }

    private final GroundPhysics.State phys = new GroundPhysics.State(0);

    public static void load() {}

    @Override
    void tick(double dt, Ground world) {
        if (!started) {
            started = true;
            pos.set(root.pos);
            Vector3d f = root.rot.transform(new Vector3d(0, 0, 1));
            yaw = Math.atan2(f.x, f.z);
            gY = pos.y - halfH;
            double g = world.top(pos.x, pos.z, gY + 6 * s);
            if (!Double.isNaN(g)) gY = g;
            phys.fallStartY = gY;
        }
        learn.tick(dt);
        reflex.tick(dt, 1);

        if (act == null || !act.slammed) {
            GroundPhysics.BellySample belly =
                    GroundPhysics.sampleBelly(
                            world, pos.x, pos.z, gY + 4 * s, yaw, halfW * 0.65, halfT * 0.65);
            double sampled = belly.hasGround() ? belly.maxY() : world.top(pos.x, pos.z, gY + 8 * s);
            if (!Double.isNaN(sampled)) {
                if (phys.airborne || sampled < gY - 2.5 * s) {
                    if (!phys.airborne) phys.fallStartY = gY;
                    phys.airborne = true;
                    phys.vy -= GroundPhysics.GRAVITY * dt;
                    gY += phys.vy * dt;
                    if (gY <= sampled) {
                        double drop = Math.max(0, phys.fallStartY - sampled);
                        gY = sampled;
                        phys.airborne = false;
                        phys.vy = 0;
                        if (drop > 4.0) {
                            onFell.run();
                            onGroundImpact.accept(drop, new Vector3d(pos.x, gY, pos.z));
                        }
                    }
                } else {
                    if (!phys.airborne) phys.fallStartY = gY;
                    phys.airborne = false;
                    phys.vy = 0;
                    gY += (sampled - gY) * Math.min(1, 8 * dt);
                }
            }
        }

        if (act != null) {
            act.tick(dt);
            if (act.done) act = null;
        } else {
            flopPitch *= Math.exp(-8 * dt);
            jumpY *= Math.exp(-8 * dt);
            moveIdle(dt);
        }

        double baseP = flipped ? Math.PI : 0.0;
        double effP = baseP + flopPitch;
        double lift =
                Math.abs(Math.cos(effP)) * (halfH + 1.2 * s)
                        + Math.abs(Math.sin(effP)) * halfT
                        + Math.abs(Math.sin(waddleRoll)) * halfW * 0.35;
        pos.y = gY + lift + jumpY;

        double rMul = act != null ? 0.0 : 0.2;
        root.pos.set(pos);
        root.rot
                .rotationY(yaw + reflex.yaw * rMul)
                .rotateX(effP + reflex.pitch * rMul)
                .rotateZ(waddleRoll + reflex.roll * rMul);

        if (glasses != null && glasses.alive()) {
            double want = flipped ? 1.0 : 0.0;
            double speed = 1.15 / q;
            if (glassSlide < want) glassSlide = Math.min(want, glassSlide + speed * dt);
            else if (glassSlide > want) glassSlide = Math.max(want, glassSlide - speed * dt);

            double zFace = halfT - 0.35 * s;
            double yTop = halfH + 4.2 * s;
            double ly, lz, pitch;
            if (flipped) {
                double p = glassSlide;
                if (p < 0.45) {
                    double w = KinematicRig.ease(p / 0.45);
                    ly = KinematicRig.lerp(6.2 * s, -yTop, w);
                    lz = zFace;
                    pitch = 0.0;
                } else if (p < 0.72) {
                    double w = KinematicRig.ease((p - 0.45) / 0.27);
                    ly = -yTop - Math.sin(Math.PI * w) * 1.4 * s;
                    lz = KinematicRig.lerp(zFace, -zFace, w);
                    pitch = Math.PI * w;
                } else {
                    double w = KinematicRig.ease((p - 0.72) / 0.28);
                    ly = KinematicRig.lerp(-yTop, -6.2 * s, w);
                    lz = -zFace;
                    pitch = Math.PI;
                }
            } else {
                double p = 1.0 - glassSlide;
                if (p < 0.45) {
                    double w = KinematicRig.ease(p / 0.45);
                    ly = KinematicRig.lerp(-6.2 * s, yTop, w);
                    lz = -zFace;
                    pitch = Math.PI;
                } else if (p < 0.72) {
                    double w = KinematicRig.ease((p - 0.45) / 0.27);
                    ly = yTop + Math.sin(Math.PI * w) * 1.4 * s;
                    lz = KinematicRig.lerp(-zFace, zFace, w);
                    pitch = Math.PI + Math.PI * w;
                } else {
                    double w = KinematicRig.ease((p - 0.72) / 0.28);
                    ly = KinematicRig.lerp(yTop, 6.2 * s, w);
                    lz = zFace;
                    pitch = 0.0;
                }
            }
            glasses.offset.set(0.0, ly, lz);
            glasses.local.identity().rotateX(pitch);
            glasses.follow();
        }
    }

    private void moveIdle(double dt) {
        v = 0;
        double wantRoll = 0;
        if (hasGoal) {
            double dx = goal.x - pos.x, dz = goal.z - pos.z;
            double dist = Math.hypot(dx, dz);
            double targetYaw = Math.atan2(dx, dz);
            double diff = KinematicRig.wrap(targetYaw - yaw);
            moving = moving ? dist > stopAt + 1.5 * s : dist > stopAt + slack + 3 * s;

            double turnRate = (moving ? 1.8 : 1.3) / q;
            if (Math.abs(diff) > Math.toRadians(moving ? 5 : faceWithin)) {
                double step = KinematicRig.clamp(diff, -turnRate * dt, turnRate * dt);
                yaw = KinematicRig.wrap(yaw + step);
                waddlePhase += dt * (moving ? 4.2 : 2.6) / cadenceScale();
                wantRoll = Math.sin(waddlePhase) * Math.toRadians(13);
            }
            if (moving) {
                double spd = (sprint ? 10.0 : 5.6) * speedScale();
                waddlePhase += dt * (sprint ? 5.5 : 3.4) / cadenceScale();
                wantRoll = Math.sin(waddlePhase) * Math.toRadians(sprint ? 18 : 13);
                double pulse = 0.55 + 0.45 * Math.abs(Math.cos(waddlePhase));
                v = spd * pulse * Math.max(0.2, Math.cos(diff));
                double mx = Math.sin(yaw) * v * dt;
                double mz = Math.cos(yaw) * v * dt;
                if (!phys.airborne && rock != null) {
                    GroundPhysics.WallResult mv =
                            GroundPhysics.resolveHorizontal(
                                    pos,
                                    mx,
                                    mz,
                                    yaw,
                                    halfW * 0.75,
                                    halfT * 0.75,
                                    gY,
                                    2.5 * s,
                                    halfH * 2.0,
                                    heavyCrusher(),
                                    rock,
                                    clear);
                    mx = mv.dx();
                    mz = mv.dz();
                }
                pos.x += mx;
                pos.z += mz;
                if (dist <= stopAt + 1.5 * s && slack == 0) halt();
            }
        } else if (hasLook) {
            double diff = KinematicRig.wrap(Math.atan2(look.x - pos.x, look.z - pos.z) - yaw);
            if (Math.abs(diff) > Math.toRadians(4)) {
                yaw =
                        KinematicRig.wrap(
                                yaw + KinematicRig.clamp(diff, -1.6 * dt / q, 1.6 * dt / q));
                waddlePhase += dt * 4.2 / q;
                wantRoll = Math.sin(waddlePhase) * Math.toRadians(15);
            }
        }
        waddleRoll += (wantRoll - waddleRoll) * Math.min(1, 9 * dt);
    }

    @Override
    public boolean ready() {
        return started && act == null;
    }

    @Override
    public boolean standing() {
        return ready();
    }

    @Override
    public double yaw() {
        return yaw;
    }

    @Override
    public Vector3d centre() {
        return new Vector3d(pos.x, gY, pos.z);
    }

    @Override
    public Vector3d middle() {
        return new Vector3d(pos);
    }

    @Override
    public Vector3d face() {
        return new Vector3d(
                pos.x + Math.sin(yaw) * halfT, pos.y + halfH * 0.4, pos.z + Math.cos(yaw) * halfT);
    }

    @Override
    public Vector3d hips() {
        return new Vector3d(
                pos.x - Math.sin(yaw) * halfT, gY + halfH * 0.5, pos.z - Math.cos(yaw) * halfT);
    }

    @Override
    public double groundY() {
        return gY;
    }

    @Override
    public double speed() {
        return v;
    }

    @Override
    public double climbs() {
        return 5 * s;
    }

    @Override
    public String posture() {
        return act != null ? act.move.name : moving ? "waddling" : "standing";
    }

    @Override
    public String stance() {
        return posture() + (flipped ? " (side B glasses up)" : " (side A glasses up)");
    }

    @Override
    public String status() {
        return stance();
    }

    @Override
    public List<Member> members() {
        return List.of();
    }

    @Override
    public List<Limb> limbs() {
        return List.of();
    }

    @Override
    public List<Limb> supports() {
        return List.of();
    }

    @Override
    public boolean whole() {
        return true;
    }

    @Override
    public Fall falls(Member lost) {
        return new Fall(false, false, "flops on");
    }

    @Override
    public double comes() {
        return 18 * s;
    }

    @Override
    public boolean fits(MoveLibrary.Move m, Vector3d at, Vector3d moves) {
        if (!ready()) return false;
        double d = Math.hypot(at.x - pos.x, at.z - pos.z);
        return d <= m.far * s + halfH && Math.abs(at.y - gY) <= 14 * s;
    }

    @Override
    @Nullable
    public String cannot(MoveLibrary.Move m) {
        return ready() ? null : "mid-flop";
    }

    @Override
    public TitanAttack start(MoveLibrary.Move m, Vector3d at) {
        halt();
        act = new FlopAttack(m, at);
        return act;
    }

    @Override
    public Set<String> madeUp() {
        return Set.of();
    }

    @Override
    public List<ImprovisedAttacks.Plan> plans(
            Vector3d target, boolean rider, Ground world, Random rng) {
        return List.of();
    }

    @Override
    public TitanAttack start(ImprovisedAttacks.Plan p, Vector3d at) {
        throw new IllegalStateException("no improv");
    }

    public final class FlopAttack extends TitanAttack {
        private boolean aborted, slammed;
        private double slamT;
        private final double startX, startZ, dirX, dirZ, targetYaw;

        FlopAttack(MoveLibrary.Move m, Vector3d at) {
            super(m);
            target.set(at);
            double dx = at.x - pos.x, dz = at.z - pos.z;
            targetYaw = (dx * dx + dz * dz > 1e-4) ? Math.atan2(dx, dz) : yaw;
            dirX = Math.sin(targetYaw);
            dirZ = Math.cos(targetYaw);
            startX = pos.x;
            startZ = pos.z;
            strike.set(pos.x + dirX * (halfH * 1.15), gY, pos.z + dirZ * (halfH * 1.15));
        }

        void tick(double dt) {
            t += dt / q;
            if (aborted) {
                flopPitch *= Math.exp(-8 * dt);
                waddleRoll *= Math.exp(-8 * dt);
                jumpY *= Math.exp(-8 * dt);
                if (Math.abs(flopPitch) < 0.05 && jumpY < 0.2) done = true;
                return;
            }
            if (move.name.equals("toastpop")) tickToastPop(dt);
            else if (move.name.equals("sideflop")) tickSideFlop(dt);
            else tickForwardFlop(dt);
        }

        private void tickForwardFlop(double dt) {
            jumpY = 0;
            if (t < 0.55) {
                double diff = KinematicRig.wrap(targetYaw - yaw);
                if (Math.abs(diff) > Math.toRadians(2)) {
                    yaw =
                            KinematicRig.wrap(
                                    yaw + KinematicRig.clamp(diff, -6.5 * dt / q, 6.5 * dt / q));
                    waddlePhase += dt * 5.6 / q;
                    waddleRoll = Math.sin(waddlePhase) * Math.toRadians(14);
                } else {
                    yaw = targetYaw;
                    waddleRoll *= Math.exp(-10 * dt);
                }
                double u = KinematicRig.ease(t / 0.55);
                flopPitch = -Math.toRadians(28) * u;
            } else if (t < 1.05) {
                yaw = targetYaw;
                waddleRoll *= Math.exp(-12 * dt);
                double u = (t - 0.55) / 0.50;
                double ease = u * u * (2.2 - 1.2 * u);
                flopPitch =
                        KinematicRig.lerp(-Math.toRadians(28), Math.PI * 0.5, Math.min(1, ease));
                pos.x = startX + dirX * (halfH * 0.85 * Math.min(1, u));
                pos.z = startZ + dirZ * (halfH * 0.85 * Math.min(1, u));
                if (u >= 0.92 && !slammed) triggerSlam();
            } else if (t < 1.45) {
                flopPitch = Math.PI * 0.5;
                if (!slammed) triggerSlam();
            } else if (t < 2.25) {
                double u = KinematicRig.ease((t - 1.45) / 0.80);
                flopPitch = KinematicRig.lerp(Math.PI * 0.5, Math.PI, u);
                pos.x = startX + dirX * (halfH * (0.85 + 0.85 * u));
                pos.z = startZ + dirZ * (halfH * (0.85 + 0.85 * u));
            } else {
                flipped = !flipped;
                flopPitch = 0;
                done = true;
            }
        }

        private void tickToastPop(double dt) {
            waddleRoll *= Math.exp(-10 * dt);
            if (t < 0.45) {
                double u = KinematicRig.ease(t / 0.45);
                flopPitch = -Math.toRadians(14) * u;
                jumpY = -1.8 * s * u;
            } else if (t < 1.65) {
                double u = (t - 0.45) / 1.20;
                jumpY = 16.0 * s * Math.sin(Math.PI * u);
                flopPitch = Math.PI * KinematicRig.ease(u);
                pos.x = startX + dirX * (halfH * 1.2 * u);
                pos.z = startZ + dirZ * (halfH * 1.2 * u);
                if (u >= 0.94 && !slammed) triggerSlam();
            } else if (t < 2.0) {
                jumpY = 0;
                flopPitch = Math.PI;
                if (!slammed) triggerSlam();
            } else {
                flipped = !flipped;
                flopPitch = 0;
                jumpY = 0;
                done = true;
            }
        }

        private void tickSideFlop(double dt) {
            flopPitch *= Math.exp(-10 * dt);
            jumpY = 0;
            if (t < 0.45) {
                waddleRoll = -Math.toRadians(24) * KinematicRig.ease(t / 0.45);
            } else if (t < 0.95) {
                double u = (t - 0.45) / 0.50;
                waddleRoll = KinematicRig.lerp(-Math.toRadians(24), Math.PI * 0.5, u * u);
                if (u >= 0.92 && !slammed) triggerSlam();
            } else if (t < 1.35) {
                waddleRoll = Math.PI * 0.5;
            } else if (t < 2.05) {
                waddleRoll =
                        KinematicRig.lerp(Math.PI * 0.5, 0, KinematicRig.ease((t - 1.35) / 0.70));
            } else {
                waddleRoll = 0;
                done = true;
            }
        }

        private void triggerSlam() {
            slammed = true;
            slamT = t;
            strike.set(pos.x, gY, pos.z);
            onFell.run();
            clear.at(pos.x, pos.z, halfW * 1.25, gY - 2 * s);
            event.accept("slam");
        }

        @Override
        public void abort() {
            aborted = true;
        }

        @Override
        public boolean aborted() {
            return aborted;
        }

        @Override
        public boolean striking() {
            return slammed && (t - slamT) < 0.35;
        }

        @Override
        public boolean lost(boolean holds) {
            return false;
        }

        @Override
        public String with() {
            return "body";
        }

        @Override
        public boolean uses(String part) {
            return "body".equals(part);
        }

        @Override
        public double reach(Vector3d p) {
            return Math.max(0, Math.hypot(p.x - pos.x, p.z - pos.z) - halfW * 1.2);
        }

        @Override
        public Vector3d tip() {
            return new Vector3d(pos.x, gY + 1, pos.z);
        }

        @Override
        public Vector3d from() {
            return new Vector3d(pos);
        }

        @Override
        public boolean gouges() {
            return slammed && (t - slamT) < 0.3;
        }

        @Override
        public boolean ploughs() {
            return true;
        }
    }
}
