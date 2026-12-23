package com.kingtalon23.titans.core;

import com.hypixel.hytale.server.core.universe.world.World;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BiConsumer;

public final class SafeExecutor {
    private static final ReentrantLock lock = new ReentrantLock();
    static long patience = 4000;
    private static final Map<String, long[]> told = new ConcurrentHashMap<>();
    static java.util.function.Consumer<String> log = TitanEngine::log;

    private SafeExecutor() {}

    public static boolean run(String context, Runnable task) {
        boolean acquired;
        try {
            acquired = lock.tryLock() || lock.tryLock(patience, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            acquired = lock.tryLock();
        }
        if (!acquired) {
            fault(context, "did not get in within " + patience + " ms, left out", null);
            return false;
        }
        try {
            task.run();
        } catch (Throwable e) {
            fault(context, e.toString(), e);
        } finally {
            lock.unlock();
        }
        return true;
    }

    public static void on(World world, Runnable task) {
        on(world, task, 3);
    }

    private static void on(World world, Runnable task, int attemptsLeft) {
        try {
            world.execute(() -> {
                wake(world);
                if (!run("task", task) && attemptsLeft > 1) {
                    on(world, task, attemptsLeft - 1);
                }
            });
        } catch (RuntimeException e) {
            fault("task", "world " + world.getName() + " takes none any more (" + e + ")", null);
        }
    }

    public static <T> BiConsumer<T, Throwable> done(BiConsumer<T, Throwable> then) {
        return (v, err) -> {
            for (int i = 0; i < 3; i++) if (run("result", () -> then.accept(v, err))) return;
        };
    }

    static boolean held() {
        return lock.isHeldByCurrentThread();
    }

    private static void fault(String what, String why, Throwable e) {
        try {
            StackTraceElement[] at = e == null ? new StackTraceElement[0] : e.getStackTrace();
            String key =
                    what
                            + "|"
                            + (e == null
                                    ? why
                                    : e.getClass().getName()
                                            + (at.length == 0 ? "" : at[0].toString()));
            boolean[] first = {false};
            long now = System.currentTimeMillis();
            long[] t =
                    told.computeIfAbsent(
                            key,
                            k -> {
                                first[0] = true;
                                return new long[] {now, 0};
                            });
            String more;
            synchronized (t) {
                if (!first[0]) {
                    t[1]++;
                    if (now - t[0] < 60_000) return;
                }
                more = first[0] ? "" : ", " + t[1] + " times since the last line";
                t[0] = now;
                t[1] = 0;
            }
            StringWriter s = new StringWriter();
            if (e != null && first[0]) {
                s.append('\n');
                e.printStackTrace(new PrintWriter(s));
            }
            log.accept(
                    "FAULT in "
                            + what
                            + " on "
                            + Thread.currentThread().getName()
                            + ": "
                            + why
                            + more
                            + "; the world goes on"
                            + s);
        } catch (Throwable x) {
        }
    }

    private static final Map<World, AtomicInteger> idle =
            java.util.Collections.synchronizedMap(new WeakHashMap<>());

    static boolean quiet(World w) {
        AtomicInteger i = idle.get(w);
        return i != null && i.get() > 0 && i.decrementAndGet() > 0;
    }

    static void rest(World w) {
        idle.computeIfAbsent(w, k -> new AtomicInteger()).set(30);
    }

    static void wake(World w) {
        AtomicInteger i = idle.get(w);
        if (i != null) i.set(0);
    }
}
