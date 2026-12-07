# KeyOs

**A personal Android keyboard built for speed, clarity and intelligent writing.**

KeyOs is an Android keyboard project focused on a premium dark interface, practical text tools, and user-controlled intelligence.

## Current milestone

- [x] Android project foundation
- [x] Input Method Service (IME) registration
- [x] First functional keyboard layout
- [x] GitHub Actions debug APK workflow
- [ ] Clipboard manager with local persistence
- [ ] Text assistance (rewrite, correct, improve)
- [ ] Emoji, suggestions and personalization

## Build

Every push to `main` triggers an Android debug build. Download the APK from the **Actions** run artifacts.

## Install

1. Install the debug APK.
2. Open KeyOs and use **Enable KeyOs**.
3. In Android keyboard settings, enable KeyOs.
4. Select KeyOs as the current keyboard.

## Project principles

- Android-first; Termux-friendly development workflow.
- User control and transparent permissions.
- Local-first storage for personal data.
- AI features are modular and must not block basic typing.

## Technology

- Kotlin
- Android SDK
- Android InputMethodService
- Gradle / Android Gradle Plugin
- GitHub Actions
