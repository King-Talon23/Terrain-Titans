package com.kingtalon23.titans.physics;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.annotation.Nullable;

public final class GroundPhysics {
    public static final double GRAVITY = 28.0;

    public static int settle(
            Ground terrain,
            List<TitanSpawner.Built> parts,
            double x,
            int y,
            double z,
            Quaterniond rot) {
        java.util.Map<Long, Integer> bottom = new java.util.HashMap<>();
        Vector3d point = new Vector3d();
        for (TitanSpawner.Built part : parts)
            for (TitanPart.Cell c : part.map) {
                int localY = c.y() + part.min[1];
                if (localY > 12) continue;
                rot.transform(point.set(c.x() + part.min[0] + 0.5, 0, c.z() + part.min[2] + 0.5));
                long key =
                        TitanShape.key(
                                (int) Math.floor(x + point.x), 0, (int) Math.floor(z + point.z));
                bottom.merge(key, localY, Math::min);
            }
        int height = y;
        for (var entry : bottom.entrySet()) {
            double top =
                    terrain.top(TitanShape.kx(entry.getKey()), TitanShape.kz(entry.getKey()), y);
            if (Double.isFinite(top))
                height = Math.max(height, (int) Math.ceil(top) - entry.getValue());
        }
        return height;
    }

    public record FootSample(
            boolean grounded, double y, double pitch, double roll, boolean needsCrush) {}

    public static FootSample sampleFoot(
            Ground g, double x, double z, double nearY, double yaw, Limb l, double maxDrop) {
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        double toe = Math.max(1.0, Math.abs(l.toe));
        double heel = Math.max(1.0, Math.abs(l.heel));
        double half = Math.max(1.0, l.half);

        double[][] pts = {
            {x, z},
            {x + sin * toe, z + cos * toe},
            {x - sin * heel, z - cos * heel},
            {x + cos * half, z - sin * half},
            {x - cos * half, z + sin * half}
        };

        double[] hs = new double[5];
        double[] valid = new double[5];
        int vn = 0;
        double minReach = nearY - maxDrop;

        double probeY = nearY + 1.0;
        for (int i = 0; i < 5; i++) {
            double h = g.top(pts[i][0], pts[i][1], probeY);
            if (!Double.isNaN(h) && h >= minReach) {
                hs[i] = h;
                valid[vn++] = h;
            } else {
                hs[i] = Double.NaN;
            }
        }

        if (vn == 0) {
            return new FootSample(false, minReach, 0, 0, false);
        }

        Arrays.sort(valid, 0, vn);
        int idx = vn / 2;
        double soleY = valid[idx];
        if (!Double.isNaN(hs[0]) && hs[0] > soleY && hs[0] - valid[0] <= 3.5) {
            soleY = hs[0];
        }
        boolean needsCrush = (valid[vn - 1] - valid[0]) >= 1.0 && (valid[vn - 1] - valid[0]) <= 3.5;

        double hF = Double.isNaN(hs[1]) ? soleY : hs[1];
        double hB = Double.isNaN(hs[2]) ? soleY : hs[2];
        double hL = Double.isNaN(hs[3]) ? soleY : hs[3];
        double hR = Double.isNaN(hs[4]) ? soleY : hs[4];

        double maxTilt = Math.toRadians(30);
        double pitch =
                KinematicRig.clamp(
                        Math.atan2(hF - hB, Math.max(1.0, toe + heel)), -maxTilt, maxTilt);
        double roll =
                KinematicRig.clamp(Math.atan2(hL - hR, Math.max(1.0, 2 * half)), -maxTilt, maxTilt);

        return new FootSample(true, soleY, pitch, roll, needsCrush);
    }

    public static Quaterniond footRot(double yaw, double slopePitch, double slopeRoll) {
        return new Quaterniond().rotationY(yaw).rotateX(-slopePitch).rotateZ(slopeRoll);
    }

