package com.gitlab.srcmc.rctmod.network.utils;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class FileDataCodecTest {
    @Test
    void roundTripsUtf8NameAndBinaryData() {
        var source = new FileData("trainer-card/équipe.svg", new byte[] { 0, 1, -1, 42 });
        var decoded = FileData.decode(source.encode());
        assertEquals(source.filename(), decoded.filename());
        assertArrayEquals(source.data(), decoded.data());
    }

    @Test
    void rejectsUnsupportedVersionTruncationAndTrailingBytes() {
        var encoded = new FileData("card.png", new byte[] { 1, 2, 3 }).encode();
        encoded[3] = 2;
        assertThrows(IllegalArgumentException.class, () -> FileData.decode(encoded));

        var valid = new FileData("card.png", new byte[] { 1, 2, 3 }).encode();
        assertThrows(IllegalArgumentException.class, () -> FileData.decode(java.util.Arrays.copyOf(valid, valid.length - 1)));
        assertThrows(IllegalArgumentException.class, () -> FileData.decode(java.util.Arrays.copyOf(valid, valid.length + 1)));
    }
}
