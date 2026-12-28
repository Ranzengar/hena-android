/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.limelight.binding.video;

import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/** Latest-window-only, single producer/consumer mailbox. No I/O or waiting on the decoder. */
public final class StreamTelemetryMailbox {
    private final AtomicReference<StreamTelemetryWindow> latest = new AtomicReference<>();
    private final AtomicLong overwrittenWindows = new AtomicLong();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final Semaphore available = new Semaphore(0);

    void offer(StreamTelemetryWindow window) {
        if (closed.get()) return;
        if (latest.getAndSet(window) == null) {
            available.release();
        } else {
            overwrittenWindows.incrementAndGet();
        }
    }

    /** Returns null on closure after the last available window. */
    public StreamTelemetryWindow awaitNext() throws InterruptedException {
        for (;;) {
            available.acquire();
            StreamTelemetryWindow window = latest.getAndSet(null);
            if (window != null || closed.get()) return window;
        }
    }

    public void close() {
        if (closed.compareAndSet(false, true)) available.release();
    }

    public long overwrittenWindows() {
        return overwrittenWindows.get();
    }
}
