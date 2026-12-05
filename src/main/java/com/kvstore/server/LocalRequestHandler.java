package com.kvstore.server;

import com.kvstore.common.ErrorCode;
import com.kvstore.common.KeyValueStore;
import com.kvstore.common.Message;
import com.kvstore.common.Validator;

import java.util.Optional;

/**
 * Executes a request against the local store only: validation, GET, SET.
 * "REPLICATE" is treated like SET here (person B decides when to send it). The fwd flag is irrelevant locally.
 */
public final class LocalRequestHandler implements RequestHandler {

    private final KeyValueStore store;
    private final Validator validator;

    public LocalRequestHandler(KeyValueStore store, Validator validator) {
        this.store = store;
        this.validator = validator;
    }

    @Override
    public Message handle(Message request) {
        String op = request.op();
        if (op == null) {
            return Message.error(ErrorCode.BAD_REQUEST);
        }
        return switch (op) {
            case "GET" -> get(request);
            case "SET", "REPLICATE" -> set(request);
            default -> Message.error(ErrorCode.BAD_REQUEST);
        };
    }

    private Message get(Message request) {
        Optional<String> keyError = validator.validateKey(request.key());
        if (keyError.isPresent()) {
            return Message.error(keyError.get());
        }
        Optional<String> value = store.get(request.key());
        if (value.isEmpty()) {
            return Message.error(ErrorCode.NOT_FOUND);
        }
        return Message.ok(value.get());
    }

    private Message set(Message request) {
        Optional<String> keyError = validator.validateKey(request.key());
        if (keyError.isPresent()) {
            return Message.error(keyError.get());
        }
        Optional<String> valueError = validator.validateValue(request.value());
        if (valueError.isPresent()) {
            return Message.error(valueError.get());
        }
        if (!store.set(request.key(), request.value())) {
            return Message.error(ErrorCode.STORE_FULL);
        }
        return Message.ok();
    }
}
