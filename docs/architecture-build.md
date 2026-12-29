# Architecture Reference — Build Architecture, Security Measures

Part of the [architecture reference](architecture.md).

## 11. Build Architecture

### 11.1 Build Variants

| Variant | Minify | Shrink Resources | ProGuard |
|---------|--------|-------------------|----------|
| debug | No | No | No |
| release | Yes | Yes | optimize.txt + custom rules |

### 11.2 ABI Support

| ABI | Device Type | Builds |
|-----|-------------|--------|
| arm64-v8a | Modern phones (Pixel, Samsung, OnePlus) | debug, release |
| armeabi-v7a | Older 32-bit ARM devices | debug, release |
| x86_64 | Emulators (Intel/AMD) | debug |

### 11.3 CI/CD

GitHub Actions (`ci.yml`):
- Trigger: push to main, PRs
- Runner: Ubuntu latest, JDK 17 (Temurin)
- Steps: Gradle wrapper validation → cache → debug build → release build → unit tests → lint
- Caches: Gradle, OpenCV SDK (SHA256 verified)

GitHub Actions (`release.yml`):
- Trigger: push to main that changes the app
- Job `build`: next version → Gradle wrapper validation → OpenCV SDK (SHA256 verified) → unit tests → release build, unsigned. No secret, no cache
- Job `publish`: sign → check the certificate → publish `TraceGlass.apk`. Holds the key, runs nothing of the project
- See the [Development Guide](development-guide-release.md#release)

## 12. Security Measures

| Measure | Location |
|---------|----------|
| Cleartext HTTP blocked | `network_security_config.xml` |
| One host trusted, `api.github.com` (update check); no other certificate is accepted | `network_security_config.xml` |
| Permissions: the app asks for `CAMERA` and `INTERNET` only. `NetworkUseTest` reads this source file, not the built app, where a library could add its own | `AndroidManifest.xml` |
| Stack protector | CMake: `-fstack-protector-strong` |
| FORTIFY_SOURCE | CMake: `-D_FORTIFY_SOURCE=2` |
| RELRO + NOW | CMake: `-Wl,-z,relro -Wl,-z,now` |
| ProGuard/R8 | Release builds: minification + shrinking |
| JNI class keep | `proguard-rules.pro` in core:cv |
| No backup | `android:allowBackup="false"` |
| Buffer validation | JNI: capacity check before Mat construction |
