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

    // Kişi A'nın kodu bitmeden test yapabilmek için basit sahte (mock) store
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
        storeToSave.set("sehir", "Istanbul");
        storeToSave.set("mesaj1", "Merhaba ben Ali");

        // 1. Diske kaydet
        persistence.save(storeToSave);

        // Dosya oluştu mu ve .tmp dosyası temizlendi mi?
        assertTrue(Files.exists(tempDir.resolve("node-0.json")));
        assertFalse(Files.exists(tempDir.resolve("node-0.json.tmp")));

        // 2. Yeni boş bir store'a geri yükle
        MockStore storeToLoad = new MockStore();
        persistence.load(storeToLoad);

        assertEquals(2, storeToLoad.size());
        assertEquals(Optional.of("Istanbul"), storeToLoad.get("sehir"));
        assertEquals(Optional.of("Merhaba ben Ali"), storeToLoad.get("mesaj1"));
    }

    @Test
    void loadShouldIgnoreFileWithWrongNodeId(@TempDir Path tempDir) throws Exception {
        // node-0 için dosya oluştur ama içindeki nodeId'yi bilerek 99 yap
        Path fakeFile = tempDir.resolve("node-0.json");
        String wrongJson = """
                {
                  "nodeId": 99,
                  "savedAt": "2026-12-05T10:00:00Z",
                  "count": 1,
                  "entries": { "test": "deger" }
                }
                """;
        Files.writeString(fakeFile, wrongJson);

        JsonPersistence persistence = new JsonPersistence(tempDir.toString(), 0);
        MockStore store = new MockStore();
        persistence.load(store);

        // nodeId uyuşmadığı için yüklenmemiş olmalı
        assertEquals(0, store.size());
    }
}