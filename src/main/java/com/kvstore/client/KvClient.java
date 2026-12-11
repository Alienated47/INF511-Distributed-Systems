package com.kvstore.client;

import com.kvstore.common.Message;
import com.kvstore.common.Ndjson;
import com.kvstore.common.NdjsonReader;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

public class KvClient implements AutoCloseable {

    // does not wait forever if the server is down
    private static final int CONNECT_TIMEOUT_MS = 5000;
    // largest possible response: a 4080-character value with JSON escaping stays well below this
    private static final int MAX_RESPONSE_BYTES = 65536;

    private final String host;
    private final int port;

    private Socket socket;
    private NdjsonReader reader;
    private OutputStream out;

    public KvClient(String host, int port) {
        this.host = host;
        this.port = port;
    }

    public void connect() throws IOException {
        this.socket = new Socket();
        this.socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
        this.reader = new NdjsonReader(socket.getInputStream(), MAX_RESPONSE_BYTES);
        this.out = socket.getOutputStream();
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

        Ndjson.write(out, request);

        // read the server's one-line JSON response
        String responseLine = reader.readLine();
        if (responseLine == null) {
            throw new IOException("The server closed the connection.");
        }

        return Ndjson.parse(responseLine);
    }

    @Override
    public void close() throws IOException {
        if (socket != null && !socket.isClosed()) {
            socket.close();
        }
    }
}
