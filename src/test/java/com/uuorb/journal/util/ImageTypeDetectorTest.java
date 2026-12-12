package com.uuorb.journal.util;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ImageTypeDetectorTest {

    @Test
    void detectsAllSupportedImageSignatures() {
        assertEquals("image/jpeg", ImageTypeDetector.detectMimeType(
            new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00}
        ));
        assertEquals("image/png", ImageTypeDetector.detectMimeType(
            new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A}
        ));
        assertEquals("image/gif", ImageTypeDetector.detectMimeType(
            "GIF89a".getBytes(StandardCharsets.US_ASCII)
        ));

        byte[] webp = new byte[12];
        System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII), 0, webp, 0, 4);
        System.arraycopy("WEBP".getBytes(StandardCharsets.US_ASCII), 0, webp, 8, 4);
        assertEquals("image/webp", ImageTypeDetector.detectMimeType(webp));
    }

    @Test
    void rejectsUnknownOrTruncatedHeaders() {
        assertNull(ImageTypeDetector.detectMimeType("GIF89".getBytes(StandardCharsets.US_ASCII)));
        assertNull(ImageTypeDetector.detectMimeType("not-an-image".getBytes(StandardCharsets.US_ASCII)));
        assertNull(ImageTypeDetector.detectMimeType(null));
    }
}
