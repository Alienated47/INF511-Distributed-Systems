package com.kvstore.common;

/** A node address. Always host AND port, never just a port. (Owner: person B; minimal version so everything compiles.) */
public record NodeAddress(String host, int port) {

    public NodeAddress {
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("Node host must not be empty");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Node port out of range: " + port);
        }
    }

    /** Parses "host:port". */
    public static NodeAddress parse(String text) {
        int colon = text.lastIndexOf(':');
        if (colon <= 0 || colon == text.length() - 1) {
            throw new IllegalArgumentException("Node address must look like host:port, got '" + text + "'");
        }
        String host = text.substring(0, colon).trim();
        try {
            return new NodeAddress(host, Integer.parseInt(text.substring(colon + 1).trim()));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid port in node address '" + text + "'");
        }
    }

    @Override
    public String toString() {
        return host + ":" + port;
    }
}
