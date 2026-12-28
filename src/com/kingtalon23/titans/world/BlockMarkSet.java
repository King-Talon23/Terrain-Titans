package com.kingtalon23.titans.world;

import it.unimi.dsi.fastutil.ints.Int2ByteMap;
import it.unimi.dsi.fastutil.ints.Int2ByteOpenHashMap;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public final class BlockMarkSet {
    private static final int MAGIC = 0x54423032;
    public static final byte WALL = 0, BED = 1, BENCH = 2, CHEST = 3, DOOR = 4, LITTLE = 5;
    private final Map<Long, Int2ByteOpenHashMap> chunks = new ConcurrentHashMap<>();
    private final Set<Long> dirty = ConcurrentHashMap.newKeySet();
    final Set<Long> news = ConcurrentHashMap.newKeySet();

    static long key(int a, int b) {
        return (long) a << 32 | b & 0xffffffffL;
    }

    static int cell(int x, int y, int z) {
        return (y & 1023) << 10 | (z & 31) << 5 | x & 31;
    }

    boolean none() {
        return chunks.isEmpty();
    }

    int columns() {
        return chunks.size();
    }

    long size() {
        long n = 0;
        for (Int2ByteOpenHashMap s : chunks.values())
            synchronized (s) {
                n += s.size();
            }
        return n;
    }

    public boolean add(int x, int y, int z, byte kind) {
        boolean[] is = {false, false};
        chunks.compute(
                key(x >> 5, z >> 5),
                (k, s) -> {
                    if (s == null) {
                        s = new Int2ByteOpenHashMap(4);
                        s.defaultReturnValue((byte) -1);
                    }
                    synchronized (s) {
                        byte was = s.put(cell(x, y, z), kind);
                        is[0] = was < 0;
                        is[1] = was != kind;
                    }
                    return s;
                });
        if (is[1]) {
            dirty.add(key(x >> 9, z >> 9));
            news.add(key(x >> 5, z >> 5));
        }
        return is[0];
    }

    boolean remove(int x, int y, int z) {
        if (chunks.isEmpty()) return false;
        boolean[] is = {false};
        chunks.computeIfPresent(
                key(x >> 5, z >> 5),
                (k, s) -> {
                    synchronized (s) {
                        is[0] = s.remove(cell(x, y, z)) >= 0;
                        return s.isEmpty() ? null : s;
                    }
                });
        if (is[0]) {
            dirty.add(key(x >> 9, z >> 9));
            news.add(key(x >> 5, z >> 5));
        }
        return is[0];
    }

    void drop(long column) {
        if (chunks.remove(column) != null) {
            dirty.add(key((int) (column >> 32) >> 4, (int) column >> 4));
            news.add(column);
        }
    }

    public boolean has(int x, int y, int z) {
        Int2ByteOpenHashMap s = chunks.isEmpty() ? null : chunks.get(key(x >> 5, z >> 5));
        if (s == null) return false;
        synchronized (s) {
            return s.containsKey(cell(x, y, z));
        }
    }

    Set<Long> all() {
        return chunks.keySet();
    }

    int[] cells(long column) {
        Int2ByteOpenHashMap s = chunks.get(column);
        if (s == null) return new int[0];
        synchronized (s) {
            int[] l = new int[s.size()];
            int n = 0;
            for (Int2ByteMap.Entry e : s.int2ByteEntrySet())
                l[n++] = e.getIntKey() | e.getByteValue() << 20;
            return l;
        }
    }

    boolean in(int cx, int cz) {
        return !chunks.isEmpty() && chunks.containsKey(key(cx, cz));
    }

    boolean dirty() {
        return !dirty.isEmpty();
    }

    private static Path file(Path dir, long region) {
        return dir.resolve((int) (region >> 32) + "." + (int) region + ".built");
    }

    synchronized void save(Path dir) throws IOException {
        for (long r : new ArrayList<>(dirty)) {
            dirty.remove(r);
            try {
                int rx = (int) (r >> 32), rz = (int) r;
                List<Object[]> all = new ArrayList<>();
                for (int a = 0; a < 16; a++)
                    for (int b = 0; b < 16; b++) {
                        int[] l = cells(key((rx << 4) + a, (rz << 4) + b));
                        if (l.length > 0) all.add(new Object[] {a << 4 | b, l});
                    }
                Path f = file(dir, r);
                if (all.isEmpty()) {
                    Files.deleteIfExists(f);
                    continue;
                }
                Files.createDirectories(dir);
                Path t = f.resolveSibling(f.getFileName() + ".new");
                try (DataOutputStream o =
                        new DataOutputStream(
                                new BufferedOutputStream(
                                        new GZIPOutputStream(Files.newOutputStream(t))))) {
                    o.writeInt(MAGIC);
                    o.writeInt(all.size());
                    for (Object[] c : all) {
                        int[] l = (int[]) c[1];
                        java.util.Arrays.sort(l);
                        o.writeInt((Integer) c[0]);
                        o.writeInt(l.length);
                        int was = 0;
                        for (int v : l) {
                            o.writeInt(v - was);
                            was = v;
                        }
                    }
                }
                Files.move(t, f, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException | RuntimeException e) {
                dirty.add(r);
                throw e;
            }
        }
    }

    List<String> load(Path dir) {
        List<String> bad = new ArrayList<>();
        if (!Files.isDirectory(dir)) return bad;
        try (DirectoryStream<Path> l = Files.newDirectoryStream(dir, "*.built")) {
            for (Path f : l) {
                String[] n = f.getFileName().toString().split("\\.");
                Map<Long, int[]> got = new java.util.HashMap<>();
                try (DataInputStream i =
                        new DataInputStream(
                                new BufferedInputStream(
                                        new GZIPInputStream(Files.newInputStream(f))))) {
                    int rx = Integer.parseInt(n[0]), rz = Integer.parseInt(n[1]);
                    if (i.readInt() != MAGIC) throw new IOException("not one of these files");
                    for (int c = i.readInt(); c > 0; c--) {
                        int at = i.readInt(), was = 0;
                        int[] v = new int[Math.min(i.readInt(), 1 << 20)];
                        for (int k = 0; k < v.length; k++) v[k] = was += i.readInt();
                        got.put(key((rx << 4) + (at >> 4), (rz << 4) + (at & 15)), v);
                    }
                } catch (Exception e) {
                    bad.add(f.getFileName() + ": " + e);
                    try {
                        Files.move(
                                f,
                                f.resolveSibling(f.getFileName() + ".damaged"),
                                StandardCopyOption.REPLACE_EXISTING);
                    } catch (IOException x) {
                        bad.add(x.toString());
                    }
                }
                got.forEach((k, v) -> {
                    Int2ByteOpenHashMap s =
                            chunks.computeIfAbsent(
                                    k,
                                    q -> {
                                        Int2ByteOpenHashMap m = new Int2ByteOpenHashMap(v.length);
                                        m.defaultReturnValue((byte) -1);
                                        return m;
                                    });
                    synchronized (s) {
                        for (int c : v) s.putIfAbsent(c & 0xfffff, (byte) (c >> 20 & 7));
                    }
                    news.add(k);
                });
            }
        } catch (IOException e) {
            bad.add(e.toString());
        }
        return bad;
    }
}
