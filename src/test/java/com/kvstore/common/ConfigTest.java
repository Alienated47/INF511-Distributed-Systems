package com.kvstore.common;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigTest {

    @Test
    void defaultsMatchTheAssignment() {
        Config c = Config.of(Map.of(), 0);
        assertEquals(16, c.keyMaxLength());
        assertEquals(KeyMode.MAX, c.keyMode());
        assertEquals(4080, c.valueMaxLength());
        assertEquals(256, c.storeMaxEntries());
        assertEquals(new NodeAddress("127.0.0.1", 5000), c.self());
    }

    @Test
    void fileValuesAreOverriddenByCommandLine(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("c.properties");
        Files.writeString(file, "key.mode=EXACT\nstore.maxEntries=10\nnodes=10.0.0.1:6000,10.0.0.2:6001\n");

        Config c = Config.load(new String[] {"--config", file.toString(), "--id", "1", "--store.maxEntries=20"});

        assertEquals(KeyMode.EXACT, c.keyMode());          // from file
        assertEquals(20, c.storeMaxEntries());             // command line wins
        assertEquals(new NodeAddress("10.0.0.2", 6001), c.self());
    }

    @Test
    void inlineCommentInPropertiesFileGivesAClearError(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("c.properties");
        Files.writeString(file, "key.mode=MAX   # MAX or EXACT\n");

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> Config.load(new String[] {"--config", file.toString()}));
        assertTrue(e.getMessage().contains("inline comments"));
    }

    @Test
    void badIdAndUnknownOptionAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> Config.of(Map.of(), 3));
        assertThrows(IllegalArgumentException.class, () -> Config.load(new String[] {"--no.such.key", "1"}));
    }
}
