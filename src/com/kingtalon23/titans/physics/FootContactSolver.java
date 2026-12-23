package com.kingtalon23.titans.physics;

import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.*;

public final class FootContactSolver {
    private final TitanBody.Rock ground;
    private final TitanPart part;
    private final List<TitanPart.Cell> shell = new ArrayList<>();
    private final Vector3d[] axis = new Vector3d[15];
    private final double[] span = new double[15];
    private final Vector3d point = new Vector3d();
    private long poses, corrected, remaining;
    private double worst;

    private double first;
    private boolean posed;
    private long compressed;
    private long redirected;
    private final Quaterniond previous = new Quaterniond();
    private final Quaterniond original = new Quaterniond();
    private final Vector3d saved = new Vector3d();

    public void request(double overlap) {
        posed = true;
        first = overlap;
    }

    public void finish() {
        if (!posed) return;
        posed = false;
        double last = lift(part.pos, part.rot);
        if (last > 0 && compress(last)) last = 0;
        if (last > 0) {
            original.set(part.rot);
            boolean clear = false;
            if (poses > 0 && Math.abs(original.dot(previous)) > 0.95) {
                part.rot.set(previous);
                clear = compress(lift(part.pos, part.rot));
            }
            for (int i = 0; !clear && i < 16; i++) {
                double a = (i % 8) * Math.PI / 4;
                part.rot
                        .set(original)
                        .rotateLocalX(Math.cos(a) * (i < 8 ? 0.26 : 0.55))
                        .rotateLocalZ(Math.sin(a) * (i < 8 ? 0.26 : 0.55));
                clear = compress(lift(part.pos, part.rot));
            }
            if (clear) {
                last = 0;
                redirected++;
            } else part.rot.set(original);
        }
        if (last == 0) previous.set(part.rot);
        poses++;
        if (first > 0) corrected++;
        if (last > 0) {
            remaining++;
            worst = Math.max(worst, last);
        }
    }

    private boolean compress(double h) {
        if (h <= 0) return true;
        saved.set(part.pos);
        double limit = Math.min(1.5, part.offset.length() * 0.24);
        for (int i = 0; i < 4 && part.pos.y + h + 0.01 - saved.y <= limit; i++) {
            part.pos.y += h + 0.01;
            h = lift(part.pos, part.rot);
            if (h <= 0) {
                compressed++;
                return true;
            }
        }
        part.pos.set(saved);
        return false;
    }

    public void report() {
        if (poses > 0)
            TitanEngine.log(
                    "SOLE "
                            + part.name
                            + " poses="
                            + poses
                            + " attempted="
                            + corrected
                            + " compressed="
                            + compressed
                            + " remaining="
                            + remaining
                            + " maxLift="
                            + Math.round(1000 * worst) / 1000.0
                            + " redirected="
                            + redirected);
    }

    public FootContactSolver(TitanPart p, TitanBody.Rock ground) {
        this.part = p;
        this.ground = ground;
        for (int i = 0; i < axis.length; i++) axis[i] = new Vector3d();
        if (p == null) return;
        Set<Long> cells = new HashSet<>();
        for (TitanPart.Cell c : p.blocks)
            if (c.filler() == 0 && TitanEngine.isSolid(c.id()))
                cells.add(TitanShape.key(c.x(), c.y(), c.z()));
        for (TitanPart.Cell c : p.blocks) {
            int x = c.x(), y = c.y(), z = c.z();
            if (!cells.contains(TitanShape.key(x, y, z))) continue;
            if (!cells.contains(TitanShape.key(x - 1, y, z))
                    || !cells.contains(TitanShape.key(x + 1, y, z))
                    || !cells.contains(TitanShape.key(x, y - 1, z))
                    || !cells.contains(TitanShape.key(x, y + 1, z))
                    || !cells.contains(TitanShape.key(x, y, z - 1))
                    || !cells.contains(TitanShape.key(x, y, z + 1))) shell.add(c);
        }
    }

    void orient(Quaterniond rot) {
        axis[0].set(1, 0, 0);
        axis[1].set(0, 1, 0);
        axis[2].set(0, 0, 1);
        for (int i = 0; i < 3; i++) rot.transform(axis[i], axis[3 + i]);
        for (int i = 0; i < 9; i++) axis[i + 6].set(axis[i / 3]).cross(axis[3 + i % 3]);
        for (int i = 0; i < 15; i++) {
            Vector3d a = axis[i];
            double r = 0;
            for (int j = 0; j < 6; j++) r += Math.abs(a.dot(axis[j]));
            span[i] = r * 0.5;
        }
    }

    double clearance(double x, double y, double z) {
        double up = Double.POSITIVE_INFINITY;
        for (int i = 0; i < 15; i++) {
            Vector3d a = axis[i];
            if (span[i] < 1e-8) continue;
            double d = x * a.x + y * a.y + z * a.z;
            if (Math.abs(d) >= span[i] - 1e-7) return 0;
            if (Math.abs(a.y) > 1e-8)
                up = Math.min(up, (span[i] - Math.copySign(1, a.y) * d) / Math.abs(a.y));
        }
        return up;
    }

    public double lift(Vector3d pos, Quaterniond rot) {
        orient(rot);
        double best = 0;
        boolean pushed = false;
        for (TitanPart.Cell c : shell) {
            point.set(c.x() + 0.5, c.y() + 0.5, c.z() + 0.5).sub(part.pivot);
            rot.transform(point).add(pos);
            int x0 = (int) Math.floor(point.x - span[0] + 0.500001);
            int y0 = (int) Math.floor(point.y - span[1] + 0.500001);
            int z0 = (int) Math.floor(point.z - span[2] + 0.500001);
            for (int x = x0; x < point.x + span[0] - 0.500001; x++)
                for (int z = z0; z < point.z + span[2] - 0.500001; z++)
                    for (int y = y0; y < point.y + span[1] - 0.500001; y++) {
                        if (!ground.obstacle(x, y, z)) continue;
                        double h =
                                clearance(point.x - x - 0.5, point.y - y - 0.5, point.z - z - 0.5);
                        if (h <= best || part.blockAt(c.x(), c.y(), c.z()) != c.id()) continue;
                        best = h;
                        if (!pushed && (ground.at(x, y, z) == 0 || y > pos.y)) {
                            ground.push(x, y, z, axis[5].x, axis[5].z);
                            pushed = true;
                        }
                    }
        }
        return best;
    }
}
