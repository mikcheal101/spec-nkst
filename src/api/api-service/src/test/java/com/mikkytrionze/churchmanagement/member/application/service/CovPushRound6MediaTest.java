package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * T081 Round 6: pins the reachable magic-byte partial sides in
 * {@link MemberMediaService#sniffContentType} (lines 452/456/462).
 *
 * <p>Line 452 misses the second- and third-byte mismatch sides; line 456
 * misses the per-position mismatch sides for PNG bytes 1-7; line 462 misses
 * the per-position mismatch sides for WEBP bytes 1-3 and 8-11. Every shape
 * below is sized past the length guards so the exact missing side evaluates,
 * and none matches any family, so the result is {@code null} in each case.
 */
class CovPushRound6MediaTest {

    @Test
    void jpegSecondAndThirdByteMismatchesAreRejected() {
        byte[] secondBad = new byte[20];
        secondBad[0] = (byte) 0xFF;
        secondBad[1] = 0x00;
        secondBad[2] = (byte) 0xFF;
        assertNull(MemberMediaService.sniffContentType(secondBad), "jpeg byte 1");

        byte[] thirdBad = new byte[20];
        thirdBad[0] = (byte) 0xFF;
        thirdBad[1] = (byte) 0xD8;
        thirdBad[2] = 0x00;
        assertNull(MemberMediaService.sniffContentType(thirdBad), "jpeg byte 2");
    }

    @Test
    void pngEachSuccessiveByteMismatchIsRejected() {
        byte[] signature = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        for (int k = 1; k <= 7; k++) {
            byte[] shape = new byte[20];
            System.arraycopy(signature, 0, shape, 0, signature.length);
            shape[k] ^= (byte) 0xFF;
            assertNull(MemberMediaService.sniffContentType(shape), "png byte " + k);
        }
    }

    @Test
    void webpEachSuccessiveByteMismatchIsRejected() {
        for (int k : new int[]{1, 2, 3, 8, 9, 10, 11}) {
            byte[] shape = new byte[20];
            shape[0] = 0x52;
            shape[1] = 0x49;
            shape[2] = 0x46;
            shape[3] = 0x46;
            shape[8] = 0x57;
            shape[9] = 0x45;
            shape[10] = 0x42;
            shape[11] = 0x50;
            shape[k] ^= (byte) 0xFF;
            assertNull(MemberMediaService.sniffContentType(shape), "webp byte " + k);
        }
    }
}
