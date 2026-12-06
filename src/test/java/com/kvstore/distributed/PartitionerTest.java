package com.kvstore.distributed;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PartitionerTest {

    @Test
    void ownerIsAlwaysAValidNodeId() {
        Partitioner partitioner = new Partitioner(3);
        for (int i = 0; i < 1000; i++) {
            int owner = partitioner.ownerOf("key" + i);
            assertTrue(owner >= 0 && owner < 3, "owner out of range: " + owner);
        }
    }

    @Test
    void negativeHashCodeStillMapsIntoRange() {
        String key = "polygenelubricants"; // hashCode() == Integer.MIN_VALUE
        assertEquals(Integer.MIN_VALUE, key.hashCode());
        assertEquals(Math.floorMod(Integer.MIN_VALUE, 3), new Partitioner(3).ownerOf(key));
    }

    @Test
    void sameKeyAlwaysSameOwner() {
        Partitioner a = new Partitioner(3);
        Partitioner b = new Partitioner(3);
        assertEquals(a.ownerOf("sehir"), b.ownerOf("sehir"));
    }

    @Test
    void keysAreSpreadOverAllNodes() {
        Partitioner partitioner = new Partitioner(3);
        int[] counts = new int[3];
        for (int i = 0; i < 300; i++) {
            counts[partitioner.ownerOf("key" + i)]++;
        }
        for (int count : counts) {
            assertTrue(count > 50, "uneven distribution: " + java.util.Arrays.toString(counts));
        }
    }

    @Test
    void singleNodeOwnsEverything() {
        assertEquals(0, new Partitioner(1).ownerOf("anything"));
    }

    @Test
    void rejectsZeroNodes() {
        assertThrows(IllegalArgumentException.class, () -> new Partitioner(0));
    }
}
