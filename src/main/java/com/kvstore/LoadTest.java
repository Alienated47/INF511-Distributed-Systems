package com.kvstore;

import com.kvstore.client.KvClient;
import com.kvstore.common.Message;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class LoadTest {

    public static void main(String[] args) throws InterruptedException {
        String host = "127.0.0.1";
        int port = 5000;
        int clientCount = 100;

        for (int i = 0; i < args.length; i++) {
            if ("--host".equals(args[i]) && i + 1 < args.length) {
                host = args[++i];
            } else if ("--port".equals(args[i]) && i + 1 < args.length) {
                port = Integer.parseInt(args[++i]);
            } else if ("--clients".equals(args[i]) && i + 1 < args.length) {
                clientCount = Integer.parseInt(args[++i]);
            }
        }

        System.out.println("Yuk testi basliyor -> " + host + ":" + port + " | Istemci sayisi: " + clientCount);

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger errorCount = new AtomicInteger(0);
        CountDownLatch latch = new CountDownLatch(clientCount);

        long startTime = System.currentTimeMillis();

        final String targetHost = host;
        final int targetPort = port;

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < clientCount; i++) {
                final int clientId = i;
                executor.submit(() -> {
                    String key = "load_key_" + clientId;
                    String value = "value_" + clientId;
                    try (KvClient client = new KvClient(targetHost, targetPort)) {
                        client.connect();

                        Message setRes = client.set(key, value);
                        Message getRes = client.get(key);

                        if ("OK".equals(setRes.status())
                                && "OK".equals(getRes.status())
                                && value.equals(getRes.value())) {
                            successCount.incrementAndGet();
                        } else {
                            errorCount.incrementAndGet();
                        }
                    } catch (Exception e) {
                        errorCount.incrementAndGet();
                    } finally {
                        latch.countDown();
                    }
                });
            }
            latch.await();
        }

        long elapsedMs = System.currentTimeMillis() - startTime;
        int totalOps = clientCount * 2; // Her istemci 1 SET + 1 GET yapar
        double opsPerSec = elapsedMs > 0 ? (totalOps * 1000.0) / elapsedMs : totalOps;

        System.out.println("========== YUK TESTI SONUCU ==========");
        System.out.println("Toplam Istemci : " + clientCount);
        System.out.println("Basarili       : " + successCount.get());
        System.out.println("Hatali         : " + errorCount.get());
        System.out.println("Toplam Sure    : " + elapsedMs + " ms");
        System.out.printf("Hiz (Throughput): %.2f ops/sec%n", opsPerSec);
        System.out.println("======================================");
    }
}