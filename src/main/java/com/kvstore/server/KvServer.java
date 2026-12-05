package com.kvstore.server;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kvstore.common.ErrorCode;
import com.kvstore.common.Message;
import com.kvstore.common.NdjsonReader;

import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * TCP server: one virtual thread per client connection, NDJSON framing (one JSON message per line).
 * Every request line gets exactly one response line. A bad line gets BAD_REQUEST and the connection stays open,
 * except for an oversized line, where the connection is closed because framing is lost.
 */
public final class KvServer implements AutoCloseable {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final String bindAddress;
    private final int port;
    private final RequestHandler handler;
    private final int maxLineBytes;

    private final Set<Socket> clients = ConcurrentHashMap.newKeySet();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final AtomicBoolean stopped = new AtomicBoolean(false);
    private volatile ServerSocket serverSocket;

    public KvServer(String bindAddress, int port, RequestHandler handler, int maxLineBytes) {
        this.bindAddress = bindAddress;
        this.port = port;
        this.handler = handler;
        this.maxLineBytes = maxLineBytes;
    }

    /** Binds the port (0 = pick a free one). Throws if the port is taken. */
    public void start() throws IOException {
        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        ss.bind(new InetSocketAddress(bindAddress, port), 128);
        serverSocket = ss;
    }

    public int getLocalPort() {
        return serverSocket.getLocalPort();
    }

    /** Accept loop. Blocks until stop() is called. */
    public void serve() {
        ServerSocket ss = serverSocket;
        if (ss == null) {
            throw new IllegalStateException("start() must be called first");
        }
        while (!stopped.get()) {
            Socket socket;
            try {
                socket = ss.accept();
            } catch (IOException e) {
                if (stopped.get() || ss.isClosed()) {
                    break;
                }
                System.err.println("[server] accept failed: " + e);
                try {
                    Thread.sleep(50);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
                continue;
            }
            clients.add(socket);
            try {
                executor.execute(() -> handleClient(socket));
            } catch (RejectedExecutionException e) {
                clients.remove(socket);
                closeQuietly(socket);
                break;
            }
        }
    }

    /** Stops accepting, closes all client connections and waits briefly for running requests. Idempotent. */
    public void stop() {
        if (!stopped.compareAndSet(false, true)) {
            return;
        }
        closeQuietly(serverSocket);
        for (Socket socket : clients) {
            closeQuietly(socket);
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(3, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        stop();
    }

    private void handleClient(Socket socket) {
        try (socket;
             NdjsonReader in = new NdjsonReader(socket.getInputStream(), maxLineBytes)) {
            socket.setTcpNoDelay(true);
            OutputStream out = socket.getOutputStream();
            while (true) {
                String line;
                try {
                    line = in.readLine();
                } catch (NdjsonReader.LineTooLongException e) {
                    write(out, Message.error(ErrorCode.BAD_REQUEST));
                    break;
                }
                if (line == null) {
                    break; // client closed the connection
                }
                write(out, process(line));
            }
        } catch (IOException e) {
            // client disconnected or the server is shutting down: nothing to do
        } finally {
            clients.remove(socket);
        }
    }

    private Message process(String line) {
        Message request;
        try {
            request = MAPPER.readValue(line, Message.class);
        } catch (JsonProcessingException e) {
            return Message.error(ErrorCode.BAD_REQUEST);
        }
        if (request == null) { // the line was the JSON literal "null"
            return Message.error(ErrorCode.BAD_REQUEST);
        }
        try {
            Message response = handler.handle(request);
            return response != null ? response : Message.error(ErrorCode.INTERNAL_ERROR);
        } catch (RuntimeException e) {
            System.err.println("[server] unexpected error while handling a request:");
            e.printStackTrace();
            return Message.error(ErrorCode.INTERNAL_ERROR);
        }
    }

    private static void write(OutputStream out, Message message) throws IOException {
        byte[] json = MAPPER.writeValueAsString(message).getBytes(StandardCharsets.UTF_8);
        byte[] frame = new byte[json.length + 1]; // one write call, '\n' only (never "\r\n")
        System.arraycopy(json, 0, frame, 0, json.length);
        frame[json.length] = '\n';
        out.write(frame);
        out.flush();
    }

    private static void closeQuietly(Closeable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (IOException ignored) {
            // nothing sensible to do
        }
    }
}
