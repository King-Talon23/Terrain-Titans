package com.kingtalon23.titans.wake;

import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

final class EarthHeaveEffect {
    private static final double REST = -0.55;
    private static final int MOST = 126, CELLS = 45000;

    private final World w;
    private final SleeperRecord s;
    private final int gen = SleepingTitanManager.generation;
    private final double size;
    private final List<int[]> got = new ArrayList<>();

    private record Leaf(Vector3d at, String block) {}

    private final List<Leaf> leaves = new ArrayList<>();
    private final List<Vector3d> rim = new ArrayList<>();
    private final int[] high;
    private int rock = -1;
    @Nullable private TitanPart lid;
    private final List<Stone> stones = new ArrayList<>();
    private final Vector3d rest = new Vector3d();
    private boolean ready, gone;
    private double t = -1, power, tilt, way, wait, still, age;
    private boolean fell;

    private static final class Stone {
        TitanPart p;
        double r, u = -1;
        final Vector3d at = new Vector3d(), v = new Vector3d(), hidden = new Vector3d();
        final Quaterniond turn = new Quaterniond();
    }

    EarthHeaveEffect(World w, SleeperRecord s) {
        this.w = w;
        this.s = s;
        size = Math.sqrt(s.scale);
        high = new int[s.top.length];
        java.util.Arrays.fill(high, Integer.MIN_VALUE);
        for (int z = 0; z < s.nz; z += 4) {
            int row = z;
            TitanEngine.later(
                    w,
                    SleepingTitanManager.cost(s.nx * 4 * 8, SleepingTitanManager.readsPerTick),
                    () -> {
                        for (int i = row; i < Math.min(s.nz, row + 4); i++) top(i);
                    });
        }
        for (int z = 0; z < s.nz; z += 4) {
            int row = z;
            TitanEngine.later(
                    w,
                    SleepingTitanManager.cost(s.nx * 4 * 30, SleepingTitanManager.readsPerTick),
                    () -> {
                        for (int i = row; i < Math.min(s.nz, row + 4); i++) copy(i);
                    });
        }
        TitanEngine.later(w, 1, this::make);
    }

    private boolean over() {
        return gone || gen != SleepingTitanManager.generation;
    }

    private boolean hill(int c) {
        return c >= 0 && s.top[c] > s.base[c];
    }

    private void top(int z) {
        if (over()) return;
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        for (int x = 0; x < s.nx; x++) {
            int c = z * s.nx + x, a = s.wx(x + s.x0, z + s.z0), b = s.wz(x + s.x0, z + s.z0);
            if (!hill(c)) {
                high[c] = s.base[c];
                continue;
            }
            for (int y = s.top[c] + 2; y >= s.base[c]; y--) {
                if (!eye.at(a, s.oy + y, b)) break;
                int id = eye.blocks.get(a, s.oy + y, b);
                if (id != 0
                        && TitanEngine.isSolid(id)
                        && !TitanEngine.blockName(id).startsWith("Plant_")
                        && !TitanEngine.blockName(id).startsWith("Wood_")) {
                    high[c] = y + 1;
                    break;
                }
            }
        }
    }

