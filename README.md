# Baseline

[![Build & Release](https://github.com/wcg90/baseline/actions/workflows/build-apk.yml/badge.svg)](https://github.com/wcg90/baseline/actions/workflows/build-apk.yml)
[![Latest Release](https://img.shields.io/github/v/release/wcg90/baseline?label=release)](https://github.com/wcg90/baseline/releases/latest)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

Offline-first Android health synthesis and recovery dashboard built with Kotlin, Jetpack Compose, and Material 3.

## Features
- Synthesizes sleep, HRV, resting heart rate, workouts, weight, blood pressure, nutrition, SpO₂, respiratory rate, and alcohol intake from **Health Connect** (read-only).
- Single-source selection and overlapping workout interval merging prevent cross-app duplication and blending.
- Daily recovery & strain scores, rolling baselines, trends, morning briefs, and expandable home-screen widget.
- Portable JSON backup and restore, including source preferences.
- Built-in **Feedback & Support** in Settings with sanitized local crash logs (stack traces only—never exception messages or personal data).

## Privacy
- **100% offline** — no accounts, no analytics, no ad SDKs, and no `INTERNET` permission.
- Privacy Policy: https://wcg90.github.io/privacy/baseline.html

## Downloads & Releases
Signed APK and AAB builds are published via GitHub Actions on the [Releases](https://github.com/wcg90/baseline/releases) page.

## Feedback & Support
- Bug reports & feature requests: [GitHub Issues](https://github.com/wcg90/baseline/issues/new/choose)
- Email: `gentry.will+apps@gmail.com`

## Building & Testing
```bash
./gradlew testDebugUnitTest
```

## License
Licensed under the [GNU General Public License v3.0](LICENSE).
