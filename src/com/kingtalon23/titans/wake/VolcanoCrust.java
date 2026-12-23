package com.kingtalon23.titans.wake;

import com.google.gson.Gson;
import com.hypixel.hytale.server.core.universe.world.World;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.world.PlayerClaimTracker;

import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

public final class VolcanoCrust {
    static final class Mark {
        String who;
        boolean gone;
        List<int[]> cells = new ArrayList<>();
    }

    private interface Job {
        int work(World w, int left, long t0, boolean[] done);
    }

    private static final class Den {
        final List<Mark> marks = new ArrayList<>();
        final ArrayDeque<Job> jobs = new ArrayDeque<>();
        long now;
        boolean loaded, dirty;
    }

    private static final Map<World, Den> dens = new ConcurrentHashMap<>();
    private static final Set<World> looked = ConcurrentHashMap.newKeySet();

    private static Den den(World w) {
        return dens.computeIfAbsent(w, q -> new Den());
    }

    private static final Map<String, Integer> ids = new HashMap<>();
    private static final Set<String> missing = new TreeSet<>();

    private static int id(String name) {
        return Math.max(0, TitanSpawner.blockId(name, ids, missing));
    }

    static final String[] CRUST = {
        "Soil_Ash",
        "Soil_Ash",
        "Soil_Ash",
        "Soil_Ash",
        "Soil_Ash",
        "Rock_Volcanic",
        "Rock_Volcanic",
        "Rock_Volcanic",
        "Soil_Volcanic_Gravel",
        "Soil_Volcanic_Gravel"
    };
    static final int PER_TICK = 150;
    static final double MS = 1.0;

    public static void lay(World w, String who, List<int[]> cells) {
        lay(w, who, cells, CRUST);
    }

    static void lay(World w, String who, List<int[]> cells, String[] crust) {
        Den d = den(w);
        load(w, d);
        for (Mark m : d.marks)
            if (m.who.equals(who) && !m.gone) {
                TitanEngine.log("VOLCANO " + who + ": has its crust already");
                return;
            }
        if (cells.isEmpty()) return;
        int[] c0 = cells.get(0);
        if (TitanCombatController.nearSpawn(w, new org.joml.Vector3d(c0[0], c0[1], c0[2]))) {
            TitanEngine.log("VOLCANO " + who + ": no crust (near the spawn)");
            return;
        }
        Mark m = new Mark();
        m.who = who;
        d.marks.add(m);
        d.dirty = true;
        List<int[]> todo = new ArrayList<>(cells);
        d.jobs.add(
                new Job() {
                    int i;

                    @Override
                    public int work(World w, int left, long t0, boolean[] fin) {
                        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
                        BurrowController.Put made = PlayerClaimTracker.put(w);
                        int n = 0;
                        while (i < todo.size() && n < left && (System.nanoTime() - t0) / 1e6 < MS) {
                            int[] c = todo.get(i++);
                            if (m.gone || !eye.at(c[0], c[1], c[2])) continue;
                            int now = eye.blocks.get(c[0], c[1], c[2]);
                            if (now != 0
                                    || eye.blocks.getFiller(c[0], c[1], c[2]) != 0
                                    || eye.extra(c[0], c[1], c[2])) continue;
                            int put =
                                    id(
                                            crust[
                                                    Math.floorMod(
                                                            c[0] * 73856093
                                                                    ^ c[1] * 19349663
                                                                    ^ c[2] * 83492791,
                                                            crust.length)]);
                            if (put == 0
                                    || !BlockReleaseQueue.set(
                                            w,
                                            c[0],
                                            c[1],
                                            c[2],
                                            0,
                                            put,
                                            0,
                                            0,
                                            BlockReleaseQueue.SILENT | 8)) continue;
                            m.cells.add(new int[] {c[0], c[1], c[2], 0, put});
                            n++;
                        }
                        if (i >= todo.size()) {
                            fin[0] = true;
                            TitanEngine.log(
                                    String.format(
                                            "VOLCANO %s: a crust of %d blocks over its head",
                                            who, m.cells.size()));
                        }
                        return Math.max(1, n);
                    }
                });
    }

