/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

/**
 * 机器指纹。用于把授权绑定到特定服务器，防止一份授权被复制到多台机器。
 * <p>
 * 采集顺序固定并排序，保证同一台机器多次计算结果一致（重启、换 IP 不影响）。
 * 刻意不采集硬盘序列号或容器内可能变化的标识，避免虚拟机迁移后授权失效。
 */
public final class MachineFingerprint {

    private static final String PREFIX = "sha256:";

    private MachineFingerprint() {
    }

    /** 返回形如 sha256:xxxxxxxx 的指纹；采集失败时返回 null。 */
    public static String compute() {
        try {
            List<String> parts = new ArrayList<>();

            String host = InetAddress.getLocalHost().getHostName();
            if (host != null && !host.isBlank()) {
                parts.add("host=" + host);
            }

            for (String mac : collectMacs()) {
                parts.add("mac=" + mac);
            }

            parts.add("os=" + System.getProperty("os.name", "") + "/" + System.getProperty("os.arch", ""));

            if (parts.size() <= 1) {
                // 只拿到 os 信息，区分度太低，视为采集失败
                return null;
            }

            Collections.sort(parts);
            String raw = String.join("|", parts);

            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));

            StringBuilder sb = new StringBuilder(PREFIX);
            for (int i = 0; i < 16; i++) {
                sb.append(String.format(Locale.ROOT, "%02x", hash[i]));
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /** 判断实际指纹与授权中绑定的指纹是否一致。绑定值为空表示不绑定。 */
    public static boolean matches(String binding, String actual) {
        if (binding == null || binding.isBlank()) {
            return true;
        }
        if (actual == null || actual.isBlank()) {
            // 授权要求绑定，但本机采集不到指纹 —— 宁可拒绝，也不能放行
            return false;
        }
        return binding.trim().equalsIgnoreCase(actual.trim());
    }

    private static List<String> collectMacs() {
        List<String> macs = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> nics = NetworkInterface.getNetworkInterfaces();
            if (nics == null) {
                return macs;
            }
            while (nics.hasMoreElements()) {
                NetworkInterface nic = nics.nextElement();
                if (nic.isLoopback() || nic.isVirtual()) {
                    continue;
                }
                byte[] mac = nic.getHardwareAddress();
                if (mac == null || mac.length != 6) {
                    continue;
                }
                StringBuilder sb = new StringBuilder();
                for (byte b : mac) {
                    sb.append(String.format(Locale.ROOT, "%02x", b));
                }
                String value = sb.toString();
                // 全 0 的 MAC 常见于容器环境，没有区分度
                if (!"000000000000".equals(value)) {
                    macs.add(value);
                }
            }
        } catch (Exception ignored) {
            // 采集不到就返回已有结果
        }
        return macs;
    }
}
