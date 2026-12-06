package com.kvstore.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kvstore.common.Message;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public class KvClient implements AutoCloseable {

    private final String host;
    private final int port;
    private final ObjectMapper mapper = new ObjectMapper();

    private Socket socket;
    private BufferedReader reader;
    private BufferedWriter writer;

    public KvClient(String host, int port) {
        this.host = host;
        this.port = port;
    }

    public void connect() throws IOException {
        this.socket = new Socket();
        // 5 second connect timeout (does not wait forever if the server is down)
        this.socket.connect(new InetSocketAddress(host, port), 5000);
        this.reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        this.writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
    }

    public Message set(String key, String value) throws IOException {
        return sendRequest(Message.setRequest(key, value));
    }

    public Message get(String key) throws IOException {
        return sendRequest(Message.getRequest(key));
    }

    private Message sendRequest(Message request) throws IOException {
        if (socket == null || socket.isClosed()) {
            throw new IOException("Not connected to the server.");
        }

        // NDJSON format: one line of JSON + \n
        String json = mapper.writeValueAsString(request);
        writer.write(json);
        writer.write("\n");
        writer.flush();

        // read the server's one-line JSON response
        String responseLine = reader.readLine();
        if (responseLine == null) {
            throw new IOException("The server closed the connection.");
        }

        return mapper.readValue(responseLine.trim(), Message.class);
    }

    @Override
    public void close() throws IOException {
        if (socket != null && !socket.isClosed()) {
            socket.close();
        }
    }
}