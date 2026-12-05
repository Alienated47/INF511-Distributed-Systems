package com.kvstore.common;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record Message(
    String op,
    String key,
    String value,
    Boolean fwd,
    String status,
    String code
) {
    public static Message setRequest(String key, String value) {
        return new Message("SET", key, value, null, null, null);
    }

    public static Message getRequest(String key) {
        return new Message("GET", key, null, null, null, null);
    }

    public static Message ok() {
        return new Message(null, null, null, null, "OK", null);
    }

    public static Message ok(String value) {
        return new Message(null, null, value, null, "OK", null);
    }

    public static Message error(String code) {
        return new Message(null, null, null, null, "ERR", code);
    }
}