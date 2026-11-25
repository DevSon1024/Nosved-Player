# Contributing to Nosved Player

Thank you for your interest in contributing to **Nosved Player**!

## Code of Conduct

This project adheres to the [Code of Conduct](CODE_OF_CONDUCT.md). By participating, you are expected to uphold this code.

## Getting Started

### Prerequisites

- **Android Studio** (Ladybug or newer recommended)
- **JDK 17** or newer
- **Android SDK** matching the project's `compileSdk` in `app/build.gradle.kts`

### Building Locally

1. Fork and clone the repository:
   ```bash
   git clone https://github.com/DevSon1024/Nosved-Player.git
   cd Nosved-Player
   ```
2. Build the debug APK:
   ```bash
   ./gradlew :app:assembleDebug
   ```
3. Run unit tests:
   ```bash
   ./gradlew :app:testDebugUnitTest
   ```

## Coding Guidelines

- **Language:** Kotlin only.
- **UI:** Jetpack Compose with Material Design 3 (`androidx.compose.material3.*`).
- **Concurrency:** Use Kotlin Coroutines and `StateFlow`/`SharedFlow`. Keep file I/O and MediaStore operations off the Main thread (`Dispatchers.IO`).
- **Safety:** Avoid `!!` not-null assertions; handle edge cases and errors gracefully.

## Submitting a Pull Request

1. Create a feature or fix branch from `main`:
   ```bash
   git checkout -b fix/your-issue-name
   ```
2. Make focused, well-tested changes.
3. Verify the build and unit tests pass (`./gradlew :app:testDebugUnitTest :app:assembleDebug`).
4. Open a Pull Request using the PR template and clearly describe what changed and why.
