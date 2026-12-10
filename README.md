# OpenCode Android Studio ZIP Project Maker

A free-first Android app that turns plain-language app ideas into complete Android Studio
project ZIP files, powered by an [OpenCode](https://opencode.ai) server and its free AI
coding models — with automatic free-model fallback and honest build reporting.

- **Package:** `com.sikoro.opencodeprojectmaker`
- **Stack:** Kotlin + Jetpack Compose, MVVM, minSdk 26 (Android 8.0), targetSdk 35
- **Networking:** OkHttp against the OpenCode Server HTTP API
- **Storage:** Room + DataStore, secrets encrypted with Android Keystore (AES/GCM)
- **Export:** Java ZIP utilities with CRC integrity verification
- **CI:** GitHub Actions builds the app and runs unit tests on every push

## Features

### AI app generation
- Accepts simple, advanced, and extremely complex app descriptions
- Generates native Kotlin + Jetpack Compose projects (Gradle Kotlin DSL)
- Multi-stage engine: analyze → plan → tasks → structure → code batches → validate → repair → export
- Interrupted generations resume from the last completed stage; tasks are tracked individually
- Generates README documentation and build instructions

### OpenCode integration
- Discovers providers and models dynamically from `/config/providers` — **no hardcoded model list**
- Free models detected from provider cost metadata (zero-cost or explicitly free)
- Preferred model selection with automatic fallback order
- One OpenCode session per project, preserved across resumes
- Current provider/model shown during generation

### Automatic free-model fallback
When a model fails, the engine classifies the error and reacts:
- **Rate limit (429/overload):** 60 s cooldown, switch to next free model
- **Timeout / server error:** 30 s cooldown, switch
- **Model unavailable:** disabled, switch
- **Provider auth failure:** the whole provider is disabled and generation stops with a clear
  message — a rejected API key is never retried and availability is never faked
- **All models down:** the project is preserved and can be resumed later

### Error prevention (honest reporting)
Validation before export: required Android Studio files, Gradle configuration, manifest,
Kotlin syntax sanity, package consistency, resource checks, duplicate-file detection and
path-traversal protection. Detected errors are fed back to the model for up to 4 repair
rounds. If errors remain, the app says so — never a fake success state. The Export screen
reports what was actually verified (structure + ZIP CRC integrity) and explicitly states
that an on-device Gradle build did not run; upload the ZIP to AndroidForge or a GitHub
Actions Android builder for a real APK build.

### AndroidForge-compatible export
Every exported ZIP contains `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`,
`gradlew`, Gradle wrapper files, `app/build.gradle.kts`, `AndroidManifest.xml`, Kotlin
sources, resources, launcher icons and a README — ready for AndroidForge or any other
Android Gradle build system.

## Screens
- **Home** — app idea input, recent projects, OpenCode connection status
- **Free Models** — providers, free models, health, cooldowns, fallback order, refresh
- **Project Workspace** — file explorer, source viewer, AI editing, plan, tasks, results
- **Generation Progress** — current task/model, completed/failed tasks, fallback activity, build status, cancel + resume
- **Export** — project ZIP download/share, project name, package ID, size, build evidence

## Free operation
The app requires no subscription, billing, or AI credits. It uses the free models your
OpenCode server exposes and switches between them automatically. If every free model is
unavailable, the project is preserved for later resume.

## Testing generated apps (this repo as test harness)

Every app the project maker generates can be build-tested in this repository's
**Generated App Test** workflow:

1. Commit the generated project ZIP to `apps/` (e.g. `apps/my-app.zip`) and push —
   the workflow triggers automatically. Alternatively run the workflow manually
   and pass a direct `zip_url` to the ZIP.
2. The workflow verifies the required Android Studio files, then runs a real
   cloud build: `assembleDebug` + `testDebugUnitTest` with Gradle 8.9 / JDK 17.
3. Artifacts: `generated-app-apk` (the built APK) and `generated-app-build-logs`
   (test results and reports). The run summary states pass/fail with build
   evidence — failures are real failures, never faked.

`apps/sample-generated-app.zip` is a committed fixture that keeps this pipeline
self-tested.

## Building this repository
```bash
./gradlew assembleDebug        # APK at app/build/outputs/apk/debug/
./gradlew testDebugUnitTest    # unit tests
```
CI runs both on every push; artifacts are uploaded from the Actions run.

## Using the app
1. Start an OpenCode server (`opencode serve`) and enter its URL on the Home screen.
   **HTTPS is required** for production/LAN servers; cleartext HTTP is permitted only for
   emulator/loopback dev hosts (`http://10.0.2.2:4096`, `localhost`) via
   `res/xml/network_security_config.xml` — network security is not weakened globally.
2. Optionally store an API key — it is encrypted with the Android Keystore.
3. Tap **Test connection** — this checks reachability, latency, and OpenCode API
   compatibility (`/config/providers`), with clear errors for unreachable servers,
   blocked HTTP, authentication failures and timeouts.
4. Review Free Models, pick a preferred model.
5. Describe your app and tap **Generate Android Studio Project**.
6. Watch progress, resume if interrupted, then share the exported ZIP.
