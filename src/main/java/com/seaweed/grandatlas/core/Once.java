package com.seaweed.grandatlas.core;

import java.util.HashSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;

/**
 * Values built once and shared by every worldgen thread. A thread that asks for a value another
 * thread is building waits for it instead of building it again: after a teleport, a dozen chunk
 * and Distant Horizons threads all want the same new set pieces and cave cells at once, and
 * building each one a dozen times over froze the server (2026-12-09).
 *
 * <p>Each value has a weight (a cave cell's piece count, say). Past {@code cap} the oldest values
 * are dropped until a quarter of the room is free, instead of wiping everything: the values in use
 * round the player stay. Values are pure functions of the seed and the key, so a dropped one just
 * gets built again.
 *
 * <p>Waiting can't deadlock as long as no value, while being built, asks (through any chain) for
 * itself: the caches using this never did, since doing so used to recurse without end. A thread
 * that asks for a key it is itself building gets {@code reentry}'s value, or an error.
 */
public final class Once<V> {
    private final ConcurrentHashMap<Long, FutureTask<V>> map = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<Long> order = new ConcurrentLinkedQueue<>();
    private final ThreadLocal<HashSet<Long>> building = ThreadLocal.withInitial(HashSet::new);
    private final String what;
    private final long cap;
    private final ToLongFunction<V> weight;
    private long load; // guarded by this

    public Once(String what, long cap, ToLongFunction<V> weight) {
        this.what = what;
        this.cap = cap;
        this.weight = weight;
    }

    public V get(long key, Supplier<V> make) {
        return get(key, make, null);
    }

    /** As {@link #get(long, Supplier)}; a thread asking for a key it is building gets {@code reentry} instead. */
    public V get(long key, Supplier<V> make, Supplier<V> reentry) {
        FutureTask<V> task = map.get(key);
        if (task != null && task.isDone()) return done(key, task);
        if (task == null) {
            FutureTask<V> mine = new FutureTask<>(make::get);
            task = map.putIfAbsent(key, mine);
            if (task == null) {
                order.add(key);
                HashSet<Long> mineNow = building.get();
                mineNow.add(key);
                try {
                    mine.run();
                } finally {
                    mineNow.remove(key);
                }
                V v = done(key, mine);
                long w = Math.max(1, weight.applyAsLong(v));
                synchronized (this) {
                    if (map.get(key) == mine) {
                        load += w;
                        if (load > cap) trim(key);
                    }
                }
                return v;
            }
        }
        if (!task.isDone() && building.get().contains(key)) {
            if (reentry != null) return reentry.get();
            throw new IllegalStateException("Grand Atlas " + what + " " + key + " asked for itself while being built");
        }
        return done(key, task);
    }

    private V done(long key, FutureTask<V> task) {
        try {
            return task.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (ExecutionException e) {
            map.remove(key, task);
            Throwable c = e.getCause();
            if (c instanceof RuntimeException r) throw r;
            if (c instanceof Error r) throw r;
            throw new IllegalStateException("Grand Atlas " + what + " " + key + " failed", c);
        }
    }

    /** Drops the oldest values until a quarter of the room is free; keeps {@code keep}. Holds this. */
    private void trim(long keep) {
        long target = cap - cap / 4;
        int guard = order.size() + 1;
        while (load > target && guard-- > 0) {
            Long k = order.poll();
            if (k == null) break;
            if (k == keep) {
                order.add(k);
                continue;
            }
            FutureTask<V> t = map.remove(k);
            if (t != null && t.isDone()) {
                try {
                    load -= Math.max(1, weight.applyAsLong(t.get()));
                } catch (Exception ignored) {
                    // a failed value never added its weight
                }
            }
        }
        if (load < 0) load = 0;
    }
}
