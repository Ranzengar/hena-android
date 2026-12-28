# Stream diagnostics — pre-alpha 0.1

This is an experimental, opt-in Hëna Android feature. It is not a game FPS counter, an input-to-photon benchmark, a host CPU/GPU monitor, or an availability probe. It does not depend on the on-screen performance overlay.

## Design

The decoder already flips video-statistics windows approximately once per second as decoded units arrive. This patch publishes an immutable snapshot at that same boundary, only when enabled. No new timer, network polling, file I/O, user callback or blocking wait runs in the decoder. If both diagnostics and the overlay are enabled, share the existing native RTT estimate. A single-slot mailbox carries the newest unconsumed window to a session-owned worker. Contention may drop windows: cumulative overwrite/rejection counts and observed covered duration are reported, not silently imputed.

The worker uses raw frame totals and the duration covered by the accepted windows, not an unweighted mean of window FPS. The existing upstream counters are approximate (some are updated from different renderer threads); they are not independent instrumentation. One summary is emitted after at least 15 seconds of elapsed window span. As well as weighted aggregate metrics, worst available one-window loss, decode duration, RTT and lowest rendering FPS are retained so short spikes are not entirely hidden by averaging. A partially accumulated final window is recorded locally but not sent as an extra network sample.

No background timer or network traffic occurs while the app is idle. After first observed data, optional push sends one start, summaries at the above cadence and a best-effort end when the diagnostics session closes. Start/end describe the client diagnostics lifecycle, not an authoritative host start/stop. A crash, forced kill, disconnected cable or unavailable receiver can prevent delivery. A session with no observed window is not recorded as successful.

## Enable on the client

1. Install a separately signed, tested Hëna debug build alongside the official Moonlight app. Do not replace Moonlight or migrate pairing/configuration using unreviewed debug builds.
2. In Advanced settings enable **Record stream diagnostics (experimental)**. Leave the existing overlay setting unchanged.
3. By default, data remains in the Android app's private no-backup directory, `stream-telemetry/session-<random UUID>.ndjson`. A maximum of three recent session files are retained; each is capped at 512 KiB (long sessions can reach the limit). No external storage permission is added. Normal app settings don't provide a file-export screen yet. Debug developers can export files with Android's official debugging tools if authorized.
4. To stream summaries automatically to HA, optionally enter the local receiver webhook URL (see [example](../examples/home-assistant/README.md)). Each Shield should use a different secret webhook URL and receiver entity IDs.
5. Turn off diagnostics to stop further recording and reporting at the next stream. Clear app data or uninstall this isolated Hëna build to erase private session files and settings; this also clears pairing.

The webhook must be a canonical RFC1918 IPv4 literal, optional port, and `/api/webhook/<32–128 URL-safe characters>`. HTTPS uses normal Android certificate validation. HTTP is supported only for explicit private-IP configuration; it transmits both the webhook secret and metrics unencrypted on that LAN, so it should only be used on a trusted isolated network. No DNS, redirects, proxy, cloud destination, retries, or embedded credentials. The masked URL is stored in app-private preferences excluded by upstream backup rules; it is not an encrypted vault. There is no secret in code, logs, default settings, or sample config. Treat webhook URLs as passwords, and rotate a leaked one. Failed sends are counted; there is no queued retransmission. An unreliable receiver cannot backpressure the decoder, but device A/B benchmarking is required to quantify the worker's overhead.

## Versioned wire format

Content-Type: application/json. Source: `hena-android`. Schema: `game-stream.telemetry.v1`.

Every event has a random per-session UUID, increasing sequence, UTC epoch milliseconds of observation, cumulative overwritten/rejected window and failed-push counts. Session IDs are ephemeral, not device IDs. `start` and `end` omit metrics. Local-only `partial` records at the end of a stream explain an intentional sequence gap at the receiver. An end marker can be lost; the receiver must not assert continued streaming from a stale record.

A `sample` includes:

| Field | Meaning |
|---|---|
| window_start_uptime_ms, window_end_uptime_ms | Device monotonic milliseconds, not comparable across devices |
| covered_ms, span_ms, windows | Actual observed duration, elapsed span and window count |
| received_fps, rendered_fps | Frames received/rendered per covered second. Not engine FPS |
| network_loss_pct | Lost video frames / total frames, not packet loss |
| decoder_ms | Existing average per received video frame |
| host_processing_ms | Host processing time estimated from existing host timestamps; null when unsupported |
| rtt_ms, rtt_variance_ms | Latest native estimate, null when unavailable |
| worst_window_loss_pct, worst_window_decoder_ms, min_window_rendered_fps, max_window_rtt_ms | Extremes among the received approximately 1-second windows, not per-frame percentiles |
| width, height, video_format_code | Negotiated renderer metadata |
| configured_bitrate_kbps | Configuration, not measured throughput |

Unavailable or invalid calculations are JSON null. No game title, hostname, client IP, account, video, audio, input, raw logs, authentication token, or MAC address is emitted. Metrics are diagnostic estimates, not security monitoring.

## Test gates

- Pure Java test harness: synthetic aggregation, loss and missing values, 50k-item mailbox burst, closure, private endpoint rejection, recording lifecycle. Run the separate diagnostics CI step before Android build/lint.
- Android CI must build a non-root debug APK with lint and test reports before device installation.
- On actual Shield: stock Moonlight, Hëna with diagnostics off, then Hëna with diagnostics on (same 4K60 HDR content, codec, resolution, bitrate and network). Compare received/rendered FPS, dropped frames, decode timings, RTT, CPU/thermal state and stutter. Confirm no reports while idle and that local IP/report changes fail safely.
- Verify receiver with genuine device samples before any Gaming Center production migration. Keep existing production entities/polling intact.
- This is not a stable release. No claim of zero latency overhead or verified performance is made until the hardware test passes.
