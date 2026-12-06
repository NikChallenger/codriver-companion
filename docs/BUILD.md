# Build CoDriver Companion

Use JDK 21 and the Android SDK with platform 37 installed. Set `ANDROID_HOME` to the SDK directory. The Gradle wrapper uses Gradle 9.6.0 and verifies its distribution checksum. From the project root:

```sh
./gradlew :app:assembleDebug
```

On Windows use `gradlew.bat :app:assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. With the SDK and Gradle cache already populated, add `--offline` for an offline build.

Debug builds use application ID `dev.codriver.companion`. If you are switching from a build with a different application ID, Android installs it separately and you need to pair it again. For an in-place test upgrade, sign both builds with the same debug key and install with `adb install -r`. Debug APKs built on separate GitHub-hosted runners can use different debug keys. The production application ID, signing, and release configuration are separate publication decisions.

## Draft APK release

When the owner merges a `release/<version>` pull request into public `main`, **Prepare APK release** builds and verifies the debug APK from the merged revision. It tags that revision as `v<version>` and creates a draft GitHub Release with the APK and the description from `docs/releases/<version>.md`. The owner reviews and publishes the draft.

## Verify protocol v2

Before releasing an APK, run the CoDriver compatibility tests on physical devices with Android 14 and Android 17. Verify pairing, reset, authenticated readiness, browser callback, cancellation, and a second attempt without re-pairing. The APK advertises Android API 34 as its minimum.

If your checkout includes the protocol fixtures in `tests/`, run the standalone Java checks from the project root using JDK 21 and a shell with `mktemp`.

```sh
classes=$(mktemp -d)
sources=app/src/main/java/dev/codriver/companion
javac -d "$classes" "$sources/ProtocolV2.java" "$sources/HpkeP256.java" "$sources/LoopbackHttp.java" \
  tests/ProtocolSelfTest.java tests/HpkeSelfTest.java
java -cp "$classes" dev.codriver.companion.ProtocolSelfTest tests/protocol-v2.properties
java -cp "$classes" dev.codriver.companion.HpkeSelfTest
```

The fixtures contain synthetic values. Keep the protocol fixture synchronized with the CoDriver consumer fixture when updating the protocol.
