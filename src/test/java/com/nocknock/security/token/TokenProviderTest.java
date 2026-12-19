package com.nocknock.security.token;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TokenProviderTest {

    private final TokenProvider tokenProvider = new TokenProvider();

    @Test
    void createsUrlSafeTokenFrom32Bytes() {
        String token = tokenProvider.createToken();

        assertEquals(43, token.length());
        assertTrue(token.matches("[A-Za-z0-9_-]+"));
        assertEquals(
                32,
                Base64.getUrlDecoder().decode(token).length
        );
    }

    @Test
    void createsExpectedSha256Hash() {
        String hash = tokenProvider.createTokenHash("abc");

        assertEquals(
                "ba7816bf8f01cfea414140de5dae2223"
                        + "b00361a396177a9cb410ff61f20015ad",
                hash
        );
    }
}