package com.kvstore.common;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * The only class that reads configuration. Everybody else gets values from here.
 *
 * Order of precedence (lowest to highest): built-in defaults, config.properties, command line.
 * Command line: --id N, --config path, and any property key as --key value or --key=value,
 * for example: --id 1 --key.mode EXACT --server.bindAddress=0.0.0.0
 */
public final class Config {

    public static final String DEFAULT_FILE = "config.properties";

    private static final Map<String, String> DEFAULTS = Map.ofEntries(
            Map.entry("key.maxLength", "16"),
            Map.entry("key.mode", "MAX"),
            Map.entry("value.maxLength", "4080"),
            Map.entry("store.maxEntries", "256"),
            Map.entry("protocol.maxLineBytes", "65536"),
            Map.entry("server.bindAddress", "127.0.0.1"),
            Map.entry("nodes", "127.0.0.1:5000,127.0.0.1:5001,127.0.0.1:5002"),
            Map.entry("forward.timeoutMs", "2000"),
            Map.entry("replication.enabled", "false"),
            Map.entry("persistence.enabled", "true"),
            Map.entry("storage.dir", "data"));

    private static final Set<String> KNOWN = DEFAULTS.keySet();

    private final int nodeId;
    private final int keyMaxLength;
    private final KeyMode keyMode;
    private final int valueMaxLength;
    private final int storeMaxEntries;
    private final int maxLineBytes;
    private final String bindAddress;
    private final List<NodeAddress> nodes;
    private final int forwardTimeoutMs;
    private final boolean replicationEnabled;
    private final boolean persistenceEnabled;
    private final String storageDir;

    private Config(Map<String, String> v, int nodeId) {
        this.keyMaxLength = positiveInt(v, "key.maxLength");
        this.keyMode = parseKeyMode(v.get("key.mode"));
        this.valueMaxLength = positiveInt(v, "value.maxLength");
        this.storeMaxEntries = positiveInt(v, "store.maxEntries");
        this.maxLineBytes = positiveInt(v, "protocol.maxLineBytes");
        this.bindAddress = v.get("server.bindAddress");
        this.forwardTimeoutMs = positiveInt(v, "forward.timeoutMs");
        this.replicationEnabled = bool(v, "replication.enabled");
        this.persistenceEnabled = bool(v, "persistence.enabled");
        this.storageDir = v.get("storage.dir");

        List<NodeAddress> list = new ArrayList<>();
        for (String part : v.get("nodes").split(",")) {
            if (!part.isBlank()) {
                list.add(NodeAddress.parse(part.trim()));
            }
        }
        if (list.isEmpty()) {
            throw new IllegalArgumentException("'nodes' must contain at least one host:port");
        }
        this.nodes = List.copyOf(list);

        if (nodeId < 0 || nodeId >= nodes.size()) {
            throw new IllegalArgumentException(
                    "--id " + nodeId + " is out of range: 'nodes' has " + nodes.size() + " entries (valid: 0.."
                            + (nodes.size() - 1) + ")");
        }
        this.nodeId = nodeId;
    }

    /** Reads config.properties (or --config path) and applies command line overrides. */
    public static Config load(String[] args) throws IOException {
        Path file = Path.of(DEFAULT_FILE);
        boolean explicitFile = false;
        int id = 0;
        Map<String, String> overrides = new LinkedHashMap<>();

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (!arg.startsWith("--")) {
                throw new IllegalArgumentException("Unexpected argument: " + arg);
            }
            String name;
            String value;
            int eq = arg.indexOf('=');
            if (eq > 2) {
                name = arg.substring(2, eq);
                value = arg.substring(eq + 1);
            } else {
                name = arg.substring(2);
                if (i + 1 >= args.length) {
                    throw new IllegalArgumentException("Missing value for --" + name);
                }
                value = args[++i];
            }
            switch (name) {
                case "id" -> id = parseId(value);
                case "config" -> {
                    file = Path.of(value);
                    explicitFile = true;
                }
                default -> {
                    if (!KNOWN.contains(name)) {
                        throw new IllegalArgumentException("Unknown option --" + name);
                    }
                    overrides.put(name, value.trim());
                }
            }
        }

        Map<String, String> values = new HashMap<>(DEFAULTS);
        if (Files.exists(file)) {
            Properties props = new Properties();
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                props.load(reader);
            }
            for (String name : props.stringPropertyNames()) {
                if (KNOWN.contains(name)) {
                    values.put(name, props.getProperty(name).trim());
                } else {
                    System.err.println("[config] ignoring unknown key in " + file + ": " + name);
                }
            }
        } else if (explicitFile) {
            throw new IOException("Config file not found: " + file);
        } else {
            System.err.println("[config] " + file.toAbsolutePath() + " not found, using built-in defaults");
        }
        values.putAll(overrides);
        return new Config(values, id);
    }

    /** Defaults plus the given overrides, no file. Meant for tests. */
    public static Config of(Map<String, String> overrides, int nodeId) {
        Map<String, String> values = new HashMap<>(DEFAULTS);
        values.putAll(overrides);
        return new Config(values, nodeId);
    }

    public int nodeId() { return nodeId; }
    public int keyMaxLength() { return keyMaxLength; }
    public KeyMode keyMode() { return keyMode; }
    public int valueMaxLength() { return valueMaxLength; }
    public int storeMaxEntries() { return storeMaxEntries; }
    public int maxLineBytes() { return maxLineBytes; }
    public String bindAddress() { return bindAddress; }
    public List<NodeAddress> nodes() { return nodes; }
    public NodeAddress self() { return nodes.get(nodeId); }
    public int forwardTimeoutMs() { return forwardTimeoutMs; }
    public boolean replicationEnabled() { return replicationEnabled; }
    public boolean persistenceEnabled() { return persistenceEnabled; }
    public String storageDir() { return storageDir; }

    @Override
    public String toString() {
        return "Config{id=" + nodeId + ", self=" + self() + ", bind=" + bindAddress + ", nodes=" + nodes
                + ", key=" + keyMode + "/" + keyMaxLength + ", value.maxLength=" + valueMaxLength
                + ", store.maxEntries=" + storeMaxEntries + ", replication=" + replicationEnabled
                + ", persistence=" + persistenceEnabled + " (" + storageDir + ")}";
    }

    private static int parseId(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("--id must be an integer, got '" + text + "'");
        }
    }

    private static int positiveInt(Map<String, String> v, String name) {
        String text = v.get(name);
        try {
            int n = Integer.parseInt(text.trim());
            if (n > 0) {
                return n;
            }
        } catch (NumberFormatException ignored) {
            // falls through to the error below
        }
        throw invalid(name, text, "a positive integer");
    }

    private static boolean bool(Map<String, String> v, String name) {
        String text = v.get(name).trim();
        if (text.equalsIgnoreCase("true")) return true;
        if (text.equalsIgnoreCase("false")) return false;
        throw invalid(name, text, "true or false");
    }

    private static KeyMode parseKeyMode(String text) {
        try {
            return KeyMode.valueOf(text.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw invalid("key.mode", text, "MAX or EXACT");
        }
    }

    private static IllegalArgumentException invalid(String name, String value, String expected) {
        String hint = value != null && value.contains("#")
                ? " (note: .properties files do not support inline comments, put the comment on its own line)"
                : "";
        return new IllegalArgumentException(name + " must be " + expected + ", got '" + value + "'" + hint);
    }
}