    public static double arcPeak(Ground g, Vector3d from, Vector3d to, double nearY, double lift) {
        double baseHi = Math.max(from.y, to.y);
        double hi = baseHi;
        double dx = to.x - from.x, dz = to.z - from.z;
        double stride = Math.hypot(dx, dz);
        int steps = Math.max(4, Math.min(12, (int) Math.ceil(stride / 1.25)));
        double rx = stride > 1e-4 ? -dz / stride : 0.0;
        double rz = stride > 1e-4 ? dx / stride : 0.0;
        for (int i = 1; i < steps; i++) {
            double u = (double) i / steps;
            double mx = from.x + dx * u;
            double mz = from.z + dz * u;
            double probeY = Math.max(nearY, hi) + 1.5;
            double h = g.top(mx, mz, probeY);
            if (!Double.isNaN(h) && h > hi) hi = h;
            if (stride > 1.0) {
                for (double side = -1.0; side <= 1.0; side += 2.0) {
                    double sh = g.top(mx + rx * side, mz + rz * side, probeY);
                    if (!Double.isNaN(sh) && sh > hi && sh <= baseHi + 4.0) hi = sh;
                }
            }
        }
        return hi + lift;
    }

    public record FootContact(
            boolean grounded, double supportY, double drop, double grip, boolean lostSupport) {}

    public record ContactFeedback(
            FootContact[] feet,
            int supportedCount,
            boolean anyLostSupport,
            double maxDrop,
            double avgGrip,
            double loadPerFoot,
            boolean obstructed) {}

    public static ContactFeedback probeStance(
            Ground g, Limb[] legs, double nearY, double yaw, double maxDrop, boolean obstructed) {
        FootContact[] out = new FootContact[legs.length];
        int supported = 0;
        boolean anyLost = false;
        double worstDrop = 0, gripSum = 0;
        for (int i = 0; i < legs.length; i++) {
            Limb l = legs[i];
            if (l == null || !l.alive() || !l.contact || l.swinging) {
                out[i] = new FootContact(false, nearY, 0, 0, false);
                continue;
            }
            FootSample sf = sampleFoot(g, l.at.x, l.at.z, nearY, yaw, l, maxDrop);
            double drop = sf.grounded() ? Math.max(0, l.at.y - sf.y()) : maxDrop;
            boolean lost = !sf.grounded() || drop >= 0.75;
            double grip =
                    sf.grounded()
                            ? Math.max(0.25, Math.cos(Math.hypot(sf.pitch(), sf.roll())))
                            : 0.0;
            out[i] = new FootContact(sf.grounded(), sf.y(), drop, grip, lost);
            if (lost) {
                anyLost = true;
                worstDrop = Math.max(worstDrop, drop);
            } else {
                supported++;
                gripSum += grip;
            }
        }
        double avgGrip = supported > 0 ? gripSum / supported : 0.0;
        double loadPerFoot = supported > 0 ? 1.0 / supported : 1.0;
        return new ContactFeedback(
                out, supported, anyLost, worstDrop, avgGrip, loadPerFoot, obstructed);
    }

    enum Balance {
        STABLE,
        TIPPING,
        AIRBORNE
    }

    record SupportState(
            Balance state,
            int groundedCount,
            double overhang,
            double dirX,
            double dirZ,
            double avgFootY) {}

    static SupportState evaluateSupport(
            Vector3d com, Limb[] legs, boolean[] grounded, double footPad, int minFeetForStable) {
        List<double[]> pts = new ArrayList<>(legs.length);
        for (int i = 0; i < legs.length; i++) {
            if (legs[i] != null && legs[i].alive() && grounded[i])
                pts.add(new double[] {legs[i].at.x, legs[i].at.z, legs[i].at.y});
        }
        return evaluateStance(com, pts, footPad, minFeetForStable);
    }

