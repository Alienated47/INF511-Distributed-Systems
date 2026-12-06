package com.kvstore;

import com.kvstore.common.KeyValueStore;
import com.kvstore.persistence.JsonPersistence;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class JsonPersistenceTest {

    // simple mock store, so persistence can be tested without the real store
    static class MockStore implements KeyValueStore {
        private final Map<String, String> map = new HashMap<>();

        @Override
        public Optional<String> get(String key) {
            return Optional.ofNullable(map.get(key));
        }

        @Override
        public boolean set(String key, String value) {
            map.put(key, value);
            return true;
        }

        @Override
        public int size() {
            return map.size();
        }

        @Override
        public Map<String, String> getAll() {
            return new HashMap<>(map);
        }

        @Override
        public void loadAll(Map<String, String> entries) {
            map.clear();
            map.putAll(entries);
        }
    }

    @Test
    void saveAndLoadShouldPreserveEntries(@TempDir Path tempDir) throws Exception {
        JsonPersistence persistence = new JsonPersistence(tempDir.toString(), 0);

        MockStore storeToSave = new MockStore();
        storeToSave.set("city", "Berlin");
        storeToSave.set("message1", "Hello, I am Ali");

        // 1. save to disk
        persistence.save(storeToSave);

        // was the file created and the .tmp file cleaned up?
        assertTrue(Files.exists(tempDir.resolve("node-0.json")));
        assertFalse(Files.exists(tempDir.resolve("node-0.json.tmp")));

        // 2. load back into a new empty store
        MockStore storeToLoad = new MockStore();
        persistence.load(storeToLoad);

        assertEquals(2, storeToLoad.size());
        assertEquals(Optional.of("Berlin"), storeToLoad.get("city"));
        assertEquals(Optional.of("Hello, I am Ali"), storeToLoad.get("message1"));
    }

    @Test
    void loadShouldIgnoreFileWithWrongNodeId(@TempDir Path tempDir) throws Exception {
        // create the file for node-0 but deliberately set nodeId to 99 inside
        Path fakeFile = tempDir.resolve("node-0.json");
        String wrongJson = """
                {
                  "nodeId": 99,
                  "savedAt": "2026-12-05T10:00:00Z",
                  "count": 1,
                  "entries": { "test": "value" }
                }
                """;
        Files.writeString(fakeFile, wrongJson);

        JsonPersistence persistence = new JsonPersistence(tempDir.toString(), 0);
        MockStore store = new MockStore();
        persistence.load(store);

        // must not be loaded because the nodeId does not match
        assertEquals(0, store.size());
    }
}