    private void copy(int z) {
        if (over()) return;
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        for (int x = 0; x < s.nx; x++) {
            int c = z * s.nx + x,
                    a = s.wx(x + s.x0, z + s.z0),
                    b = s.wz(x + s.x0, z + s.z0),
                    top = high[c];
            if (!hill(c) || top == Integer.MIN_VALUE) continue;
            int low = top, edge = 0;
            for (int d :
                    new int[] {
                        x > 0 ? c - 1 : -1,
                        x < s.nx - 1 ? c + 1 : -1,
                        z > 0 ? c - s.nx : -1,
                        z < s.nz - 1 ? c + s.nx : -1
                    }) {
                if (d >= 0 && high[d] != Integer.MIN_VALUE) low = Math.min(low, high[d]);
                if (!hill(d)) edge++;
            }
            if (edge > 0) rim.add(new Vector3d(a + 0.5, s.oy + top, b + 0.5));
            for (int y = Math.max(s.base[c] - 1, Math.max(top - 7, Math.min(top - 2, low - 2)));
                    y < top + 25;
                    y++) {
                if (!eye.at(a, s.oy + y, b)) break;
                int id = eye.blocks.get(a, s.oy + y, b);
                if (id == 0
                        || eye.blocks.getFiller(a, s.oy + y, b) != 0
                        || eye.extra(a, s.oy + y, b)) continue;
                String n = TitanEngine.blockName(id);
                if (n.contains("Leaves") && leaves.size() < 3000)
                    leaves.add(new Leaf(new Vector3d(a + 0.5, s.oy + y, b + 0.5), n));
                if (y > top) continue;
                got.add(
                        new int[] {
                            a, s.oy + y, b, id, eye.blocks.getRotationIndex(a, s.oy + y, b)
                        });
                if (rock < 0 && n.startsWith("Rock_")) rock = id;
            }
        }
    }

    private void make() {
        if (over() || got.isEmpty()) return;
        Vector3d mid = s.world(new Vector3d(s.x0 + s.nx / 2.0, 0, s.z0 + s.nz / 2.0));
        got.removeIf(c ->
                Math.abs(c[0] - mid.x) > MOST / 2.0 - 1 || Math.abs(c[2] - mid.z) > MOST / 2.0 - 1);
        int[] a = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        for (int[] c : got) for (int i = 0; i < 3; i++) a[i] = Math.min(a[i], c[i]);
        got.removeIf(c -> c[1] - a[1] > MOST);
        if (got.size() > CELLS || got.isEmpty()) {
            TitanEngine.log(
                    "sleep "
                            + s.name
                            + ": "
                            + got.size()
                            + " blocks on its hill, too many to heave; only dust");
            return;
        }
        List<TitanPart.Cell> cells = new ArrayList<>(got.size());
        for (int[] c : got)
            cells.add(new TitanPart.Cell(c[0] - a[0], c[1] - a[1], c[2] - a[2], c[3], c[4], 0));
        Vector3d pivot = new Vector3d(mid.x - a[0], 0, mid.z - a[2]);
        rest.set(mid.x, a[1], mid.z);
        Store<EntityStore> es = w.getEntityStore().getStore();
        lid =
                TitanEngine.createPart(
                        w,
                        es,
                        "hill_" + s.name,
                        cells,
                        null,
                        null,
                        pivot,
                        List.of(),
                        s.cls == null ? "titan" : s.cls,
                        new Vector3d(rest).add(0, REST, 0),
                        null,
                        null,
                        (x, z) -> TitanEngine.worldTint(w, a[0] + x, a[2] + z),
                        m -> {},
                        p -> {
                            if (over()) drop(p);
                            else ready = true;
                        });
        if (lid == null) return;
        lid.lid = s;
        int id = rock > 0 ? rock : got.get(0)[3];
        for (int n = 0; n < 4; n++) {
            Stone st = new Stone();
            int k = s.scale < 0.8 ? 1 + n % 2 : s.scale < 1.6 ? 2 : 2 + n % 2;
            List<TitanPart.Cell> l = new ArrayList<>();
            for (int x = 0; x < k; x++)
                for (int y = 0; y < k; y++)
                    for (int z = 0; z < k; z++) {
                        int corner =
                                (x == 0 || x == k - 1 ? 1 : 0)
                                        + (y == 0 || y == k - 1 ? 1 : 0)
                                        + (z == 0 || z == k - 1 ? 1 : 0);
                        if (k > 1
                                && corner == 3
                                && TitanEngine.rng.nextDouble() < (k == 2 ? 0.3 : 0.75)) continue;
                        l.add(new TitanPart.Cell(x, y, z, id));
                    }
            if (l.isEmpty()) l.add(new TitanPart.Cell(0, 0, 0, id));
            st.r = k / 2.0;
            st.hidden.set(mid.x, s.oy + s.base[s.base.length / 2] - 12, mid.z);
            st.p =
                    TitanEngine.createPart(
                            w,
                            es,
                            "stone" + (n + 1) + "_" + s.name,
                            l,
                            null,
                            null,
                            new Vector3d(k / 2.0, k / 2.0, k / 2.0),
                            List.of(),
                            "elite",
                            st.hidden,
                            null,
                            null,
                            null,
                            m -> {},
                            p -> {
                                if (over()) drop(p);
                            });
            if (st.p != null) {
                st.p.lid = s;
                stones.add(st);
            }
        }
        TitanEngine.log(
                String.format(
                        "sleep %s: its hill can heave: %d blocks, %d leaves, %d stones",
                        s.name, cells.size(), leaves.size(), stones.size()));
        got.clear();
    }

