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

    // record representing the structure of the JSON file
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
     * On startup, reads the data from disk and loads it into the KeyValueStore.
     */
    public void load(KeyValueStore store) throws IOException {
        Path dataFile = getDataFilePath();
        if (!Files.exists(dataFile)) {
            return; // no file: the server starts empty
        }

        Snapshot snapshot = mapper.readValue(dataFile.toFile(), Snapshot.class);
        if (snapshot.nodeId() != this.nodeId) {
            System.err.println("Warning: nodeId in file (" + snapshot.nodeId()
                    + ") does not match this node (" + this.nodeId + "). Data not loaded.");
            return;
        }

        if (snapshot.entries() != null) {
            store.loadAll(snapshot.entries());
        }
    }

    /**
     * On shutdown, writes the in-memory data to a .tmp file first, then atomically moves it over the real file.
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

        // 1. write to the temporary .tmp file first
        mapper.writeValue(tempFile.toFile(), snapshot);

        // 2. atomically replace the real file
        try {
            Files.move(tempFile, dataFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            // fall back to a normal move if the OS doesn't support ATOMIC_MOVE
            Files.move(tempFile, dataFile, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * Registers a shutdown hook that calls save() automatically when the server shuts down.
     */
    public void registerShutdownHook(KeyValueStore store) {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                save(store);
                System.out.println("Data saved successfully: " + getDataFilePath());
            } catch (IOException e) {
                System.err.println("Could not save data on shutdown: " + e.getMessage());
            }
        }));
    }
}