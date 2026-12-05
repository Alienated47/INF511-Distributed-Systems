package com.kvstore.common;

import java.util.Optional;

/**
 * All key and value checks live here. "Length" means characters (Unicode code points), not UTF-8 bytes,
 * because the assignment speaks of characters.
 * Decisions: an empty value is allowed; a null value is a BAD_REQUEST.
 */
public final class Validator {

    private final int keyMaxLength;
    private final KeyMode keyMode;
    private final int valueMaxLength;

    public Validator(int keyMaxLength, KeyMode keyMode, int valueMaxLength) {
        this.keyMaxLength = keyMaxLength;
        this.keyMode = keyMode;
        this.valueMaxLength = valueMaxLength;
    }

    public static Validator from(Config config) {
        return new Validator(config.keyMaxLength(), config.keyMode(), config.valueMaxLength());
    }

    /** @return the error code, or empty if the key is fine. Used for GET and SET alike. */
    public Optional<String> validateKey(String key) {
        if (key == null || key.isEmpty()) {
            return Optional.of(ErrorCode.KEY_EMPTY);
        }
        int length = length(key);
        if (length > keyMaxLength) {
            return Optional.of(ErrorCode.KEY_TOO_LONG);
        }
        if (keyMode == KeyMode.EXACT && length != keyMaxLength) {
            return Optional.of(ErrorCode.KEY_WRONG_LENGTH);
        }
        return Optional.empty();
    }

    /** @return the error code, or empty if the value is fine. */
    public Optional<String> validateValue(String value) {
        if (value == null) {
            return Optional.of(ErrorCode.BAD_REQUEST);
        }
        if (length(value) > valueMaxLength) {
            return Optional.of(ErrorCode.VALUE_TOO_LONG);
        }
        return Optional.empty();
    }

    private static int length(String s) {
        return s.codePointCount(0, s.length());
    }
}
