package com.kvstore;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kvstore.client.KvClient;
import com.kvstore.common.Message;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class KvClientTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void clientShouldSetGetAndHandleNotFound() throws Exception {
        // port 0: the OS picks a free port
        try (ServerSocket serverSocket = new ServerSocket(0)) {
            int port = serverSocket.getLocalPort();

            // start a tiny fake TCP server in the background that accepts one connection
            Thread serverThread = Thread.startVirtualThread(() -> {
                Map<String, String> fakeDb = new HashMap<>();
                try (Socket clientSocket = serverSocket.accept();
                     BufferedReader reader = new BufferedReader(
                             new InputStreamReader(clientSocket.getInputStream(), StandardCharsets.UTF_8));
                     BufferedWriter writer = new BufferedWriter(
                             new OutputStreamWriter(clientSocket.getOutputStream(), StandardCharsets.UTF_8))) {

                    String line;
                    while ((line = reader.readLine()) != null) {
                        Message req = mapper.readValue(line.trim(), Message.class);
                        Message res;

                        if ("SET".equals(req.op())) {
                            fakeDb.put(req.key(), req.value());
                            res = Message.ok();
                        } else if ("GET".equals(req.op())) {
                            if (fakeDb.containsKey(req.key())) {
                                res = Message.ok(fakeDb.get(req.key()));
                            } else {
                                res = Message.error("NOT_FOUND");
                            }
                        } else {
                            res = Message.error("BAD_REQUEST");
                        }

                        writer.write(mapper.writeValueAsString(res));
                        writer.write("\n");
                        writer.flush();
                    }
                } catch (Exception ignored) {
                    // the loop ends when the client closes the connection
                }
            });

            // connect the real KvClient to the fake server and test it
            try (KvClient client = new KvClient("127.0.0.1", port)) {
                client.connect();

                // 1. SET test
                Message setRes = client.set("message1", "Hello, I am Ali");
                assertEquals("OK", setRes.status());

                // 2. GET test
                Message getRes = client.get("message1");
                assertEquals("OK", getRes.status());
                assertEquals("Hello, I am Ali", getRes.value());

                // 3. missing key (NOT_FOUND) test
                Message notFoundRes = client.get("missingKey");
                assertEquals("ERR", notFoundRes.status());
                assertEquals("NOT_FOUND", notFoundRes.code());
            }

            serverThread.join(2000);
        }
    }
}