/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.web;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientIpResolverTest {

    private final ClientIpResolver resolver = new ClientIpResolver("127.0.0.1,::1,10.0.0.0/8");

    @Test
    void directClientCannotSpoofForwardedHeaders() {
        MockHttpServletRequest request = request("203.0.113.10");
        request.addHeader("X-Forwarded-For", "1.2.3.4");
        request.addHeader("X-Real-IP", "1.2.3.5");

        assertEquals("203.0.113.10", resolver.resolve(request));
    }

    @Test
    void trustedProxyUsesForwardedClient() {
        MockHttpServletRequest request = request("10.0.0.10");
        request.addHeader("X-Forwarded-For", "198.51.100.20");

        assertEquals("198.51.100.20", resolver.resolve(request));
    }

    @Test
    void trustedProxyChainIsResolvedFromRightToLeft() {
        MockHttpServletRequest request = request("10.0.0.10");
        request.addHeader("X-Forwarded-For", "198.51.100.20, 10.0.0.11");

        assertEquals("198.51.100.20", resolver.resolve(request));
    }

    @Test
    void forgedLeftHandValueCannotOverrideNearestClient() {
        MockHttpServletRequest request = request("10.0.0.10");
        request.addHeader("X-Forwarded-For", "1.2.3.4, 198.51.100.20");

        assertEquals("198.51.100.20", resolver.resolve(request));
    }

    @Test
    void malformedForwardedChainFallsBackToProxyAddress() {
        MockHttpServletRequest request = request("10.0.0.10");
        request.addHeader("X-Forwarded-For", "1.2.3.4, not-an-ip");

        assertEquals("10.0.0.10", resolver.resolve(request));
    }

    @Test
    void trustedProxyUsesRealIpOnlyWhenForwardedForIsAbsent() {
        MockHttpServletRequest request = request("10.0.0.10");
        request.addHeader("X-Real-IP", "198.51.100.30");

        assertEquals("198.51.100.30", resolver.resolve(request));
    }

    @Test
    void invalidRealIpFallsBackToProxyAddress() {
        MockHttpServletRequest request = request("10.0.0.10");
        request.addHeader("X-Real-IP", "client.example.com");

        assertEquals("10.0.0.10", resolver.resolve(request));
    }

    @Test
    void whitelistSupportsAddressFamiliesAndCidrBoundaries() {
        assertTrue(ClientIpResolver.ipInWhitelist("10.1.2.3", "10.0.0.0/8"));
        assertFalse(ClientIpResolver.ipInWhitelist("11.1.2.3", "10.0.0.0/8"));
        assertFalse(ClientIpResolver.ipInWhitelist("10.1.2.3", "10.0.0.0/33"));
        assertTrue(ClientIpResolver.ipInWhitelist("2001:db8::1", "2001:db8::/32"));
        assertTrue(ClientIpResolver.ipInWhitelist("::1", "0:0:0:0:0:0:0:1"));
        assertFalse(ClientIpResolver.ipInWhitelist("localhost", "127.0.0.1"));
    }

    @Test
    void invalidTrustedProxyConfigurationFailsFast() {
        assertThrows(IllegalArgumentException.class,
            () -> new ClientIpResolver("127.0.0.1,not-an-address"));
    }

    private MockHttpServletRequest request(String remoteAddress) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.setRemoteAddr(remoteAddress);
        return request;
    }
}
