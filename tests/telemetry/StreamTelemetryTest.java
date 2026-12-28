/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.limelight.binding.video;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.nio.file.*;
import java.util.List;

public final class StreamTelemetryTest {
    private static int passed;

    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
        passed++;
    }

    private static StreamTelemetryWindow sample(long start, long end, int total, int received,
                                                 int rendered, int lost, long rtt, int hostCount) {
        return new StreamTelemetryWindow(start, end, 3840, 2160, 1, 100000,
                total, received, rendered, lost, lost > 0 ? 1 : 0,
                120, 180, 10, 30, 60, hostCount, rtt);
    }

    public static void main(String[] args) throws Exception {
        StreamTelemetryWindow s = sample(1000, 2000, 60, 58, 57, 2,
                (6L << 32) | 2L, 3);
        check(s.receivedFps() == 58.0 && s.renderedFps() == 57.0, "observed fps");
        check(Math.abs(s.lostFramesPercent() - 3.3333333333) < 1E-8, "network frame loss");
        check(Math.abs(s.averageDecoderMs() - 120.0/58) < 1E-8, "decode average");
        check(s.averageHostProcessingMs() == 2.0, "host processing tenths of ms");
        check(s.networkRttMs == 6L && s.networkRttVariance == 2L, "rtt unpack");
        check(s.width == 3840 && s.height == 2160 && s.configuredBitrateKbps == 100000, "stream metadata");
        StreamTelemetryWindow empty = sample(0,0,0,0,0,0,-1L,0);
        check(Double.isNaN(empty.receivedFps()) && Double.isNaN(empty.renderedFps()), "invalid duration");
        check(Double.isNaN(empty.lostFramesPercent()) && Double.isNaN(empty.averageDecoderMs())
                && Double.isNaN(empty.averageHostProcessingMs()), "missing samples");
        check(empty.networkRttMs == -1L && empty.networkRttVariance == -1L, "unavailable native rtt");
        check(Double.isNaN(sample(0,1000,1,1,1,2,-1L,0).lostFramesPercent()), "invalid counters");

        StreamTelemetryMailbox mailbox = new StreamTelemetryMailbox();
        mailbox.offer(empty);
        mailbox.offer(s);
        check(mailbox.awaitNext() == s, "latest wins");
        check(mailbox.overwrittenWindows() == 1, "overwrites counted");

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            CountDownLatch waiting = new CountDownLatch(1);
            Future<StreamTelemetryWindow> blocked = executor.submit(() -> {
                waiting.countDown();
                return mailbox.awaitNext();
            });
            check(waiting.await(1, TimeUnit.SECONDS), "consumer started");
            check(!blocked.isDone(), "no stale permit");
            mailbox.offer(empty);
            check(blocked.get(2, TimeUnit.SECONDS) == empty, "event wakes consumer");

            StreamTelemetryMailbox burst = new StreamTelemetryMailbox();
            AtomicInteger seen = new AtomicInteger();
            Future<?> drain = executor.submit(() -> {
                long last = -1;
                try {
                    while (true) {
                        StreamTelemetryWindow next = burst.awaitNext();
                        if (next == null || next.startUptimeMs <= last) throw new AssertionError("order");
                        last = next.startUptimeMs;
                        seen.incrementAndGet();
                        if (last == 50_000) return;
                    }
                } catch (InterruptedException e) {
                    throw new AssertionError(e);
                }
            });
            for(int i=1;i<=50_000;i++) {
                burst.offer(sample(i,i+1000,60,60,60,0,-1L,0));
            }
            drain.get(5, TimeUnit.SECONDS);
            check(seen.get() + burst.overwrittenWindows() == 50_000L, "bounded accounting under burst");

            CountDownLatch entered = new CountDownLatch(1);
            CountDownLatch interrupted = new CountDownLatch(1);
            Future<?> interruptedWaiter = executor.submit(() -> {
                entered.countDown();
                try { burst.awaitNext(); }
                catch (InterruptedException expected) { interrupted.countDown(); }
            });
            check(entered.await(1, TimeUnit.SECONDS), "idle consumer entered");
            interruptedWaiter.cancel(true);
            check(interrupted.await(2, TimeUnit.SECONDS), "interrupt unblocks idle consumer");
        } finally {
            executor.shutdownNow();
        }
        StreamTelemetryAggregate a = new StreamTelemetryAggregate();
        for (int i = 0; i < 15; i++) {
            check(a.add(sample(1000L + i * 1000, 2000L + i * 1000, 60, 58, 57, 2, (6L << 32) | 2L, 3)), "accepted window");
            check(a.ready() == (i == 14), "15-second cadence");
        }
        check(a.fields().contains("\"covered_ms\":15000"), "covered interval");
        check(a.fields().contains("\"received_fps\":58.0"), "weighted rate");
        check(a.fields().contains("\"rtt_ms\":6.0") && a.fields().contains("\"max_window_rtt_ms\":6.0"), "RTT and peak");
        check(!a.add(sample(1000, 2000, 60, 60, 60, 0, -1, 0)), "overlap rejected");
        StreamTelemetryAggregate gap = new StreamTelemetryAggregate();
        gap.add(sample(0, 1000, 60, 60, 60, 0, -1, 0));
        gap.add(sample(15000, 16000, 60, 60, 60, 0, -1, 0));
        check(gap.ready() && gap.fields().contains("\"covered_ms\":2000") && gap.fields().contains("\"span_ms\":16000"), "explicit gaps");
        check(gap.fields().contains("\"rtt_ms\":null") && gap.fields().contains("\"host_processing_ms\":null"), "unavailable metrics null");
        String secret = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        check(StreamTelemetryEndpoint.valid(""), "local-only");
        check(StreamTelemetryEndpoint.valid("http://192.168.1.1:8123/api/webhook/" + secret), "private IPv4 URL");
        check(StreamTelemetryEndpoint.valid("https://172.16.0.2/api/webhook/" + secret), "TLS private endpoint");
        for (String invalid : new String[] {
                "http://8.8.8.8/api/webhook/", "http://127.0.0.1/api/webhook/",
                "https://example.com/api/webhook/", "http://192.168.001.1/api/webhook/",
                "http://user@192.168.1.1/api/webhook/", "http://192.168.1.1:99999/api/webhook/",
                "file://192.168.1.1/api/webhook/", "http://192.168.1.1/other/"}) {
            check(!StreamTelemetryEndpoint.valid(invalid + secret), "reject unsafe endpoint");
        }
        check(!StreamTelemetryEndpoint.valid("http://10.1.2.3/api/webhook/" + secret + "?token=x"), "reject queries");
        check(!StreamTelemetryEndpoint.valid("http://10.1.2.3/api/webhook/short"), "require high-entropy secret length");
        StreamTelemetryMailbox closing = new StreamTelemetryMailbox();
        closing.offer(s); closing.close();
        check(closing.awaitNext() == s && closing.awaitNext() == null, "closure drains and wakes");
        closing.offer(empty);
        check(closing.overwrittenWindows() == 0, "offers after close ignored");
        Path root = Files.createTempDirectory("hena-telemetry-test");
        try {
            StreamTelemetryReporter reporter = new StreamTelemetryReporter(root.toFile(), "");
            reporter.mailbox().offer(s);
            reporter.close();
            Path dir = root.resolve("stream-telemetry");
            List<String> lines = List.of();
            for (int i = 0; i < 100; i++) {
                if (Files.exists(dir)) {
                    try (var stream = Files.list(dir)) {
                        var first = stream.findFirst();
                        if (first.isPresent()) lines = Files.readAllLines(first.get());
                    }
                    if (lines.size() >= 3 && lines.get(lines.size()-1).contains("\"event\":\"end\"")) break;
                }
                Thread.sleep(20); // Test-only wait; not production code.
            }
            check(lines.size() == 3, "start, partial, end persisted");
            check(lines.get(0).contains("\"event\":\"start\"") && lines.get(1).contains("\"event\":\"partial\"")
                    && lines.get(2).contains("\"event\":\"end\""), "lifecycle ordering");
            check(lines.stream().allMatch(line -> line.contains("\"schema\":\"game-stream.telemetry.v1\"") && !line.contains("webhook")), "sanitized schema");
        } finally {
            try (var stream = Files.walk(root)) {
                for (Path f : stream.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(f);
            }
        }
        System.out.println("PASS: " + passed + " assertions, including 50,000-window producer/consumer stress");
    }
}
