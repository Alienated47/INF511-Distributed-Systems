package com.kvstore.server;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryKeyValueStoreTest {

    @Test
    void setThenGet() {
        InMemoryKeyValueStore store = new InMemoryKeyValueStore(256);
        assertTrue(store.set("a", "1"));
        assertEquals(Optional.of("1"), store.get("a"));
        assertEquals(Optional.empty(), store.get("missing"));
    }

    @Test
    void newKeyIsRejectedWhenFullButOverwriteIsAllowed() {
        InMemoryKeyValueStore store = new InMemoryKeyValueStore(2);
        assertTrue(store.set("a", "1"));
        assertTrue(store.set("b", "2"));
        assertFalse(store.set("c", "3"));
        assertTrue(store.set("a", "changed"));
        assertEquals(Optional.of("changed"), store.get("a"));
        assertEquals(2, store.size());
    }

    @Test
    void limitHoldsUnderHeavyConcurrentSets() throws Exception {
        InMemoryKeyValueStore store = new InMemoryKeyValueStore(256);
        AtomicInteger accepted = new AtomicInteger();
        CountDownLatch go = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int t = 0; t < 64; t++) {
                final int thread = t;
                pool.submit(() -> {
                    go.await();
                    for (int i = 0; i < 20; i++) { // 1280 distinct keys fight for 256 slots
                        if (store.set("k" + thread + "-" + i, "v")) {
                            accepted.incrementAndGet();
                        }
                    }
                    return null;
                });
            }
            go.countDown();
        } // close() waits for all tasks

        assertEquals(256, accepted.get());
        assertEquals(256, store.size());
    }

    @Test
    void getAllIsACopyAndLoadAllReplacesContent() {
        InMemoryKeyValueStore store = new InMemoryKeyValueStore(256);
        store.set("a", "1");
        Map<String, String> snapshot = store.getAll();
        store.set("b", "2");
        assertEquals(1, snapshot.size());

        store.loadAll(Map.of("x", "10", "y", "20"));
        assertEquals(2, store.size());
        assertEquals(Optional.empty(), store.get("a"));
        assertEquals(Optional.of("10"), store.get("x"));
    }
}
