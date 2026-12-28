/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.limelight.binding.video;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;

/**
 * Session-owned background consumer. Uses the decoder's existing measurement windows.
 * Recording and networking never execute on the decoding, rendering, or UI thread.
 */
public final class StreamTelemetryReporter implements AutoCloseable {
    private static final long MAX_SESSION_BYTES = 512 * 1024;
    private final StreamTelemetryMailbox mailbox = new StreamTelemetryMailbox();
    private final File directory;
    private final String endpoint;
    private final String sessionId = UUID.randomUUID().toString();
    private long sequence, writtenBytes, failedPushes, rejectedWindows;
    private FileOutputStream output;

    public StreamTelemetryReporter(File privateNoBackupDir, String configuredEndpoint) {
        directory = new File(privateNoBackupDir, "stream-telemetry");
        endpoint = StreamTelemetryEndpoint.valid(configuredEndpoint) ? configuredEndpoint : "";
        Thread worker = new Thread(this::run, "StreamTelemetry");
        worker.setDaemon(true);
        worker.start();
    }

    public StreamTelemetryMailbox mailbox() { return mailbox; }
    @Override public void close() { mailbox.close(); }

    private void openRecording() {
        try {
            if (!directory.isDirectory() && !directory.mkdirs()) return;
            File[] files = directory.listFiles((dir, name) -> name.matches("session-[0-9a-f-]{36}\\.ndjson"));
            if (files != null) {
                Arrays.sort(files, (left, right) -> Long.compare(right.lastModified(), left.lastModified()));
                // Keep two previous sessions and the new session. No unbounded log.
                for (int i = 0; i < files.length; i++) {
                    if (i >= 2 && !files[i].delete()) return;
                }
            }
            output = new FileOutputStream(new File(directory, "session-" + sessionId + ".ndjson"));
        } catch (IOException | RuntimeException ignored) {
            // File errors cannot affect streaming.
        }
    }

    private void emit(String event, String fields, boolean push) {
        String json = "{\"schema\":\"game-stream.telemetry.v1\",\"source\":\"hena-android\",\"event\":\"" + event
                + "\",\"session_id\":\"" + sessionId + "\",\"sequence\":" + (++sequence)
                + ",\"observed_at_ms\":" + System.currentTimeMillis()
                + ",\"overwritten_windows\":" + mailbox.overwrittenWindows()
                + ",\"rejected_windows\":" + rejectedWindows
                + ",\"failed_pushes\":" + failedPushes + fields + "}";
        byte[] bytes = (json + "\n").getBytes(StandardCharsets.UTF_8);
        if (output != null && writtenBytes + bytes.length <= MAX_SESSION_BYTES) {
            try {
                output.write(bytes);
                writtenBytes += bytes.length;
            } catch (IOException | RuntimeException ignored) {
                closeRecording();
            }
        }
        if (push && !endpoint.isEmpty() && !StreamTelemetryEndpoint.post(endpoint, json)) failedPushes++;
    }

    private void closeRecording() {
        if (output != null) {
            try { output.close(); } catch (IOException ignored) {}
            output = null;
        }
    }

    private void run() {
        boolean started = false;
        StreamTelemetryAggregate aggregate = new StreamTelemetryAggregate();
        try {
            StreamTelemetryWindow w;
            while ((w = mailbox.awaitNext()) != null) {
                if (!aggregate.add(w)) {
                    rejectedWindows++;
                    continue;
                }
                if (!started) {
                    started = true;
                    openRecording();
                    emit("start", "", true);
                }
                if (aggregate.ready()) {
                    emit("sample", aggregate.fields(), true);
                    aggregate = new StreamTelemetryAggregate();
                }
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException ignored) {
            // Diagnostics must never terminate the game or leak the endpoint.
        } finally {
            if (started) {
                // A short final window is retained locally, not pushed as an extra sample.
                if (!aggregate.isEmpty()) emit("partial", aggregate.fields(), false);
                emit("end", "", true);
            }
            closeRecording();
        }
    }
}
