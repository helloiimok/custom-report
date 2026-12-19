/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.util.Arrays;
import java.util.List;

/**
 * 客户端 IP 解析器（等保加固 CR-2 / CR-8）。
 *
 * 背景：此前 Open API 直接信任客户端 X-Forwarded-For 头做 IP 白名单判定，
 * 攻击者可伪造 XFF 头绕过白名单（H2）。
 *
 * 设计：
 * 1. 仅当请求来源（remoteAddr）属于配置的可信反向代理（security.trusted-proxies）时，
 *    才采信 X-Forwarded-For；
 * 2. 转发链从右向左剥离可信代理，返回最近的非可信地址，左侧历史值无法覆盖真实来源；
 * 3. 无 X-Forwarded-For 时才使用 X-Real-IP，且地址必须是合法 IP 字面量；
 * 4. 白名单和可信代理同时支持精确 IP 与 CIDR 网段（CR-8）。
 */
@Component
public class ClientIpResolver {

    private final List<Cidr> trustedProxies;

    public ClientIpResolver(@Value("${security.trusted-proxies:127.0.0.1,::1}") String trustedProxies) {
        this.trustedProxies = Arrays.stream(trustedProxies.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .map(Cidr::parseConfigured)
            .toList();
    }

    /**
     * 解析真实客户端 IP。request 为 null 时返回 null（非 Web 上下文容错）。
     */
    public String resolve(HttpServletRequest request) {
        if (request == null) return null;
        String remote = request.getRemoteAddr();
        IpAddress remoteAddress = parseLiteral(remote);
        if (remoteAddress == null || !isTrustedProxy(remoteAddress)) {
            return remote;
        }

        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return resolveForwardedChain(xff, remoteAddress);
        }

        IpAddress realIp = parseLiteral(request.getHeader("X-Real-IP"));
        return realIp != null ? realIp.canonical() : remoteAddress.canonical();
    }

    private String resolveForwardedChain(String xff, IpAddress remoteAddress) {
        String[] hops = xff.split(",", -1);
        for (int i = hops.length - 1; i >= 0; i--) {
            IpAddress hop = parseLiteral(hops[i]);
            if (hop == null) {
                // Malformed chains fail closed. Never fall back to a value further left.
                return remoteAddress.canonical();
            }
            if (!isTrustedProxy(hop)) {
                return hop.canonical();
            }
        }
        return remoteAddress.canonical();
    }

    private boolean isTrustedProxy(IpAddress ip) {
        for (Cidr trusted : trustedProxies) {
            if (trusted.matches(ip)) return true;
        }
        return false;
    }

    /**
     * 匹配 IP 白名单（支持精确 IP 与 CIDR 网段，如 10.0.0.0/8）。
     * IPv6 以 InetAddress 语义比较，兼容 "::1" 与 "0:0:0:0:0:0:0:1" 两种表示。
     */
    public static boolean ipInWhitelist(String ip, String whitelist) {
        if (ip == null || whitelist == null) return false;
        IpAddress address = parseLiteral(ip);
        if (address == null) return false;
        for (String s : whitelist.split(",")) {
            String t = s.trim();
            if (t.isEmpty()) continue;
            Cidr candidate = Cidr.tryParse(t);
            if (candidate != null && candidate.matches(address)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 只接受 IP 字面量，避免 InetAddress.getByName 对主机名发起 DNS 查询。
     */
    static IpAddress parseLiteral(String value) {
        if (value == null) return null;
        String ip = value.trim();
        if (ip.isEmpty()) return null;
        if (ip.startsWith("[") && ip.endsWith("]")) {
            ip = ip.substring(1, ip.length() - 1);
        }
        if (ip.indexOf(':') >= 0) {
            if (ip.indexOf(':') == ip.lastIndexOf(':') || !ip.matches("[0-9A-Fa-f:.]+")) {
                return null;
            }
            return parseInetAddress(ip);
        }
        String[] parts = ip.split("\\.", -1);
        if (parts.length != 4) return null;
        byte[] bytes = new byte[4];
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            if (part.isEmpty() || part.length() > 3 || !part.chars().allMatch(Character::isDigit)) {
                return null;
            }
            int octet = Integer.parseInt(part);
            if (octet > 255) return null;
            bytes[i] = (byte) octet;
        }
        try {
            return new IpAddress(InetAddress.getByAddress(bytes));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static IpAddress parseInetAddress(String value) {
        try {
            return new IpAddress(InetAddress.getByName(value));
        } catch (Exception ignored) {
            return null;
        }
    }

    record IpAddress(InetAddress address) {
        String canonical() {
            return address.getHostAddress();
        }
    }

    private record Cidr(IpAddress network, int prefixLength) {
        static Cidr parseConfigured(String value) {
            Cidr parsed = tryParse(value);
            if (parsed == null) {
                throw new IllegalArgumentException("Invalid trusted proxy address or CIDR: " + value);
            }
            return parsed;
        }

        static Cidr tryParse(String value) {
            if (value == null || value.isBlank()) return null;
            String[] parts = value.trim().split("/", -1);
            if (parts.length > 2) return null;
            IpAddress network = parseLiteral(parts[0]);
            if (network == null) return null;
            int maxPrefix = network.address().getAddress().length * 8;
            int prefixLength = maxPrefix;
            if (parts.length == 2) {
                try {
                    prefixLength = Integer.parseInt(parts[1]);
                } catch (NumberFormatException ignored) {
                    return null;
                }
                if (prefixLength < 0 || prefixLength > maxPrefix) return null;
            }
            return new Cidr(network, prefixLength);
        }

        boolean matches(IpAddress candidate) {
            byte[] networkBytes = network.address().getAddress();
            byte[] candidateBytes = candidate.address().getAddress();
            if (networkBytes.length != candidateBytes.length) return false;
            int remaining = prefixLength;
            for (int i = 0; i < networkBytes.length && remaining > 0; i++) {
                int bits = Math.min(remaining, 8);
                int mask = (0xFF << (8 - bits)) & 0xFF;
                if ((networkBytes[i] & mask) != (candidateBytes[i] & mask)) return false;
                remaining -= bits;
            }
            return true;
        }
    }
}
