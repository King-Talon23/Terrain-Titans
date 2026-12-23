package com.kingtalon23.titans.wake;

import com.hypixel.hytale.server.core.asset.type.blocktype.config.RotationTuple;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.util.FillerBlockUtil;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.Map;
import java.util.WeakHashMap;

public final class SleeperRecord {
    public String name, type = "golem", skin, cls;
    public String wild;
    boolean natural;
    public long seed;
    public double scale, hill;
    int ox, oy, oz, quarter, x0, z0, nx, nz;
    public Map<String, String> wounds;
    public String[] lost;
    public float pool = 1;
    int[] base, top;
    transient boolean busy;
    transient int hits;
    transient PlayerRef woke;
    transient double[][] edge;
    transient double light;
    transient boolean stirs;
    transient double more;
    transient EarthHeaveEffect heave;
    transient long lastHit, retry;
    transient Map<PlayerRef, Double> stood = new WeakHashMap<>();

    int wx(int x, int z) {
        return ox
                + switch (quarter) {
                    case 0 -> x;
                    case 1 -> z;
                    case 2 -> -x - 1;
                    default -> -z - 1;
                };
    }

    int wz(int x, int z) {
        return oz
                + switch (quarter) {
                    case 0 -> z;
                    case 1 -> -x - 1;
                    case 2 -> -z - 1;
                    default -> x;
                };
    }

    int mx(int a, int b) {
        a -= ox;
        b -= oz;
        return switch (quarter) {
            case 0 -> a;
            case 1 -> -b - 1;
            case 2 -> -a - 1;
            default -> b;
        };
    }

    int mz(int a, int b) {
        a -= ox;
        b -= oz;
        return switch (quarter) {
            case 0 -> b;
            case 1 -> a;
            case 2 -> -b - 1;
            default -> -a - 1;
        };
    }

    int col(int x, int z) {
        x -= x0;
        z -= z0;
        return x < 0 || z < 0 || x >= nx || z >= nz ? -1 : z * nx + x;
    }

    Quaterniond rot() {
        return new Quaterniond().rotateY(quarter * Math.PI / 2);
    }

    Vector3d world(Vector3d model) {
        return rot().transform(new Vector3d(model)).add(ox, oy, oz);
    }

    public static int turn(int rot, int quarter) {
        return quarter == 0
                ? rot
                : RotationTuple.compose(RotationTuple.get(quarter), RotationTuple.get(rot)).index();
    }

    public static int turnFiller(int f, int quarter) {
        if (f == 0 || quarter == 0) return f;
        int x = FillerBlockUtil.unpackX(f),
                y = FillerBlockUtil.unpackY(f),
                z = FillerBlockUtil.unpackZ(f);
        return switch (quarter) {
            case 1 -> FillerBlockUtil.pack(z, y, -x);
            case 2 -> FillerBlockUtil.pack(-x, y, -z);
            default -> FillerBlockUtil.pack(-z, y, x);
        };
    }
}
