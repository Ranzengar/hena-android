/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.limelight.binding.video;

/**
 * Immutable snapshot of an existing, non-overlapping renderer statistics window.
 * All timestamps are device monotonic milliseconds, not wall-clock timestamps.
 * This is an in-process model, not an external network protocol.
 */
public final class StreamTelemetryWindow {
    public final long startUptimeMs, endUptimeMs;
    public final int width, height, videoFormat, configuredBitrateKbps;
    public final int totalFrames, receivedFrames, renderedFrames, lostFrames, lossEvents;
    public final long decoderTimeSumMs, clientTimeSumMs;
    public final int minHostProcessingTenthsMs, maxHostProcessingTenthsMs;
    public final long hostProcessingSumTenthsMs;
    public final int hostProcessingSamples;
    public final long networkRttMs, networkRttVariance;

    StreamTelemetryWindow(long startUptimeMs, long endUptimeMs, int width, int height,
                          int videoFormat, int configuredBitrateKbps,
                          int totalFrames, int receivedFrames, int renderedFrames,
                          int lostFrames, int lossEvents, long decoderTimeSumMs,
                          long clientTimeSumMs, int minHostProcessingTenthsMs,
                          int maxHostProcessingTenthsMs, long hostProcessingSumTenthsMs,
                          int hostProcessingSamples, long packedRtt) {
        this.startUptimeMs = startUptimeMs;
        this.endUptimeMs = endUptimeMs;
        this.width = width;
        this.height = height;
        this.videoFormat = videoFormat;
        this.configuredBitrateKbps = configuredBitrateKbps;
        this.totalFrames = totalFrames;
        this.receivedFrames = receivedFrames;
        this.renderedFrames = renderedFrames;
        this.lostFrames = lostFrames;
        this.lossEvents = lossEvents;
        this.decoderTimeSumMs = decoderTimeSumMs;
        this.clientTimeSumMs = clientTimeSumMs;
        this.minHostProcessingTenthsMs = minHostProcessingTenthsMs;
        this.maxHostProcessingTenthsMs = maxHostProcessingTenthsMs;
        this.hostProcessingSumTenthsMs = hostProcessingSumTenthsMs;
        this.hostProcessingSamples = hostProcessingSamples;
        // The native API explicitly returns -1 when the values are unavailable.
        this.networkRttMs = packedRtt == -1L ? -1L : packedRtt >>> 32;
        this.networkRttVariance = packedRtt == -1L ? -1L : packedRtt & 0xFFFFFFFFL;
    }

    /** NaN means unavailable, never zero by substitution. */
    public double receivedFps() {
        long elapsed = endUptimeMs - startUptimeMs;
        return elapsed > 0 && receivedFrames >= 0 ? 1000.0 * receivedFrames / elapsed : Double.NaN;
    }

    public double renderedFps() {
        long elapsed = endUptimeMs - startUptimeMs;
        return elapsed > 0 && renderedFrames >= 0 ? 1000.0 * renderedFrames / elapsed : Double.NaN;
    }

    public double lostFramesPercent() {
        return totalFrames > 0 && lostFrames >= 0 && lostFrames <= totalFrames
                ? 100.0 * lostFrames / totalFrames : Double.NaN;
    }

    public double averageDecoderMs() {
        return receivedFrames > 0 && decoderTimeSumMs >= 0
                ? (double) decoderTimeSumMs / receivedFrames : Double.NaN;
    }

    public double averageHostProcessingMs() {
        return hostProcessingSamples > 0 && hostProcessingSumTenthsMs >= 0
                ? hostProcessingSumTenthsMs / 10.0 / hostProcessingSamples : Double.NaN;
    }
}
