package com.kvstore.common;

import java.util.Map;
import java.util.Optional;

public interface KeyValueStore {
    Optional<String> get(String key);
    boolean set(String key, String value);
    int size();
    Map<String, String> getAll();
    void loadAll(Map<String, String> entries);
}