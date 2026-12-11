package com.kvstore.common;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.OutputStream;

/** Converts between Message and one NDJSON line. Used by the server, the client and node-to-node traffic. */
public final class Ndjson {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private Ndjson() {}

    /** Writes the message as one JSON line ending in '\n' (never "\r\n"), in a single write call. */
    public static void write(OutputStream out, Message message) throws IOException {
        byte[] json = MAPPER.writeValueAsBytes(message);
        byte[] frame = new byte[json.length + 1];
        System.arraycopy(json, 0, frame, 0, json.length);
        frame[json.length] = '\n';
        out.write(frame);
        out.flush();
    }

    /** @return the parsed message, or null if the line is the JSON literal "null". */
    public static Message parse(String line) throws JsonProcessingException {
        return MAPPER.readValue(line, Message.class);
    }
}
