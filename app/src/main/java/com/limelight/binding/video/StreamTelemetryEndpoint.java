/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.limelight.binding.video;

import java.net.URI;
import java.net.URL;
import java.net.HttpURLConnection;
import java.io.OutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Explicitly configured private-LAN HA webhook. No redirects, retries, DNS, or external hosts. */
public final class StreamTelemetryEndpoint {
    private StreamTelemetryEndpoint() {}

    public static boolean valid(String value) {
        if (value == null || value.length() > 256) return false;
        if (value.isEmpty()) return true; // Local recording only.
        try {
            URI u = new URI(value);
            String scheme = u.getScheme();
            if (!"https".equals(scheme) && !"http".equals(scheme)) return false;
            if (u.getRawUserInfo() != null || u.getRawQuery() != null || u.getRawFragment() != null) return false;
            int port = u.getPort();
            if (port == 0 || port > 65535) return false;
            String h = u.getHost();
            if (h == null || !h.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) return false;
            String[] parts = h.split("\\.");
            int[] octets = new int[4];
            for (int i = 0; i < 4; i++) {
                octets[i] = Integer.parseInt(parts[i]);
                if (octets[i] > 255 || !parts[i].equals(Integer.toString(octets[i]))) return false;
            }
            boolean privateLan = octets[0] == 10
                    || (octets[0] == 172 && octets[1] >= 16 && octets[1] <= 31)
                    || (octets[0] == 192 && octets[1] == 168);
            return privateLan && u.getRawPath() != null
                    && u.getRawPath().matches("/api/webhook/[A-Za-z0-9_-]{32,128}");
        } catch (Exception e) {
            return false;
        }
    }

    static boolean post(String endpoint, String json) {
        if (endpoint.isEmpty() || !valid(endpoint)) return false;
        HttpURLConnection conn = null;
        try {
            // Private literal IPv4 only; default TLS validation remains enabled.
            conn = (HttpURLConnection) new URL(endpoint).openConnection(java.net.Proxy.NO_PROXY);
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(2000);
            conn.setReadTimeout(2000);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setDoOutput(true);
            byte[] data = json.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(data.length);
            try (OutputStream out = conn.getOutputStream()) { out.write(data); }
            int status = conn.getResponseCode();
            return status >= 200 && status < 300;
        } catch (IOException | RuntimeException ignored) {
            // Never log an exception that could contain a webhook secret.
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
