package com.kvstore.distributed;

/**
 * Decides which node owns a key: floorMod(key.hashCode(), N).
 * String.hashCode() is specified by the JLS, so every JVM (Mac, Windows, any machine) computes the same owner.
 * floorMod instead of % because hashCode() can be negative.
 */
public final class Partitioner {

    private final int nodeCount;

    public Partitioner(int nodeCount) {
        if (nodeCount < 1) {
            throw new IllegalArgumentException("nodeCount must be at least 1, got " + nodeCount);
        }
        this.nodeCount = nodeCount;
    }

    /** @return the id (index in 'nodes') of the node responsible for the key. */
    public int ownerOf(String key) {
        return Math.floorMod(key.hashCode(), nodeCount);
    }

    public int nodeCount() {
        return nodeCount;
    }
}
