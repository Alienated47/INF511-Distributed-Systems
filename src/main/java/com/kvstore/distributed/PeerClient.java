package com.kvstore.distributed;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kvstore.common.Message;
import com.kvstore.common.NdjsonReader;
import com.kvstore.common.NodeAddress;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Sends one request to another node and returns its answer (server-to-server traffic).
 * One short-lived connection per request: simple, and a restarted node is picked up again automatically.
 * Both connecting and waiting for the answer are limited by the timeout, so a dead node cannot block a client.
 */
public final class PeerClient {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final int timeoutMs;
    private final int maxLineBytes;

    public PeerClient(int timeoutMs, int maxLineBytes) {
        this.timeoutMs = timeoutMs;
        this.maxLineBytes = maxLineBytes;
    }

    /** @throws IOException if the node is unreachable, too slow, or answers with something unreadable. */
    public Message send(NodeAddress target, Message request) throws IOException {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(target.host(), target.port()), timeoutMs);
            socket.setSoTimeout(timeoutMs);
            socket.setTcpNoDelay(true);

            byte[] json = MAPPER.writeValueAsString(request).getBytes(StandardCharsets.UTF_8);
            byte[] frame = new byte[json.length + 1];
            System.arraycopy(json, 0, frame, 0, json.length);
            frame[json.length] = '\n';
            OutputStream out = socket.getOutputStream();
            out.write(frame);
            out.flush();

            NdjsonReader in = new NdjsonReader(socket.getInputStream(), maxLineBytes);
            String line = in.readLine();
            if (line == null) {
                throw new IOException(target + " closed the connection without answering");
            }
            Message response = MAPPER.readValue(line, Message.class);
            if (response == null) {
                throw new IOException(target + " answered with JSON null");
            }
            return response;
        }
    }
}