    static SupportState evaluateStance(
            Vector3d com, List<double[]> stance, double footPad, int minFeetForStable) {
        List<double[]> pts = new ArrayList<>(stance.size());
        double sumY = 0;
        for (double[] s : stance) {
            pts.add(new double[] {s[0], s[1]});
            sumY += s[2];
        }
        int n = pts.size();
        if (n == 0) return new SupportState(Balance.AIRBORNE, 0, 0, 0, 0, com.y);

        double avgY = sumY / n;
        double cx = com.x, cz = com.z;

        if (n == 1) {
            double[] p = pts.get(0);
            double dx = cx - p[0], dz = cz - p[1];
            double d = Math.hypot(dx, dz);
            double over = d - footPad;
            if (n < minFeetForStable || over > 0) {
                double nx = d > 1e-4 ? dx / d : 1, nz = d > 1e-4 ? dz / d : 0;
                return new SupportState(Balance.TIPPING, n, Math.max(over, 0.6), nx, nz, avgY);
            }
            return new SupportState(Balance.STABLE, n, 0, 0, 0, avgY);
        }

        if (n == 2) {
            double[] a = pts.get(0), b = pts.get(1);
            double[] cl = closestOnSegment(cx, cz, a[0], a[1], b[0], b[1]);
            double dx = cx - cl[0], dz = cz - cl[1];
            double d = Math.hypot(dx, dz);
            double over = d - footPad;
            if (n < minFeetForStable || over > 0) {
                double nx = d > 1e-4 ? dx / d : 0, nz = d > 1e-4 ? dz / d : 1;
                return new SupportState(
                        Balance.TIPPING,
                        n,
                        Math.max(over, n < minFeetForStable ? 0.5 : 0),
                        nx,
                        nz,
                        avgY);
            }
            return new SupportState(Balance.STABLE, n, 0, 0, 0, avgY);
        }

        List<double[]> hull = convexHull2D(pts);
        if (pointInConvexPolygon(cx, cz, hull)) {
            return new SupportState(Balance.STABLE, n, 0, 0, 0, avgY);
        }

        double bestDist = Double.MAX_VALUE;
        double bestX = cx, bestZ = cz;
        for (int i = 0; i < hull.size(); i++) {
            double[] a = hull.get(i), b = hull.get((i + 1) % hull.size());
            double[] cl = closestOnSegment(cx, cz, a[0], a[1], b[0], b[1]);
            double d = Math.hypot(cx - cl[0], cz - cl[1]);
            if (d < bestDist) {
                bestDist = d;
                bestX = cl[0];
                bestZ = cl[1];
            }
        }
        double over = bestDist - footPad;
        if (over <= 0) return new SupportState(Balance.STABLE, n, 0, 0, 0, avgY);
        double dx = cx - bestX, dz = cz - bestZ;
        double len = Math.max(1e-6, Math.hypot(dx, dz));
        return new SupportState(Balance.TIPPING, n, over, dx / len, dz / len, avgY);
    }

    private static double[] closestOnSegment(
            double px, double pz, double ax, double az, double bx, double bz) {
        double abx = bx - ax, abz = bz - az;
        double len2 = abx * abx + abz * abz;
        if (len2 < 1e-9) return new double[] {ax, az};
        double t = KinematicRig.clamp(((px - ax) * abx + (pz - az) * abz) / len2, 0, 1);
        return new double[] {ax + abx * t, az + abz * t};
    }

    private static List<double[]> convexHull2D(List<double[]> pts) {
        pts.sort((a, b) -> a[0] != b[0] ? Double.compare(a[0], b[0]) : Double.compare(a[1], b[1]));
        List<double[]> lower = new ArrayList<>();
        for (double[] p : pts) {
            while (lower.size() >= 2
                    && cross2(lower.get(lower.size() - 2), lower.get(lower.size() - 1), p) <= 0)
                lower.remove(lower.size() - 1);
            lower.add(p);
        }
        List<double[]> upper = new ArrayList<>();
        for (int i = pts.size() - 1; i >= 0; i--) {
            double[] p = pts.get(i);
            while (upper.size() >= 2
                    && cross2(upper.get(upper.size() - 2), upper.get(upper.size() - 1), p) <= 0)
                upper.remove(upper.size() - 1);
            upper.add(p);
        }
        lower.remove(lower.size() - 1);
        upper.remove(upper.size() - 1);
        lower.addAll(upper);
        return lower;
    }

