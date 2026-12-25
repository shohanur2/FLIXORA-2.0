# FLIXORA 2.0

A completely new Native Android streaming app. This repository is independent of the original FLIXORA project.

## Non-negotiable project requirements

- Build from scratch; do not copy the old FLIXORA app's code, UI, assets, or design.
- Native Android using Kotlin and Jetpack Compose; no Flutter.
- Initial APK target: 7–9 MB (ARM64 release APK). This is a target to measure, not a size guarantee.
- MovieBox, MovieLinkBD and HDHub4u direct sources power the streaming system.
- Additional compatible providers may be listed and selected by the user.
- Providers return stream information only; playback must happen in the app's own player.
- The app's own player is the only playback UI/engine surface exposed to users.
- Do not add UI elements, sections, features, or visual styling that the user has not specified.
- Do not modify or depend on the original FLIXORA repository.

## User-specified UI outline

### Home
- Top row: FLIXORA title and search bar.
- Categories: Movies, Anime, Web Series, Drama, TV Shows.
- Hero slider with Watch, Save, and Info actions.
- Content sections below the hero slider, populated with movies, web series, anime, and drama.
- Transparent bubble-style bottom navigation: Home, Browse, Schedule, Me.
- Selected navigation item grows with a wave-like animation.
- Smooth vertical scrolling and rounded/wave-like horizontal poster scrolling.

### Browse
- Movies, Anime, Web Series, Drama, TV Shows.
- Language categories including Hindi, Bangla, and English.

### Details
- Watch action, description, and recommended movies/web series.

### Player
- App-owned player.
- Content name, rating, type, release date, source/resource, quality, language, episode/season, and download controls as applicable.
- Recommended content below.
- Auto quality by default, with user-selectable quality.
- Fast playback startup and buffering minimization.

## Initial technical baseline

- Kotlin + Jetpack Compose
- Android Gradle Plugin 8.9.2
- Kotlin 2.1.20
- JDK 17
- ARM64 (arm64-v8a) and 32-bit ARM (armeabi-v7a) ABI support for Android phones
- Release minification and resource shrinking enabled

The initial screen is intentionally blank. UI implementation must follow the user's specification and any further visual instructions; no creative redesign is authorized.
