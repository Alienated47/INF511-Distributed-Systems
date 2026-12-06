package com.kvstore.client;

import com.kvstore.common.Message;

import java.io.IOException;
import java.util.Scanner;

public class ClientShell {

    public static void main(String[] args) {
        String host = "127.0.0.1";
        int port = 5000;

        // read --host and --port arguments
        for (int i = 0; i < args.length; i++) {
            if ("--host".equals(args[i]) && i + 1 < args.length) {
                host = args[++i];
            } else if ("--port".equals(args[i]) && i + 1 < args.length) {
                try {
                    port = Integer.parseInt(args[++i]);
                } catch (NumberFormatException e) {
                    System.err.println("Error: invalid port number: " + args[i]);
                    return;
                }
            }
        }

        System.out.println("Connecting to " + host + ":" + port + " ...");

        try (KvClient client = new KvClient(host, port);
             Scanner scanner = new Scanner(System.in)) {

            client.connect();
            System.out.println("Connected! Commands: SET <key> <value> | GET <key> | EXIT");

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
                    System.out.println("Exiting...");
                    break;
                }

                handleCommand(client, line);
            }

        } catch (IOException e) {
            System.err.println("Connection error: " + e.getMessage());
        }
    }

    private static void handleCommand(KvClient client, String line) {
        // split into at most 3 parts: [COMMAND, KEY, VALUE (may contain spaces)]
        String[] parts = line.split("\\s+", 3);
        String cmd = parts[0].toUpperCase();

        try {
            switch (cmd) {
                case "GET" -> {
                    if (parts.length < 2) {
                        System.out.println("Usage: GET <key>");
                        return;
                    }
                    Message response = client.get(parts[1]);
                    printResponse(response);
                }
                case "SET" -> {
                    if (parts.length < 3) {
                        System.out.println("Usage: SET <key> <value>");
                        return;
                    }
                    Message response = client.set(parts[1], parts[2]);
                    printResponse(response);
                }
                default -> System.out.println("Unknown command. Usage: SET <key> <value> | GET <key> | EXIT");
            }
        } catch (IOException e) {
            System.err.println("Communication error: " + e.getMessage());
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
            System.out.println("ERROR: " + response.code());
        } else {
            System.out.println("Unexpected response: " + response);
        }
    }
}