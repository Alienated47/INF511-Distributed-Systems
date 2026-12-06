package com.kvstore.server;

import com.kvstore.common.Config;
import com.kvstore.common.KeyValueStore;
import com.kvstore.common.Validator;
import com.kvstore.distributed.DistributedRequestHandler;
import com.kvstore.persistence.JsonPersistence;

import java.io.IOException;

/**
 * Entry point: java -jar kv-store.jar --id 0
 * Optional: --config path, and any config key as an override, e.g. --key.mode EXACT --server.bindAddress 0.0.0.0
 */
public final class ServerMain {

    public static void main(String[] args) {
        Config config;
        try {
            config = Config.load(args);
        } catch (IllegalArgumentException | IOException e) {
            System.err.println("Configuration error: " + e.getMessage());
            System.exit(2);
            return;
        }
        System.out.println("[node-" + config.nodeId() + "] " + config);

        KeyValueStore store = new InMemoryKeyValueStore(config.storeMaxEntries());
        JsonPersistence persistence = openPersistence(config, store);

        RequestHandler handler = new LocalRequestHandler(store, Validator.from(config));
        handler = DistributedRequestHandler.from(config, handler);

        KvServer server = new KvServer(config.bindAddress(), config.self().port(), handler, config.maxLineBytes());
        try {
            server.start();
        } catch (IOException e) {
            System.err.println("Cannot listen on " + config.bindAddress() + ":" + config.self().port() + ": " + e.getMessage());
            System.exit(1);
            return;
        }

        // Runs on Ctrl+C / SIGTERM. Not on kill -9 or when a Windows console window is closed (known limitation).
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("[node-" + config.nodeId() + "] shutting down");
            server.stop(); // first stop accepting and writing, then snapshot
            if (persistence != null) {
                try {
                    persistence.save(store);
                    System.out.println("[node-" + config.nodeId() + "] saved " + store.size() + " entries");
                } catch (Exception e) {
                    System.err.println("[node-" + config.nodeId() + "] saving failed: " + e);
                }
            }
        }, "shutdown-hook"));

        System.out.println("[node-" + config.nodeId() + "] listening on " + config.bindAddress() + ":" + server.getLocalPort());
        server.serve();
    }

    private static JsonPersistence openPersistence(Config config, KeyValueStore store) {
        if (!config.persistenceEnabled()) {
            return null;
        }
        JsonPersistence persistence;
        try {
            persistence = new JsonPersistence(config.storageDir(), config.nodeId());
        } catch (Exception e) {
            System.err.println("Persistence disabled, cannot initialise it: " + e);
            return null;
        }
        try {
            persistence.load(store);
            System.out.println("[node-" + config.nodeId() + "] loaded " + store.size() + " entries");
        } catch (Exception e) {
            System.err.println("Could not load saved data, starting empty: " + e);
        }
        return persistence;
    }

    private ServerMain() {}
}
