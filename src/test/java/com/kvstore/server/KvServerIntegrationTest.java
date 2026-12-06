package com.kvstore.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kvstore.client.KvClient;
import com.kvstore.common.ErrorCode;
import com.kvstore.common.KeyMode;
import com.kvstore.common.Message;
import com.kvstore.common.Validator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KvServerIntegrationTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private KvServer server;
    private int port;

    private void startServer(int maxEntries, int maxLineBytes) throws Exception {
        RequestHandler handler = new LocalRequestHandler(
                new InMemoryKeyValueStore(maxEntries), new Validator(16, KeyMode.MAX, 4080));
        server = new KvServer("127.0.0.1", 0, handler, maxLineBytes);
        server.start();
        port = server.getLocalPort();
        Thread.startVirtualThread(server::serve);
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop();
        }
    }

    /** Raw connection for protocol-level tests. */
    private final class Raw implements AutoCloseable {
        final Socket socket;
        final BufferedReader in;
        final OutputStream out;

        Raw() throws Exception {
            socket = new Socket("127.0.0.1", port);
            socket.setSoTimeout(3000);
            in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            out = socket.getOutputStream();
        }

        void send(String text) throws Exception {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.flush();
        }

        Message receive() throws Exception {
            return mapper.readValue(in.readLine(), Message.class);
        }

        @Override
        public void close() throws Exception {
            socket.close();
        }
    }

    @Test
    void clientRoundTripThroughRealServer() throws Exception {
        startServer(256, 65536);
        try (KvClient client = new KvClient("127.0.0.1", port)) {
            client.connect();
            assertEquals("OK", client.set("city", "Berlin").status());
            assertEquals("Berlin", client.get("city").value());
            assertEquals(ErrorCode.NOT_FOUND, client.get("missing").code());
            assertEquals(ErrorCode.KEY_TOO_LONG, client.set("a".repeat(17), "v").code());
        }
    }

    @Test
    void unicodeAndNewlinesSurviveTheRoundTrip() throws Exception {
        startServer(256, 65536);
        String value = "Grüße äöü ß 😀\nsecond line \"quotes\" \\ backslash";
        try (KvClient client = new KvClient("127.0.0.1", port)) {
            client.connect();
            assertEquals("OK", client.set("unicode", value).status());
            assertEquals(value, client.get("unicode").value());
        }
    }

    @Test
    void storeFullIsReportedOverTheWire() throws Exception {
        startServer(2, 65536);
        try (KvClient client = new KvClient("127.0.0.1", port)) {
            client.connect();
            client.set("a", "1");
            client.set("b", "2");
            assertEquals(ErrorCode.STORE_FULL, client.set("c", "3").code());
            assertEquals("OK", client.set("a", "again").status());
        }
    }

    @Test
    void badLinesGetBadRequestAndTheConnectionStaysUsable() throws Exception {
        startServer(256, 65536);
        try (Raw raw = new Raw()) {
            raw.send("{oops\n");
            assertEquals(ErrorCode.BAD_REQUEST, raw.receive().code());
            raw.send("null\n");
            assertEquals(ErrorCode.BAD_REQUEST, raw.receive().code());
            raw.send("\n");
            assertEquals(ErrorCode.BAD_REQUEST, raw.receive().code());
            raw.send("{\"op\":\"DELETE\",\"key\":\"a\"}\n");
            assertEquals(ErrorCode.BAD_REQUEST, raw.receive().code());

            // CRLF line endings are accepted as well
            raw.send("{\"op\":\"SET\",\"key\":\"a\",\"value\":\"1\"}\r\n");
            assertEquals("OK", raw.receive().status());
            raw.send("{\"op\":\"GET\",\"key\":\"a\"}\r\n");
            assertEquals("1", raw.receive().value());
        }
    }

    @Test
    void oversizedLineIsRejectedAndConnectionClosed() throws Exception {
        startServer(256, 64);
        try (Raw raw = new Raw()) {
            raw.send("a".repeat(200) + "\n");
            assertEquals(ErrorCode.BAD_REQUEST, raw.receive().code());
            assertNull(raw.in.readLine()); // server closed the connection
        }
    }

    @Test
    void hundredClientsAtTheSameTime() throws Exception {
        startServer(256, 65536);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < 100; i++) {
                final int id = i;
                results.add(pool.submit(() -> {
                    try (KvClient client = new KvClient("127.0.0.1", port)) {
                        client.connect();
                        String key = "client" + id;
                        boolean set = "OK".equals(client.set(key, "value-" + id).status());
                        boolean get = ("value-" + id).equals(client.get(key).value());
                        return set && get;
                    }
                }));
            }
            for (Future<Boolean> result : results) {
                assertTrue(result.get());
            }
        }
    }

    @Test
    void stopClosesIdleConnectionsAndDoesNotHang() throws Exception {
        startServer(256, 65536);
        try (Raw raw = new Raw()) {
            server.stop();
            try {
                assertEquals(-1, raw.socket.getInputStream().read());
            } catch (SocketException connectionReset) {
                // a reset is fine too; only a read timeout would mean the server kept the connection open
            }
        }
    }
}
