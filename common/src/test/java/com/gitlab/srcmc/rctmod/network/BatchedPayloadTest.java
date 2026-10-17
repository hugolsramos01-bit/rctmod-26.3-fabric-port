package com.gitlab.srcmc.rctmod.network;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class BatchedPayloadTest {
    @Test
    void splitsAndReassemblesInOrder() {
        byte[] source = new byte[700_000];
        for(int i = 0; i < source.length; i++) source[i] = (byte)(i * 31);

        var payloads = BatchedPayload.create("test").payloads(source);

        assertArrayEquals(source, BatchedPayload.combine(payloads));
    }

    @Test
    void rejectsMissingOrReorderedBatches() {
        var payloads = BatchedPayload.create("test").payloads(new byte[300_000]);

        assertThrows(IllegalArgumentException.class, () -> BatchedPayload.combine(new BatchedPayload.Payload[] { payloads[0] }));
        assertThrows(IllegalArgumentException.class, () -> BatchedPayload.combine(new BatchedPayload.Payload[] { payloads[1], payloads[0] }));
    }
}
