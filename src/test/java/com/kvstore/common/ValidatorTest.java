package com.kvstore.common;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ValidatorTest {

    private final Validator max = new Validator(16, KeyMode.MAX, 4080);
    private final Validator exact = new Validator(16, KeyMode.EXACT, 4080);

    @Test
    void emptyOrNullKeyIsRejectedInBothModes() {
        assertEquals(Optional.of(ErrorCode.KEY_EMPTY), max.validateKey(""));
        assertEquals(Optional.of(ErrorCode.KEY_EMPTY), max.validateKey(null));
        assertEquals(Optional.of(ErrorCode.KEY_EMPTY), exact.validateKey(""));
    }

    @Test
    void maxModeAcceptsOneToSixteenCharacters() {
        assertEquals(Optional.empty(), max.validateKey("a"));
        assertEquals(Optional.empty(), max.validateKey("a".repeat(16)));
        assertEquals(Optional.of(ErrorCode.KEY_TOO_LONG), max.validateKey("a".repeat(17)));
    }

    @Test
    void exactModeNeedsExactlySixteenCharacters() {
        assertEquals(Optional.empty(), exact.validateKey("a".repeat(16)));
        assertEquals(Optional.of(ErrorCode.KEY_WRONG_LENGTH), exact.validateKey("a".repeat(15)));
        assertEquals(Optional.of(ErrorCode.KEY_TOO_LONG), exact.validateKey("a".repeat(17)));
    }

    @Test
    void valueLimitIsFourThousandAndEightyCharacters() {
        assertEquals(Optional.empty(), max.validateValue("x".repeat(4080)));
        assertEquals(Optional.of(ErrorCode.VALUE_TOO_LONG), max.validateValue("x".repeat(4081)));
    }

    @Test
    void emptyValueIsAllowedButNullIsNot() {
        assertEquals(Optional.empty(), max.validateValue(""));
        assertEquals(Optional.of(ErrorCode.BAD_REQUEST), max.validateValue(null));
    }

    @Test
    void lengthCountsCharactersNotBytesOrUtf16Units() {
        // 16 Turkish letters are 32 UTF-8 bytes but still 16 characters
        assertEquals(Optional.empty(), max.validateKey("şığ".repeat(5) + "ş"));
        // an emoji is 1 character (2 UTF-16 units, 4 UTF-8 bytes)
        assertEquals(Optional.empty(), max.validateValue("😀".repeat(4080)));
        assertEquals(Optional.of(ErrorCode.VALUE_TOO_LONG), max.validateValue("😀".repeat(4081)));
    }
}