    private static void drop(@Nullable TitanPart p) {
        if (p != null && TitanEngine.parts.remove(p)) TitanEngine.removePart(p);
    }

    void stop() {
        if (gone) return;
        gone = true;
        drop(lid);
        for (Stone st : stones) drop(st.p);
    }

    void tick(Store<EntityStore> es, double dt, double more) {
        if (over()) return;
        for (Stone st : stones) if (st.u >= 0) rolls(st, dt);
        if (t < 0) {
            if (more < 0) {
                if ((still += dt) > 8) {
                    still = -1e9;
                    SafeExecutor.on(
                            w,
                            () -> {
                                stop();
                                if (s.heave == this) s.heave = null;
                            });
                }
                return;
            }
            still = 0;
            if ((age += dt) < 2 && !ready || (wait -= dt) > 0) return;
            t = 0;
            fell = false;
            power = more;
            way = TitanEngine.rng.nextDouble() * Math.PI * 2;
            tilt =
                    Math.toRadians(KinematicRig.lerp(0.5, 1.5, more))
                            / Math.max(1, s.scale)
                            * (0.7 + 0.6 * TitanEngine.rng.nextDouble());
            wait = KinematicRig.lerp(6.5, 1.6, more) * (0.6 + 0.8 * TitanEngine.rng.nextDouble());
            SafeExecutor.on(
                    w,
                    () ->
                            SleepingTitanManager.effect(
                                    es,
                                    "stir",
                                    new Vector3d(
                                            rest.x == 0 ? s.ox : rest.x,
                                            s.oy + s.base[0],
                                            rest.z == 0 ? s.oz : rest.z),
                                    0.25 + 0.5 * power,
                                    s.scale,
                                    s.name,
                                    s.cls,
                                    0.4 + 0.5 * power,
                                    null));
            return;
        }
        double len = 2.7 * size, was = t / len;
        t += dt;
        double u = t / len,
                up = profile(u),
                a = KinematicRig.lerp(0.45, 1.2, power) * Math.min(1.5, size);
        if (ready && lid != null) {
            double shake = u > 0.2 && u < 0.6 ? 0.05 * power * Math.sin(t * 31) : 0;
            lid.pos.set(rest).add(0, REST + (a - REST) * up + shake, 0);
            lid.restRot.identity().rotateAxis(tilt * up, Math.cos(way), 0, Math.sin(way));
        }
        if (was < 0.18 && u >= 0.18) {
            int n = power > 0.6 ? 2 + TitanEngine.rng.nextInt(2) : 1;
            for (Stone st : stones)
                if (n > 0 && st.u < 0 && st.p.state == TitanPart.State.HOVER) {
                    n--;
                    starts(st);
                }
        }
        if (u < 0.75 && SleepingTitanManager.clock % 2 == 0)
            SafeExecutor.on(
                    w,
                    () -> {
                        int n = (int) Math.round((2 + 4 * power) * size);
                        for (int i = 0; i < n && !rim.isEmpty(); i++)
                            SleepingTitanManager.dust(
                                    es,
                                    i % 2 == 0 ? "crack" : "bulge",
                                    rim.get(TitanEngine.rng.nextInt(rim.size())),
                                    (0.45 + 0.45 * power) * size);
                        for (int i = 0; i < 2 + 3 * power && !leaves.isEmpty(); i++) {
                            Leaf l = leaves.get(TitanEngine.rng.nextInt(leaves.size()));
                            SleepingTitanManager.dust(es, "leaves", l.at, size, l.block);
                        }
                    });
        if (!fell && u > 0.72) {
            fell = true;
            SafeExecutor.on(
                    w,
                    () ->
                            SleepingTitanManager.effect(
                                    es,
                                    "thud",
                                    new Vector3d(
                                            rest.x == 0 ? s.ox : rest.x,
                                            s.oy + s.base[0] + 1,
                                            rest.z == 0 ? s.oz : rest.z),
                                    0.3 + 0.4 * power,
                                    s.scale,
                                    s.name,
                                    s.cls,
                                    0.5 * power,
                                    null));
        }
        if (u >= 1) {
            t = -1;
            if (lid != null) {
                lid.pos.set(rest).add(0, REST, 0);
                lid.restRot.identity();
            }
        }
    }

