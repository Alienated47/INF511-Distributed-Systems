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
        // Port 0: işletim sistemi rastgele boş bir port seçer
        try (ServerSocket serverSocket = new ServerSocket(0)) {
            int port = serverSocket.getLocalPort();

            // Arka planda tek bağlantılık mini sahte TCP sunucu başlat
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
                    // Client bağlantıyı kapattığında döngü biter
                }
            });

            // Gerçek KvClient ile sahte sunucuya bağlan ve test et
            try (KvClient client = new KvClient("127.0.0.1", port)) {
                client.connect();

                // 1. SET testi
                Message setRes = client.set("mesaj1", "Merhaba ben Ali");
                assertEquals("OK", setRes.status());

                // 2. GET testi
                Message getRes = client.get("mesaj1");
                assertEquals("OK", getRes.status());
                assertEquals("Merhaba ben Ali", getRes.value());

                // 3. Olmayan key (NOT_FOUND) testi
                Message notFoundRes = client.get("olmayanKey");
                assertEquals("ERR", notFoundRes.status());
                assertEquals("NOT_FOUND", notFoundRes.code());
            }

            serverThread.join(2000);
        }
    }
}