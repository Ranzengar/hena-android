<div align="center">
  <img src="branding/hena.svg" width="112" alt="Hëna logo"/>
  <h1>Hëna</h1>
  <p>Local-first game streaming, with visibility into every session.</p>
  <a href="https://github.com/Ranzengar/hena-android/actions/workflows/ci.yml"><img src="https://github.com/Ranzengar/hena-android/actions/workflows/ci.yml/badge.svg" alt="Hëna CI"/></a>
  <a href="LICENSE.txt"><img src="https://img.shields.io/badge/license-GPL--3.0-blue" alt="GPL-3.0"/></a>
</div>

**Hëna** (Albanian for *the moon*) is an independent, community-oriented fork of [Moonlight Android](https://github.com/moonlight-stream/moonlight-android). It targets Android and Android TV, including NVIDIA SHIELD. The [desktop edition](https://github.com/Ranzengar/hena) is based on Moonlight Qt. Its companion host project is [Dielli](https://github.com/Ranzengar/dielli) (Albanian for *the sun*).

## Status

Early development. The streaming engine is based on upstream Moonlight; the first milestone is an independently branded build and CI. Structured telemetry is in experimental development; it is not a released feature. No stable Hëna release is available yet.

## Experimental diagnostics (development)

The pre-alpha native telemetry implementation is described in [Stream diagnostics](docs/stream-telemetry.md). It is opt-in, independent of the overlay, and consumes existing renderer statistics without an additional polling timer. See the [optional Home Assistant receiver](examples/home-assistant/README.md). Hardware validation and release qualification are still required.

## Goals

- Preserve upstream streaming compatibility and performance.
- Export existing in-session statistics independently of the on-screen performance overlay.
- Make diagnostics local, opt-in and useful for self-hosted monitoring, without additional network polling.
- Record session lifecycle and distinguish network loss, decoding delays and rendering issues.
- Keep changes small, testable and suitable for upstream contributions.

No third-party telemetry collector or cloud service is required by design. Actual performance overhead must be measured before release.

## Build and test

```sh
git clone --recurse-submodules https://github.com/Ranzengar/hena-android.git
cd hena-android
./gradlew :app:assembleNonRootDebug :app:lintNonRootDebug :app:testNonRootDebugUnitTest
```

Install Android Studio or the Android command-line SDK, JDK 25, Android SDK 37 and the NDK version pinned in `app/build.gradle`. Set the SDK location via `ANDROID_HOME` or `local.properties`. Native prebuilt dependencies are downloaded and hash-verified by the upstream Gradle task. On Windows use `gradlew.bat`.

The [CI workflow](https://github.com/Ranzengar/hena-android/actions/workflows/ci.yml) builds and validates the non-root debug variant and retains an APK, checksums and test reports as development artifacts. Debug APKs are signed with an ephemeral runner-generated debug key, not a production key. Updates across different CI runs may require uninstalling the previous debug build; no app store is involved. The debug application ID is `io.github.ranzengar.hena.debug`; the planned release ID is `io.github.ranzengar.hena`. App data and pairing are separate from Moonlight.

## Contributing

Use [issues](https://github.com/Ranzengar/hena-android/issues) and pull requests in this fork. Reproduce problems on upstream where possible, remove sensitive data from logs and include build/device details. Keep telemetry opt-in, bounded and off the streaming critical path.

## Credits and license

Hëna is not affiliated with Moonlight, NVIDIA or Sunshine. Moonlight's authors include [Cameron Gutman](https://github.com/cgutman), [Diego Waxemberg](https://github.com/dwaxemberg), [Aaron Neyer](https://github.com/AaronNeyer) and [Andrew Hennessy](https://github.com/yetanothername), along with its many [contributors](https://github.com/moonlight-stream/moonlight-android/graphs/contributors). Thanks to Case Western Reserve University and MHacks for the original project.

Original source, history and notices are retained under the upstream [GPL-3.0 license](LICENSE.txt). See the [upstream README](https://github.com/moonlight-stream/moonlight-android/blob/master/README.md) for Moonlight downloads, community and original documentation. Hëna downloads, when released, will be published only under this repository.