    static double profile(double u) {
        if (u <= 0 || u >= 1) return 0;
        if (u < 0.4) return KinematicRig.ease(u / 0.4);
        if (u < 0.52) return 1;
        if (u < 0.74) return 1 - KinematicRig.ease((u - 0.52) / 0.22);
        return 0.28 * Math.sin(Math.PI * (u - 0.74) / 0.26);
    }

    private void starts(Stone st) {
        int most = Integer.MIN_VALUE, at = -1;
        for (int c = 0; c < high.length; c++)
            if (hill(c) && high[c] != Integer.MIN_VALUE) most = Math.max(most, high[c] - s.base[c]);
        for (int i = 0; i < 200 && at < 0; i++) {
            int c = TitanEngine.rng.nextInt(high.length);
            if (hill(c) && high[c] != Integer.MIN_VALUE && high[c] - s.base[c] > 0.5 * most) at = c;
        }
        if (at < 0) return;
        Vector3d p =
                s.world(new Vector3d(at % s.nx + s.x0 + 0.5, high[at], at / s.nx + s.z0 + 0.5));
        double b = Math.atan2(p.x - rest.x, p.z - rest.z) + (TitanEngine.rng.nextDouble() - 0.5);
        st.at.set(p).add(0, st.r, 0);
        st.v.set(Math.sin(b) * 3, 2.5, Math.cos(b) * 3);
        st.turn.identity();
        st.u = 0;
    }

    private void rolls(Stone st, double dt) {
        st.u += dt;
        int c =
                s.col(
                        s.mx((int) Math.floor(st.at.x), (int) Math.floor(st.at.z)),
                        s.mz((int) Math.floor(st.at.x), (int) Math.floor(st.at.z)));
        double floor = c < 0 || high[c] == Integer.MIN_VALUE ? st.at.y - st.r : s.oy + high[c],
                flat = Math.hypot(st.v.x, st.v.z);
        boolean off = !hill(c);
        st.v.y -= 28 * dt;
        double to = off ? Math.max(0, flat - 7 * dt) : Math.min(9 * size, flat + 5 * dt);
        if (flat > 0.01) {
            st.v.x *= to / flat;
            st.v.z *= to / flat;
        }
        st.at.fma(dt, st.v);
        if (st.at.y < floor + st.r) {
            st.at.y = Math.max(st.at.y, Math.min(floor + st.r, st.at.y + 12 * dt));
            if (st.v.y < 0) st.v.y = st.v.y < -5 ? -0.35 * st.v.y : 0;
        }
        if (flat > 0.1)
            st.turn.premul(
                    new Quaterniond()
                            .rotationAxis(flat * dt / st.r, st.v.z / flat, 0, -st.v.x / flat));
        st.p.pos.set(st.at);
        st.p.restRot.set(st.turn);
        if (st.u > 7 || c < 0 || off && to < 0.3) {
            Vector3d at = new Vector3d(st.at);
            st.u = -1;
            st.p.pos.set(st.hidden);
            SafeExecutor.on(
                    w,
                    () ->
                            SleepingTitanManager.dust(
                                    w.getEntityStore().getStore(), "thud", at, 0.5 * size));
        }
    }
}
