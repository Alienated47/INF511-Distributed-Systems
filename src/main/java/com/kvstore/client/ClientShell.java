package com.kvstore.client;

import com.kvstore.common.Message;

import java.io.IOException;
import java.util.Scanner;

public class ClientShell {

    public static void main(String[] args) {
        String host = "127.0.0.1";
        int port = 5000;

        // --host ve --port parametrelerini oku
        for (int i = 0; i < args.length; i++) {
            if ("--host".equals(args[i]) && i + 1 < args.length) {
                host = args[++i];
            } else if ("--port".equals(args[i]) && i + 1 < args.length) {
                try {
                    port = Integer.parseInt(args[++i]);
                } catch (NumberFormatException e) {
                    System.err.println("Hata: Gecersiz port numarasi: " + args[i]);
                    return;
                }
            }
        }

        System.out.println("Baglaniliyor: " + host + ":" + port + " ...");

        try (KvClient client = new KvClient(host, port);
             Scanner scanner = new Scanner(System.in)) {

            client.connect();
            System.out.println("Baglandi! Komutlar: SET <key> <value> | GET <key> | EXIT");

            while (true) {
                System.out.print("> ");
                if (!scanner.hasNextLine()) {
                    break;
                }

                String line = scanner.nextLine().trim();
                if (line.isEmpty()) {
                    continue;
                }

                if ("EXIT".equalsIgnoreCase(line)) {
                    System.out.println("Cikis yapiliyor...");
                    break;
                }

                handleCommand(client, line);
            }

        } catch (IOException e) {
            System.err.println("Baglanti hatasi: " + e.getMessage());
        }
    }

    private static void handleCommand(KvClient client, String line) {
        // En fazla 3 parçaya böl: [KOMUT, KEY, VALUE (boşluk içerebilir)]
        String[] parts = line.split("\\s+", 3);
        String cmd = parts[0].toUpperCase();

        try {
            switch (cmd) {
                case "GET" -> {
                    if (parts.length < 2) {
                        System.out.println("Kullanim: GET <key>");
                        return;
                    }
                    Message response = client.get(parts[1]);
                    printResponse(response);
                }
                case "SET" -> {
                    if (parts.length < 3) {
                        System.out.println("Kullanim: SET <key> <value>");
                        return;
                    }
                    Message response = client.set(parts[1], parts[2]);
                    printResponse(response);
                }
                default -> System.out.println("Bilinmeyen komut. Kullanim: SET <key> <value> | GET <key> | EXIT");
            }
        } catch (IOException e) {
            System.err.println("Iletisim hatasi: " + e.getMessage());
        }
    }

    private static void printResponse(Message response) {
        if ("OK".equals(response.status())) {
            if (response.value() != null) {
                System.out.println(response.value());
            } else {
                System.out.println("OK");
            }
        } else if ("ERR".equals(response.status())) {
            System.out.println("HATA: " + response.code());
        } else {
            System.out.println("Beklenmeyen cevap: " + response);
        }
    }
}