    public static void lift(World w, String who) {
        Den d = den(w);
        load(w, d);
        for (Mark m : new ArrayList<>(d.marks))
            if (m.who.equals(who) && !m.gone) {
                m.gone = true;
                d.jobs.add(restores(m, d));
                d.marks.remove(m);
                d.dirty = true;
                TitanEngine.log(
                        String.format(
                                "VOLCANO %s: its crust goes, %d blocks", who, m.cells.size()));
            }
    }

    public static void clear(World w) {
        Den d = den(w);
        load(w, d);
        for (Mark m : d.marks)
            if (!m.gone) {
                m.gone = true;
                d.jobs.add(restores(m, d));
            }
        d.marks.clear();
        d.dirty = true;
    }

    public static void tick(World w) {
        Den d = dens.get(w);
        if (d == null) {
            if (!looked.add(w) || !Files.exists(file(w))) return;
            d = den(w);
        }
        d.now++;
        load(w, d);
        if (d.now % 100 == 0)
            for (Mark m : new ArrayList<>(d.marks))
                if (!m.gone && !there(m.who)) {
                    m.gone = true;
                    d.jobs.add(restores(m, d));
                    d.marks.remove(m);
                    d.dirty = true;
                    TitanEngine.log("VOLCANO " + m.who + ": is gone, so is its crust");
                }
        long t0 = System.nanoTime();
        int done = 0;
        boolean[] fin = new boolean[1];
        while (!d.jobs.isEmpty() && done < PER_TICK && (System.nanoTime() - t0) / 1e6 < MS) {
            fin[0] = false;
            done += d.jobs.peek().work(w, PER_TICK - done, t0, fin);
            if (fin[0]) {
                d.jobs.poll();
                d.dirty = true;
            }
        }
        if (d.dirty && d.now % 60 == 0) {
            d.dirty = false;
            write(w, d);
        }
    }

    private static boolean there(String who) {
        for (TitanPart p : TitanEngine.parts)
            if (p.parent == null && (p.name.equals(who) || p.name.startsWith(who + ".")))
                return true;
        return false;
    }

    private static Job restores(Mark m, Den d) {
        return new Job() {
            int i = m.cells.size() - 1, n0;

            @Override
            public int work(World w, int left, long t0, boolean[] fin) {
                SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
                int n = 0;
                while (i >= 0 && n < left && (System.nanoTime() - t0) / 1e6 < MS) {
                    int[] c = m.cells.get(i);
                    if (!eye.at(c[0], c[1], c[2])) {
                        if (++n0 > 200) i--;
                        return Math.max(1, n);
                    }
                    if (eye.blocks.get(c[0], c[1], c[2]) == c[4]) {
                        BlockReleaseQueue.set(
                                w,
                                c[0],
                                c[1],
                                c[2],
                                c[4],
                                c[3],
                                0,
                                0,
                                BlockReleaseQueue.SILENT | 8);
                        n++;
                    }
                    i--;
                }
                if (i < 0) {
                    fin[0] = true;
                    d.dirty = true;
                }
                return Math.max(1, n);
            }
        };
    }

    private static final class Saved {
        List<Mark> marks = new ArrayList<>();
    }

    private static Path file(World w) {
        return w.getSavePath().resolve("titans-volcano.json");
    }

    private static void write(World w, Den d) {
        try {
            Saved s = new Saved();
            for (Mark m : d.marks) if (!m.gone) s.marks.add(m);
            Path f = file(w);
            if (s.marks.isEmpty()) {
                Files.deleteIfExists(f);
                return;
            }
            Path t = f.resolveSibling(f.getFileName() + ".new");
            Files.writeString(t, new Gson().toJson(s));
            try {
                Files.move(
                        t, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(t, f, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            TitanEngine.log("VOLCANO: could not write " + file(w) + ": " + e);
        }
    }

    private static void load(World w, Den d) {
        if (d.loaded) return;
        d.loaded = true;
        try {
            if (!Files.exists(file(w))) return;
            Saved s = new Gson().fromJson(Files.readString(file(w)), Saved.class);
            if (s == null) return;
            d.marks.addAll(s.marks);
            TitanEngine.log(
                    String.format("VOLCANO: %d crusts from before the last stop", d.marks.size()));
        } catch (Exception e) {
            TitanEngine.log("VOLCANO: could not read " + file(w) + ": " + e);
        }
    }

    public static void stop() {
        for (Map.Entry<World, Den> e : dens.entrySet()) write(e.getKey(), e.getValue());
    }
}
