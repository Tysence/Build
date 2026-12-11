# Build

A calm, 100% offline screen-time app for Android (Kotlin, Jetpack Compose, Material 3) where using your phone less slowly grows a detailed isometric voxel island.

## Principles

- **100% Offline**: No `INTERNET` permission, no Firebase, no cloud sync, no accounts, no analytics, no ads, and `android:allowBackup="false"`.
- **On-Device Persistence**: Daily screen-time history and excluded apps live locally in **Room**; preferences, economy balances, and profile settings live in **Jetpack DataStore**.
- **Never Shaming**: Heavy screen days never erase progress—your island simply turns cloudy, rests, and brightens again tomorrow.

## Features

- **Screen Time & Essential Exclusions**: Event-based `UsageStatsManager` tracking, configurable daily goal (default 3h), and launchable-app exclusions via `<queries>` `MAIN`/`LAUNCHER` (never `QUERY_ALL_PACKAGES`).
- **20×20 Isometric Voxel Diorama**: Pure Compose Canvas voxel engine built from layered ASCII prefabs across 10 fixed-order stages, cached to an `ImageBitmap` with live day/night lighting, sun/cloud/drizzle weather, growth pop-in animations, and subtle wildlife.
- **Streaks & Activity Grid**: Current and best streaks, Vacation Mode, GitHub-style Week/Month/Year activity grid, navigable Month Calendar, Day Detail sheets, and celebratory confetti.
- **Design Styles**: Express (default dark-green with scalloped cookie badges and floating pill navigation), Classic, and Minimal—each with bundled offline static fonts, light/dark/OLED themes, custom accents, and English & Spanish localization.
- **Local Data Control**: Offline JSON export, import, and full reset via Android's Storage Access Framework, plus zero-permission system Photo Picker for your local profile avatar.
