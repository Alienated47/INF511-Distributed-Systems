package com.kvstore.server;

import com.kvstore.common.KeyValueStore;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe in-memory store. Reads are lock-free (ConcurrentHashMap). Writes go through one lock so that
 * "check size, then insert" is atomic and the entry limit can never be exceeded by parallel SETs.
 *
 * Contract of the interface methods:
 * - set(): returns true if stored. Returns false only if the key is NEW and the store is full.
 *   Overwriting an existing key is always allowed, even when full.
 * - getAll(): consistent snapshot copy (safe to serialize while other threads keep writing).
 * - loadAll(): replaces the whole content and deliberately bypasses the limit (used once at startup).
 */
public final class InMemoryKeyValueStore implements KeyValueStore {

    private final ConcurrentHashMap<String, String> map = new ConcurrentHashMap<>();
    private final Object writeLock = new Object();
    private final int maxEntries;

    public InMemoryKeyValueStore(int maxEntries) {
        this.maxEntries = maxEntries;
    }

    @Override
    public Optional<String> get(String key) {
        if (key == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(map.get(key));
    }

    @Override
    public boolean set(String key, String value) {
        synchronized (writeLock) {
            if (!map.containsKey(key) && map.size() >= maxEntries) {
                return false;
            }
            map.put(key, value);
            return true;
        }
    }

    @Override
    public int size() {
        return map.size();
    }

    @Override
    public Map<String, String> getAll() {
        synchronized (writeLock) {
            return new HashMap<>(map);
        }
    }

    @Override
    public void loadAll(Map<String, String> entries) {
        synchronized (writeLock) {
            map.clear();
            map.putAll(entries);
        }
    }
}
