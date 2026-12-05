package com.kvstore.common;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Reads NDJSON lines (UTF-8) from a stream with a hard length cap, unlike BufferedReader.readLine().
 * A trailing '\r' is removed, so both "\n" and "\r\n" work. Person B can reuse this for node-to-node traffic.
 */
public final class NdjsonReader implements Closeable {

    /** The line exceeded the allowed length. The stream position is undefined afterwards: close the connection. */
    public static final class LineTooLongException extends IOException {
        public LineTooLongException(int limit) {
            super("Line longer than " + limit + " bytes");
        }
    }

    private final InputStream in;
    private final int maxLineBytes;
    private final byte[] buffer = new byte[8192];
    private final ByteArrayOutputStream line = new ByteArrayOutputStream();
    private int pos = 0;
    private int limit = 0;

    public NdjsonReader(InputStream in, int maxLineBytes) {
        this.in = in;
        this.maxLineBytes = maxLineBytes;
    }

    /** @return the next line without terminator, or null at end of stream. */
    public String readLine() throws IOException {
        line.reset();
        while (true) {
            if (pos >= limit) {
                int n = in.read(buffer);
                if (n < 0) {
                    pos = 0;
                    limit = 0;
                    return line.size() == 0 ? null : decode(); // last line without '\n'
                }
                pos = 0;
                limit = n;
            }
            int start = pos;
            while (pos < limit && buffer[pos] != '\n') {
                pos++;
            }
            int chunk = pos - start;
            if (line.size() + chunk > maxLineBytes) {
                throw new LineTooLongException(maxLineBytes);
            }
            line.write(buffer, start, chunk);
            if (pos < limit) {
                pos++; // consume '\n'
                return decode();
            }
        }
    }

    private String decode() {
        byte[] bytes = line.toByteArray();
        int len = bytes.length;
        if (len > 0 && bytes[len - 1] == '\r') {
            len--;
        }
        return new String(bytes, 0, len, StandardCharsets.UTF_8);
    }

    @Override
    public void close() throws IOException {
        in.close();
    }
}
