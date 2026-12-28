/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.limelight.binding.video;

/** Aggregates the existing measurement windows; missing intervals are not fabricated. */
final class StreamTelemetryAggregate {
    static final long REPORT_INTERVAL_MS = 15_000;
    private long firstStart, coveredMs, received, rendered, lost, total, decoderSum, hostSum, hostCount;
    private int count;
    private StreamTelemetryWindow last;
    private double worstLoss = -1, worstDecoder = -1, minRendered = -1;
    private long maxRtt = -1;
    private boolean invalidLoss, invalidDecoder, invalidHost, invalidReceived, invalidRendered;

    boolean add(StreamTelemetryWindow w) {
        long elapsed = w.endUptimeMs - w.startUptimeMs;
        if (elapsed <= 0 || (last != null && w.startUptimeMs < last.endUptimeMs)) return false;
        if (count == 0) firstStart = w.startUptimeMs;
        last = w;
        count++;
        coveredMs += elapsed;
        if (w.receivedFrames < 0) invalidReceived = true;
        else received += w.receivedFrames;
        if (w.renderedFrames < 0) invalidRendered = true;
        else rendered += w.renderedFrames;
        if (w.lostFrames < 0 || w.totalFrames < w.lostFrames) invalidLoss = true;
        else {
            lost += w.lostFrames;
            total += w.totalFrames;
        }
        if (w.decoderTimeSumMs < 0 || w.receivedFrames < 0) invalidDecoder = true;
        else decoderSum += w.decoderTimeSumMs;
        double wLoss = w.lostFramesPercent();
        if (!Double.isNaN(wLoss)) worstLoss = Math.max(worstLoss, wLoss);
        double wDecoder = w.averageDecoderMs();
        if (!Double.isNaN(wDecoder)) worstDecoder = Math.max(worstDecoder, wDecoder);
        double wRendered = w.renderedFps();
        if (!Double.isNaN(wRendered)) minRendered = minRendered < 0 ? wRendered : Math.min(minRendered, wRendered);
        maxRtt = Math.max(maxRtt, w.networkRttMs);
        if (w.hostProcessingSamples < 0 || w.hostProcessingSumTenthsMs < 0) invalidHost = true;
        else {
            hostCount += w.hostProcessingSamples;
            hostSum += w.hostProcessingSumTenthsMs;
        }
        return true;
    }

    boolean ready() { return count > 0 && last.endUptimeMs - firstStart >= REPORT_INTERVAL_MS; }
    boolean isEmpty() { return count == 0; }

    private static String num(double n) {
        return Double.isNaN(n) || Double.isInfinite(n) || n < 0 ? "null" : Double.toString(n);
    }
    private static double rate(long n, long duration) { return duration > 0 ? 1000.0 * n / duration : Double.NaN; }
    private static double div(long n, long d) { return d > 0 ? (double)n / d : Double.NaN; }

    String fields() {
        if (isEmpty()) throw new IllegalStateException("empty aggregation");
        long span = last.endUptimeMs - firstStart;
        return ",\"window_start_uptime_ms\":" + firstStart
                + ",\"window_end_uptime_ms\":" + last.endUptimeMs
                + ",\"covered_ms\":" + coveredMs
                + ",\"span_ms\":" + span
                + ",\"windows\":" + count
                + ",\"metrics\":{\"received_fps\":" + num(invalidReceived ? Double.NaN : rate(received, coveredMs))
                + ",\"rendered_fps\":" + num(invalidRendered ? Double.NaN : rate(rendered, coveredMs))
                + ",\"network_loss_pct\":" + num(invalidLoss || total == 0 ? Double.NaN : 100.0 * lost / total)
                + ",\"decoder_ms\":" + num(invalidDecoder ? Double.NaN : div(decoderSum, received))
                + ",\"host_processing_ms\":" + num(invalidHost || hostCount == 0 ? Double.NaN : hostSum / 10.0 / hostCount)
                + ",\"worst_window_loss_pct\":" + num(worstLoss)
                + ",\"worst_window_decoder_ms\":" + num(worstDecoder)
                + ",\"min_window_rendered_fps\":" + num(minRendered)
                + ",\"max_window_rtt_ms\":" + num(maxRtt)
                + ",\"rtt_ms\":" + num(last.networkRttMs)
                + ",\"rtt_variance_ms\":" + num(last.networkRttVariance)
                + ",\"width\":" + num(last.width > 0 ? last.width : Double.NaN)
                + ",\"height\":" + num(last.height > 0 ? last.height : Double.NaN)
                + ",\"video_format_code\":" + num(last.videoFormat > 0 ? last.videoFormat : Double.NaN)
                + ",\"configured_bitrate_kbps\":" + num(last.configuredBitrateKbps > 0 ? last.configuredBitrateKbps : Double.NaN) + "}";
    }
}
