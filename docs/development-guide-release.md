<!-- workline
reader: 4f8f8b032e09
-->
# Release

Part of the [Development Guide](development-guide.md).

Nobody pushes a tag: each push to `main` that changes the app publishes a [pre-release](https://github.com/JN0V/TraceGlass/releases) holding `TraceGlass.apk`. The app does not offer it yet.

To offer one, with all the changes before it, make the newest one the latest release, `vX.Y.Z` being its tag:

```bash
gh release edit vX.Y.Z --prerelease=false --latest
```

Its notes list only the changes since the test version before it: write them again from the last version offered.

- **What publishes**: `app/`, `core/`, `feature/` and the Gradle files, without the tests. Docs, `_bmad-output/`, `.workline/` and the workflows publish nothing. By hand: run the workflow **Release** on `main`.
- **Version**: one patch above the newest release, pre-releases included (`v1.0.99` gives `v1.1.0`), and `v1.0.0` when there is none. The version code is `major * 10000 + minor * 100 + patch`.
- **Job `build`**: runs the unit tests and builds the APK, unsigned. It reads no secret and no cache.
- **Job `publish`**: signs the APK, checks its certificate and publishes it. It runs nothing of the project.

The job `publish` runs in the GitHub environment `release`, open to the branch `main` only. It reads:

| Name | Kind | Value |
|------|------|-------|
| `TRACEGLASS_KEYSTORE_B64` | Repository secret | The keystore, in base64 |
| `TRACEGLASS_KEYSTORE_PASSWORD` | Repository secret | The keystore's password |
| `TRACEGLASS_KEY_ALIAS` | Repository secret | The key's name in the keystore |
| `TRACEGLASS_KEY_PASSWORD` | Repository secret | The key's password |
| `ANDROID_CERT_SHA256` | Variable of the environment | The certificate's SHA-256: 64 lower-case hex digits, no colons |

- **A secret is missing**: the run fails and publishes nothing.
- **`ANDROID_CERT_SHA256` is empty or is another certificate's**: the run also publishes nothing, and its error gives the SHA-256 of the certificate it signed with.
- **Setting the variable the first time**: take that value, check it against your keystore, then run the workflow by hand.
- **While the variable is empty**: the error also gives the first 16 digits of the keystore file's own SHA-256, which you can check without its password:

```bash
sha256sum release.jks                                                  # the file
keytool -exportcert -keystore release.jks -alias <alias> | sha256sum   # its certificate
```

Keep a copy of the keystore: a phone refuses an update signed with another key.

Never delete a published release nor its tag: the next version is counted from the newest one. To withdraw a bad one already offered, make a newer one the latest.

To build the release APK yourself (minified, shrunk, unsigned, for phones only):

```bash
./gradlew assembleRelease
# app/build/outputs/apk/release/app-release-unsigned.apk
```

The app offers its own updates: a release build whose version is `X.Y.Z` asks GitHub for the latest release and offers it when its tag, `vX.Y.Z`, is higher and it holds a file named `TraceGlass.apk`. A build without a release version (`0.1.0-dev`) and a debug build never ask, so this cannot be tried on them.

**ProGuard rules**:
- Koin DI classes kept (runtime name resolution)
- JNI-referenced classes kept (OpenCV data classes, `kotlin.Pair`)
- Coroutines volatile fields kept
