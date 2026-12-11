package com.kvstore.distributed;

import com.kvstore.common.Message;
import com.kvstore.common.Ndjson;
import com.kvstore.common.NdjsonReader;
import com.kvstore.common.NodeAddress;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * Sends one request to another node and returns its answer (server-to-server traffic).
 * One short-lived connection per request: simple, and a restarted node is picked up again automatically.
 * Both connecting and waiting for the answer are limited by the timeout, so a dead node cannot block a client.
 */
public final class PeerClient {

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

            Ndjson.write(socket.getOutputStream(), request);

            String line = new NdjsonReader(socket.getInputStream(), maxLineBytes).readLine();
            if (line == null) {
                throw new IOException(target + " closed the connection without answering");
            }
            Message response = Ndjson.parse(line);
            if (response == null) {
                throw new IOException(target + " answered with JSON null");
            }
            return response;
        }
    }
}
