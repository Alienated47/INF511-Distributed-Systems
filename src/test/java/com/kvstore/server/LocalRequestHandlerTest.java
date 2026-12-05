package com.kvstore.server;

import com.kvstore.common.ErrorCode;
import com.kvstore.common.KeyMode;
import com.kvstore.common.Message;
import com.kvstore.common.Validator;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LocalRequestHandlerTest {

    private final LocalRequestHandler handler =
            new LocalRequestHandler(new InMemoryKeyValueStore(2), new Validator(16, KeyMode.MAX, 4080));

    private static Message request(String op, String key, String value) {
        return new Message(op, key, value, null, null, null);
    }

    @Test
    void setThenGet() {
        assertEquals("OK", handler.handle(Message.setRequest("sehir", "Istanbul")).status());
        Message response = handler.handle(Message.getRequest("sehir"));
        assertEquals("OK", response.status());
        assertEquals("Istanbul", response.value());
    }

    @Test
    void getOfMissingKeyIsNotFound() {
        Message response = handler.handle(Message.getRequest("nope"));
        assertEquals("ERR", response.status());
        assertEquals(ErrorCode.NOT_FOUND, response.code());
    }

    @Test
    void getValidatesTheKeyToo() {
        assertEquals(ErrorCode.KEY_EMPTY, handler.handle(Message.getRequest("")).code());
        assertEquals(ErrorCode.KEY_TOO_LONG, handler.handle(Message.getRequest("a".repeat(17))).code());
    }

    @Test
    void setValidation() {
        assertEquals(ErrorCode.KEY_TOO_LONG, handler.handle(Message.setRequest("a".repeat(17), "v")).code());
        assertEquals(ErrorCode.VALUE_TOO_LONG, handler.handle(Message.setRequest("k", "x".repeat(4081))).code());
        assertEquals(ErrorCode.BAD_REQUEST, handler.handle(request("SET", "k", null)).code());
    }

    @Test
    void unknownOrMissingOpIsBadRequest() {
        assertEquals(ErrorCode.BAD_REQUEST, handler.handle(request("DELETE", "k", null)).code());
        assertEquals(ErrorCode.BAD_REQUEST, handler.handle(request(null, "k", null)).code());
        assertEquals(ErrorCode.BAD_REQUEST, handler.handle(request("get", "k", null)).code()); // case sensitive
    }

    @Test
    void storeFullRejectsNewKeysButAllowsOverwrite() {
        handler.handle(Message.setRequest("a", "1"));
        handler.handle(Message.setRequest("b", "2"));
        assertEquals(ErrorCode.STORE_FULL, handler.handle(Message.setRequest("c", "3")).code());
        assertEquals("OK", handler.handle(Message.setRequest("a", "new")).status());
    }

    @Test
    void replicateStoresLikeSet() {
        assertEquals("OK", handler.handle(request("REPLICATE", "r", "copy")).status());
        assertEquals("copy", handler.handle(Message.getRequest("r")).value());
    }
}