    private static double cross2(double[] o, double[] a, double[] b) {
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]);
    }

    private static boolean pointInConvexPolygon(double px, double pz, List<double[]> hull) {
        int n = hull.size();
        if (n < 3) return false;
        for (int i = 0; i < n; i++) {
            double[] a = hull.get(i), b = hull.get((i + 1) % n);
            double c = (b[0] - a[0]) * (pz - a[1]) - (b[1] - a[1]) * (px - a[0]);
            if (c < -1e-6) return false;
        }
        return true;
    }

    public record BellySample(
            boolean hasGround, double maxY, double avgY, double pitch, double roll) {}

    public static BellySample sampleBelly(
            Ground g,
            double x,
            double z,
            double nearY,
            double yaw,
            double halfWide,
            double halfLong) {
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        double[][] pts = {
            {x, z},
            {x + sin * halfLong, z + cos * halfLong},
            {x - sin * halfLong, z - cos * halfLong},
            {x + cos * halfWide, z - sin * halfWide},
            {x - cos * halfWide, z + sin * halfWide}
        };
        double[] hs = new double[5];
        double sum = 0;
        int n = 0;
        for (int i = 0; i < 5; i++) {
            double h = g.top(pts[i][0], pts[i][1], nearY);
            hs[i] = h;
            if (!Double.isNaN(h)) {
                sum += h;
                n++;
            }
        }
        if (n == 0) return new BellySample(false, Double.NaN, Double.NaN, 0, 0);
        double ref = Double.NaN;
        if (!Double.isNaN(hs[0])) ref = hs[0];
        else
            for (int i = 1; i < 5; i++)
                if (!Double.isNaN(hs[i]) && (Double.isNaN(ref) || hs[i] < ref)) ref = hs[i];
        double max = ref;
        for (int i = 1; i < 5; i++) {
            if (Double.isNaN(hs[i])) continue;
            double reach = i <= 2 ? halfLong : halfWide;
            if (hs[i] - ref <= Math.max(3.0, 0.6 * reach)) max = Math.max(max, hs[i]);
            else {
                sum -= hs[i];
                n--;
                hs[i] = Double.NaN;
            }
        }
        double avg = sum / n;
        double hF = Double.isNaN(hs[1]) ? avg : hs[1];
        double hB = Double.isNaN(hs[2]) ? avg : hs[2];
        double hL = Double.isNaN(hs[3]) ? avg : hs[3];
        double hR = Double.isNaN(hs[4]) ? avg : hs[4];
        double maxTilt = Math.toRadians(30);
        double pitch =
                KinematicRig.clamp(
                        Math.atan2(hF - hB, Math.max(1.0, 2 * halfLong)), -maxTilt, maxTilt);
        double roll =
                KinematicRig.clamp(
                        Math.atan2(hL - hR, Math.max(1.0, 2 * halfWide)), -maxTilt, maxTilt);
        return new BellySample(true, max, avg, pitch, roll);
    }

    public static boolean canBreakOnContact(boolean heavy, boolean attackOrFall, boolean sheer) {
        return attackOrFall || heavy && !sheer;
    }

    public record WallResult(double dx, double dz, boolean blocked, boolean crushed) {}

    public static double wallBase(Ground g, Vector3d pos, double hip, double feetFloor) {
        double under = g.top(pos.x, pos.z, pos.y - hip + 2);
        return Double.isNaN(under) ? feetFloor : Math.max(feetFloor, under);
    }

    public static WallResult resolveHorizontal(
            Vector3d pos,
            double dx,
            double dz,
            double yaw,
            double halfWide,
            double halfLong,
            double groundY,
            double maxStepUp,
            double bodyHeight,
            boolean heavyCrusher,
            @Nullable TitanBody.Rock rock,
            @Nullable TitanBody.Clear clear) {
        double dist = Math.hypot(dx, dz);
        if (rock == null || dist < 1e-5) return new WallResult(dx, dz, false, false);

        double mx = dx / dist, mz = dz / dist;
        double rx = mz, rz = -mx;
        double probeDist = halfLong * 0.85 + dist;

        double slopeAllow = Math.min(4.0, probeDist * 0.32);
        int yLo = (int) Math.ceil(groundY + maxStepUp + slopeAllow);

        int yHi =
                (int)
                        Math.floor(
                                groundY
                                        + Math.max(
                                                maxStepUp + slopeAllow + 2.5, bodyHeight * 0.90));
        int ySheer = (int) Math.floor(groundY + bodyHeight + 4);
        int hitX = 0, hitY = 0, hitZ = 0;

        int hitsL = 0, hitsC = 0, hitsR = 0, sheerCols = 0;
        double[] latOffsets = {-halfWide * 0.72, 0.0, halfWide * 0.72};

        for (int s = 0; s < 3; s++) {
            double px = pos.x + mx * probeDist + rx * latOffsets[s];
            double pz = pos.z + mz * probeDist + rz * latOffsets[s];
            int bx = (int) Math.floor(px), bz = (int) Math.floor(pz);
            int colHits = 0;
            for (int by = yLo; by <= yHi; by++) {
                if (!rock.obstacle(bx, by, bz)) continue;
                if (s == 1 || hitsL + hitsC == 0) {
                    hitX = bx;
                    hitY = by;
                    hitZ = bz;
                }
                colHits++;
                break;
            }
            if (colHits > 0) {
                if (s == 0) hitsL++;
                else if (s == 1) hitsC++;
                else hitsR++;
                if (rock.at(bx, ySheer, bz) == 1) sheerCols++;
            }
        }

        if (hitsL + hitsC + hitsR == 0) return new WallResult(dx, dz, false, false);
        boolean sheerWall = sheerCols >= 2;
        if (!sheerWall && rock.at(hitX, hitY, hitZ) == 0 && rock.canPushTree()) {
            rock.push(hitX, hitY, hitZ, mx, mz);
            return new WallResult(0, 0, true, false);
        }

        if (heavyCrusher && !sheerWall) {
            if (clear != null) {
                double cx = pos.x + mx * (halfLong * 0.85);
                double cz = pos.z + mz * (halfLong * 0.85);
                if (clear.at(cx, cz, Math.max(2.5, halfWide * 0.9), groundY + 0.5)) {
                    return new WallResult(dx * 0.75, dz * 0.75, false, true);
                }
            }
            rock.push(hitX, hitY, hitZ, mx, mz);
            if (hitsC == 0 && (hitsL == 0 || hitsR == 0)) {
                double steer = hitsL > 0 ? 0.32 : -0.32;
                return new WallResult(
                        dx * 0.82 + rx * dist * steer, dz * 0.82 + rz * dist * steer, false, false);
            }
            return new WallResult(0, 0, true, false);
        }

        if (hitsL > 0 && hitsR == 0) {
            return new WallResult(rx * dist * 0.6, rz * dist * 0.6, true, false);
        }
        if (hitsR > 0 && hitsL == 0) {
            return new WallResult(-rx * dist * 0.6, -rz * dist * 0.6, true, false);
        }
        if (hitsC > 0 && hitsL == 0 && hitsR == 0) {
            return new WallResult(rx * dist * 0.65, rz * dist * 0.65, true, false);
        }
        return new WallResult(0, 0, true, false);
    }

    public static final class State {
        public double vy, vx, vz;
        public double tipPitch, tipRoll;
        double tipPitchVel, tipRollVel;
        public boolean airborne, tipping;
        public double fallStartY;
        double recoveryT;
        double lastImpactDrop;
        public double bellyFloorY = -1e9;
        private double lastOverhang, lastDirX, lastDirZ;
        private Balance lastBalance = Balance.STABLE;
        private int lastStance;
        private double lastOver;

        public String debug() {
            return String.format(
                    "PHYS %s stance=%d over=%.1f tip=%.1fdeg air=%b tipping=%b stun=%.1f vy=%.1f",
                    lastBalance,
                    lastStance,
                    lastOver,
                    Math.toDegrees(Math.hypot(tipPitch, tipRoll)),
                    airborne,
                    tipping,
                    recoveryT,
                    vy);
        }

        final boolean[] footGrounded;
        final double[] footPitch, footRoll;

        public State(int legCount) {
            footGrounded = new boolean[legCount];
            footPitch = new double[legCount];
            footRoll = new double[legCount];
            Arrays.fill(footGrounded, true);
        }

        public boolean stunned() {
            return recoveryT > 0;
        }

        public boolean falling() {
            return airborne;
        }

        public double step(
                double dt,
                double scale,
                Vector3d pos,
                double heading,
                double hip,
                double bellyClear,
                double halfWide,
                double halfLong,
                Limb[] legs,
                int minFeetForStable,
                double footPad,
                Ground g,
                @Nullable TitanBody.Rock rock) {
            lastImpactDrop = 0;
            if (recoveryT > 0) {
                recoveryT = Math.max(0, recoveryT - dt);
                double k = 1 - Math.exp(-3.5 * dt);
                tipPitch += (0 - tipPitch) * k;
                tipRoll += (0 - tipRoll) * k;
                tipPitchVel *= Math.exp(-5 * dt);
                tipRollVel *= Math.exp(-5 * dt);
            }

            double maxReach = hip * 1.45 + 3.0 * scale;
            List<double[]> stance = new ArrayList<>(legs.length);
            for (int i = 0; i < legs.length; i++) {
                Limb l = legs[i];
                footGrounded[i] = false;
                if (l == null || !l.alive()) continue;
                boolean swings = l.swinging && !l.contact;
                Vector3d p = swings ? l.target() : l.at;
                FootSample fs =
                        sampleFoot(g, p.x, p.z, pos.y - hip + 4 * scale, heading, l, maxReach);
                if (!fs.grounded) continue;
                if (!swings && Math.abs(l.at.y - fs.y) > Math.max(3.5 * scale, hip * 0.55))
                    continue;
                footGrounded[i] = true;
                footPitch[i] = fs.pitch;
                footRoll[i] = fs.roll;
                stance.add(new double[] {p.x, p.z, fs.y});
            }

            SupportState sup = evaluateStance(pos, stance, footPad, minFeetForStable);
            if (!airborne && !tipping && sup.state == Balance.TIPPING) {
                double reach = Math.max(halfWide, halfLong);
                double floor = pos.y - hip;
                double center = g.top(pos.x, pos.z, floor + 4 * scale);
                double edge =
                        g.top(
                                pos.x + sup.dirX * reach,
                                pos.z + sup.dirZ * reach,
                                floor + 4 * scale);
                double low = floor - Math.max(3 * scale, 0.65 * hip);
                if (center >= low
                        && (edge >= low
                                || sup.overhang < footPad
                                || g.top(
                                                pos.x + sup.dirX * reach * 0.5,
                                                pos.z + sup.dirZ * reach * 0.5,
                                                floor + 4 * scale)
                                        >= low))
                    sup = new SupportState(Balance.STABLE, stance.size(), 0, 0, 0, sup.avgFootY());
            }
            if (!airborne
                    && tipping
                    && sup.state == Balance.STABLE
                    && Math.hypot(tipPitch, tipRoll) > Math.toRadians(8)) {
                sup =
                        new SupportState(
                                Balance.TIPPING,
                                sup.groundedCount(),
                                Math.max(lastOverhang, 2.0 * scale),
                                lastDirX,
                                lastDirZ,
                                sup.avgFootY());
            }
            if (sup.state == Balance.TIPPING) {
                lastOverhang = sup.overhang();
                lastDirX = sup.dirX();
                lastDirZ = sup.dirZ();
            }
            if (!airborne && recoveryT > 0 && sup.state == Balance.TIPPING)
                sup =
                        new SupportState(
                                Balance.STABLE, sup.groundedCount(), 0, 0, 0, sup.avgFootY());
            lastBalance = sup.state;
            lastStance = sup.groundedCount();
            lastOver = sup.overhang();
            BellySample belly =
                    sampleBelly(g, pos.x, pos.z, pos.y + 4 * scale, heading, halfWide, halfLong);
            if (!airborne
                    && sup.state == Balance.AIRBORNE
                    && belly.hasGround()
                    && pos.y - belly.maxY() <= bellyClear + 2.0 * scale)
                sup = new SupportState(Balance.STABLE, 0, 0, 0, 0, belly.maxY());

            if (airborne) {
                tipping = false;
                vy -= GRAVITY * dt;
                double nextX = pos.x + vx * dt;
                double nextZ = pos.z + vz * dt;
                if (rock != null
                        && rock.at(
                                        (int) Math.floor(nextX),
                                        (int) Math.floor(pos.y),
                                        (int) Math.floor(nextZ))
                                == 1) {
                    vx *= -0.2;
                    vz *= -0.2;
                } else {
                    pos.x = nextX;
                    pos.z = nextZ;
                }
                pos.y += vy * dt;
                double fallenSoFar = Math.max(0, fallStartY - pos.y);
                boolean inWater =
                        rock != null
                                && (rock.wet(
                                                (int) Math.floor(pos.x),
                                                (int) Math.floor(pos.y - hip),
                                                (int) Math.floor(pos.z))
                                        || rock.wet(
                                                (int) Math.floor(pos.x),
                                                (int) Math.floor(pos.y - hip - 2),
                                                (int) Math.floor(pos.z)));
                double maxTip =
                        (fallenSoFar < 12.0 || inWater) ? Math.toRadians(10) : Math.toRadians(72);
                tipPitch = KinematicRig.clamp(tipPitch + tipPitchVel * dt, -maxTip, maxTip);
                tipRoll = KinematicRig.clamp(tipRoll + tipRollVel * dt, -maxTip, maxTip);
                double damp = (fallenSoFar < 12.0 || inWater) ? 5.0 : 0.8;
                tipPitchVel *= Math.exp(-damp * dt);
                tipRollVel *= Math.exp(-damp * dt);

                BellySample landing =
                        sampleBelly(
                                g, pos.x, pos.z, pos.y + 4 * scale, heading, halfWide, halfLong);
                double floorBelow = landing.maxY;
                double landY = Double.isNaN(floorBelow) ? -1e9 : floorBelow + bellyClear;
                if (pos.y <= landY && vy <= 0) {
                    double drop = Math.max(0, fallStartY - landY);
                    pos.y = landY;
                    bellyFloorY = landY;
                    vy = vx = vz = 0;
                    airborne = false;
                    lastImpactDrop = drop;
                    tipPitchVel = tipRollVel = 0;
                    if (drop > 1.5) {
                        recoveryT = KinematicRig.clamp(drop / 12.0, 0.45, 2.2);
                    }
                    return drop;
                }
                return 0;
            }

            if (sup.state == Balance.AIRBORNE) {
                airborne = true;
                tipping = false;
                fallStartY = pos.y;
                vy = Math.min(vy, -1.5);
                return 0;
            }

            if (sup.state == Balance.TIPPING) {
                tipping = true;
                double sin = Math.sin(heading), cos = Math.cos(heading);
                double localFwd = sup.dirX * sin + sup.dirZ * cos;
                double localLeft = sup.dirX * cos - sup.dirZ * sin;
                double aheadFloor =
                        g.top(
                                pos.x + sup.dirX * Math.max(halfWide, halfLong),
                                pos.z + sup.dirZ * Math.max(halfWide, halfLong),
                                pos.y);
                boolean shallowOrWet =
                        (rock != null
                                        && (rock.wet(
                                                        (int) Math.floor(pos.x),
                                                        (int) Math.floor(pos.y - hip),
                                                        (int) Math.floor(pos.z))
                                                || rock.wet(
                                                        (int) Math.floor(pos.x),
                                                        (int) Math.floor(pos.y - hip - 2),
                                                        (int) Math.floor(pos.z))
                                                || rock.wet(
                                                        (int)
                                                                Math.floor(
                                                                        pos.x
                                                                                + sup.dirX
                                                                                        * halfLong),
                                                        (int) Math.floor(pos.y - hip - 2),
                                                        (int)
                                                                Math.floor(
                                                                        pos.z
                                                                                + sup.dirZ
                                                                                        * halfLong))))
                                || (!Double.isNaN(aheadFloor) && (pos.y - hip - aheadFloor) < 18.0);
                double maxTipRad = shallowOrWet ? Math.toRadians(8) : Math.toRadians(65);
                double torqueScale = shallowOrWet ? 0.02 : 0.14;
                double torque =
                        (GRAVITY * torqueScale * Math.min(sup.overhang, 12 * scale))
                                / Math.max(2.0, hip);
                tipPitchVel += localFwd * torque * dt;
                tipRollVel -= localLeft * torque * dt;
                tipPitch = KinematicRig.clamp(tipPitch + tipPitchVel * dt, -maxTipRad, maxTipRad);
                tipRoll = KinematicRig.clamp(tipRoll + tipRollVel * dt, -maxTipRad, maxTipRad);

                double slip =
                        Math.min(10.0, 2.8 * Math.hypot(tipPitch, tipRoll) * Math.sqrt(scale));
                vx = sup.dirX * slip;
                vz = sup.dirZ * slip;
                pos.x += vx * dt;
                pos.z += vz * dt;

                if (Math.hypot(tipPitch, tipRoll) >= Math.toRadians(18)) {
                    airborne = true;
                    tipping = false;
                    fallStartY = pos.y;
                    vy = -2.0;
                }
                return 0;
            }

            tipping = false;
            vx = vz = 0;
            if (recoveryT <= 0) {
                double damp = 1 - Math.exp(-5.0 * dt);
                tipPitch += (0 - tipPitch) * damp;
                tipRoll += (0 - tipRoll) * damp;
                tipPitchVel *= Math.exp(-6 * dt);
                tipRollVel *= Math.exp(-6 * dt);
            }
            double footRefY =
                    sup.groundedCount() > 0 && !Double.isNaN(sup.avgFootY())
                            ? sup.avgFootY()
                            : (pos.y - hip);
            if (belly.hasGround && belly.maxY <= footRefY + Math.max(8.5, 8.5 * scale)) {
                double maxLiftY = footRefY + hip + Math.max(4.5, 4.5 * scale);
                bellyFloorY = Math.min(belly.maxY + bellyClear, maxLiftY);
                if (pos.y < bellyFloorY) {
                    pos.y += (bellyFloorY - pos.y) * (1 - Math.exp(-14.0 * dt));
                }
            } else {
                bellyFloorY = -1e9;
            }
            return 0;
        }
    }
}
