package com.kvstore.persistence;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.kvstore.common.KeyValueStore;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.Collections;
import java.util.Map;

public class JsonPersistence {

    private final Path storageDir;
    private final int nodeId;
    private final ObjectMapper mapper;

    // JSON dosyasının yapısını temsil eden record
    public record Snapshot(
        int nodeId,
        String savedAt,
        int count,
        Map<String, String> entries
    ) {}

    public JsonPersistence(String storageDir, int nodeId) {
        this.storageDir = Path.of(storageDir);
        this.nodeId = nodeId;
        this.mapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    }

    private Path getDataFilePath() {
        return storageDir.resolve("node-" + nodeId + ".json");
    }

    private Path getTempFilePath() {
        return storageDir.resolve("node-" + nodeId + ".json.tmp");
    }

    /**
     * Açılışta veriyi diskten okuyup KeyValueStore'a yükler.
     */
    public void load(KeyValueStore store) throws IOException {
        Path dataFile = getDataFilePath();
        if (!Files.exists(dataFile)) {
            return; // Dosya yoksa sunucu boş başlar
        }

        Snapshot snapshot = mapper.readValue(dataFile.toFile(), Snapshot.class);
        if (snapshot.nodeId() != this.nodeId) {
            System.err.println("Uyari: Dosyadaki nodeId (" + snapshot.nodeId()
                    + ") bu node ile (" + this.nodeId + ") eslesmiyor. Veri yuklenmedi.");
            return;
        }

        if (snapshot.entries() != null) {
            store.loadAll(snapshot.entries());
        }
    }

    /**
     * Kapanışta RAM'deki veriyi önce .tmp dosyasına yazıp atomik olarak asıl dosyaya taşır.
     */
    public void save(KeyValueStore store) throws IOException {
        Files.createDirectories(storageDir);

        Map<String, String> entries = store.getAll();
        if (entries == null) {
            entries = Collections.emptyMap();
        }

        Snapshot snapshot = new Snapshot(
            this.nodeId,
            Instant.now().toString(),
            entries.size(),
            entries
        );

        Path tempFile = getTempFilePath();
        Path dataFile = getDataFilePath();

        // 1. Önce geçici .tmp dosyasına yaz
        mapper.writeValue(tempFile.toFile(), snapshot);

        // 2. Atomik olarak asıl dosyanın yerine taşı
        try {
            Files.move(tempFile, dataFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            // İşletim sistemi ATOMIC_MOVE desteklemiyorsa standart taşıma yap
            Files.move(tempFile, dataFile, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * Sunucu kapanırken otomatik olarak save() metodunu çalıştıran shutdown hook kaydeder.
     */
    public void registerShutdownHook(KeyValueStore store) {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                save(store);
                System.out.println("Veriler basariyla kaydedildi: " + getDataFilePath());
            } catch (IOException e) {
                System.err.println("Kapanista veri kaydedilemedi: " + e.getMessage());
            }
        }));
    }
}