package com.kvstore.common;

/** Error codes of the agreed protocol contract. Everyone uses these constants instead of raw strings. */
public final class ErrorCode {
    private ErrorCode() {}

    public static final String BAD_REQUEST = "BAD_REQUEST";
    public static final String KEY_EMPTY = "KEY_EMPTY";
    public static final String KEY_TOO_LONG = "KEY_TOO_LONG";
    public static final String KEY_WRONG_LENGTH = "KEY_WRONG_LENGTH";
    public static final String VALUE_TOO_LONG = "VALUE_TOO_LONG";
    public static final String STORE_FULL = "STORE_FULL";
    public static final String NOT_FOUND = "NOT_FOUND";
    public static final String NODE_UNAVAILABLE = "NODE_UNAVAILABLE";

    /** NOT part of the agreed contract: unexpected exception inside the server. Needs the team's approval. */
    public static final String INTERNAL_ERROR = "INTERNAL_ERROR";
}
