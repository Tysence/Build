<div align="center">

![Build — Turn your time into progress.](README-assets/1796984188320.png)

# Build

**Turn your time into progress.**

An offline-first Android application for mindful screen-time tracking, deep focus sessions, daily planning, and an interactive 3D Mykonos island that grows alongside your habits.

![Platform](https://img.shields.io/badge/Platform-Android-2ED573?style=flat-square&logo=android&logoColor=000000)
![Language](https://img.shields.io/badge/Language-Kotlin-2ED573?style=flat-square&logo=kotlin&logoColor=000000)
![UI](https://img.shields.io/badge/UI-Jetpack%20Compose-181A18?style=flat-square&logo=jetpackcompose&logoColor=2ED573)
![Renderer](https://img.shields.io/badge/3D-OpenGL%20ES%203.0-181A18?style=flat-square)
![License](https://img.shields.io/badge/License-PolyForm%20Noncommercial%201.0.0-181A18?style=flat-square)

[About](#-about-build) •
[Key Features](#-key-features) •
[Showcase](#-application-showcase) •
[Mykonos Island](#-the-island-experience) •
[Privacy](#-privacy--offline-first-design) •
[Installation](#-download--installation) •
[Roadmap](#-roadmap) •
[License](#-license)

</div>

---

## About Build

Most digital wellbeing tools stop at restriction—telling you what you used too much without giving you a clear place to channel the time you reclaim.

**Build** pairs practical screen-time awareness and real-time app limits with a distraction-free Focus workspace, a lightweight daily planner, and a living 16×16 voxel island. Instead of relying on cloud accounts or external analytics servers, Build runs locally on your Android device, turning consistent daily habits and completed focus sessions into tangible visual progress.

---

## Key Features

### Screen-Time Tracking & App Guards
- **Hybrid Usage Pipeline:** Tracks daily screen time using Android's `UsageEvents` and `UsageStats` APIs with Digital Wellbeing reconciliation logic.
- **Custom Logical Days:** Set your day's reset hour to `12 AM`, `2 AM`, `4 AM`, or `6 AM`, configure daily goals, and exclude essential utility apps from totals.
- **Per-App Limits & Real-Time Shield:** Define per-app daily allowances or permanent blocks persisted locally, enforced in real time by an Accessibility-based guard service and shield screen.
- **Anti-Tamper Vacation Mode:** Pause strict streak pressure for a 1-day break using monotonic system uptime (`elapsedRealtime`) and boot-count validation designed to resist manual clock tampering.

### Focus Timer, Flowtime & Focus Lock
- **Flexible Session Modes:** Run structured countdown timers (up to 99h 59m) or open-ended **Flowtime** stopwatch sessions with session naming, rewards, and persistent history.
- **Focused Visual Atmosphere:** Choose from 4 focus timer styles and 4 immersive backgrounds designed to stay calm and readable.
- **Optional Focus Lock:** Keep distractions out of reach during active sessions with Accessibility app bouncing and biometric unlock-to-stop confirmation.

### Daily Planning & Notes
- **6-Week Calendar View:** Navigate your schedule with week-strip progress indicators and clear day-level summaries.
- **Daily To-Dos & Reflections:** Manage daily tasks, capture a **Thought of the Day**, and organize categorized notes with type filters and timestamps.

### Analytics & Activity Heatmaps
- **Completed-Day Streak Math:** Track current streaks, best streaks, and overall consistency using strict completed-day calculations.
- **Visual Trend Suites:** Inspect daily, weekly, monthly, and yearly screen-time curves, multi-month activity heatmaps, deltas, and dedicated Focus session analytics across both Express and Minimal layouts.

### Home-Screen Widgets & Offline Reminders
- **3 Jetpack Glance Widgets:** Pin customizable **Daily Progress**, **Focus Time**, and **Daily Progress Activity** widgets directly to your launcher with native picker previews and periodic background sync.
- **Offline Custom Reminders:** Schedule local time-based or screen-time-threshold notifications powered by `AlarmManager` and `WorkManager`—no push servers required.

### Adaptive Design & Localization
- **Three Distinct Design Styles:** Switch seamlessly between **Express**, **Classic**, and **Minimal** layouts with live animated transitions.
- **OLED-First Customization:** Includes 5 curated color themes, true OLED black mode, custom accent colors, a dynamic 16-color launcher icon, and an adaptive `NavigationRail` on screens `≥ 600dp`.
- **Instant Language Switching:** Switch between **English** and **Spanish** inside the app immediately without restarting the activity.

---

## Application Showcase

<div align="center">

![Build Application Showcase — Trend, Focus Lock, and Plan](README-assets/1796984198880.png)

*Left to right: **Trend** daily screen-time overview (Express style), active **Flowtime Focus Lock**, and the **Plan** 6-week calendar with daily to-dos. All statistics, dates, and entries shown are fictional demonstration data.*

</div>

<br />

<div align="center">

![Build Feature Showcase — Focus Timer, Widgets, Custom Reminders, and Statistics](README-assets/1796984209246.png)

*Core capabilities up close: Focus Timer & Flowtime dial, Jetpack Glance home-screen widgets, offline custom reminder scheduling, and multi-month activity heatmaps. Shown with fictional demonstration data.*

</div>

---

## The Island Experience

<div align="center">

![Build Island Showcase](README-assets/1796984717881.png)

*Build's interactive 16×16 voxel island rendered procedurally on-device with OpenGL ES 3.0. Progress values shown are fictional demonstration data.*

</div>

Your island is a quiet, visual reflection of the time you protect:

- **16×16 Interactive Grid & 6 Expansion Rings:** Start small and expand outward ring by ring as you stay under your daily limits and complete focus sessions.
- **25-Item Mykonos Catalog:** Place whitewashed Mediterranean structures, coastal pieces, and foliage with footprint validation, land/sea placement rules, item refunds, and progression levels.
- **Procedural 3D OpenGL ES 3.0 Renderer:** Renders procedural Kotlin voxel geometry on a persistent `GLSurfaceView` with dynamic shadows, animated water, instanced foliage, dynamic quality tiers, weather states, and time-of-day lighting.
- **Motion-Respectful Polish:** Subtle 2D Compose ambient effects (orbiting birds, dust, coins, and level-up cues) are delta-time driven, pause immediately when you leave the screen, and automatically respect Android's **Reduce Motion** preference.

---

## How Build Works

1. **Set Your Baseline** — Define your daily screen-time goal, choose your logical day start hour, and configure per-app limits or exclusions.
2. **Stay Present or Focus** — Track your screen-time trend throughout the day, organize tasks in **Plan**, or launch a **Timer / Flowtime** session with optional **Focus Lock**.
3. **Earn & Expand** — Staying within your boundaries and completing sessions rewards progress toward expanding and decorating your 16×16 **Mykonos Island**.
4. **Review Patterns** — Use **Statistics**, heatmaps, and home-screen widgets to understand long-term consistency without obsessive micromanagement.

---

## Technology Stack

| Layer | Technologies |
| :--- | :--- |
| **Language & UI** | Kotlin, Jetpack Compose, Material Design, Adaptive `NavigationRail` (`≥ 600dp`) |
| **3D & Graphics** | OpenGL ES 3.0 (`GLSurfaceView`), Kool 3D + procedural Kotlin voxel renderer, Compose Canvas |
| **Local Storage** | Android Room (SQLite), Jetpack DataStore, Local JSON Backup (Schema v4, MediaStore/SAF) |
| **Android Platform APIs** | `UsageStatsManager` (`UsageEvents` + `UsageStats`), `AccessibilityService`, `BiometricPrompt`, Android Keystore (`AES-256-GCM`) |
| **Background & Widgets** | Jetpack Glance (`RemoteViews` previews), `AlarmManager`, `WorkManager`, `BootReceiver` |

---

## Privacy & Offline-First Design

Build is architected to keep your habits, notes, and usage history on your device:

- **Local Persistence:** Screen-time rules, island state, focus logs, notes, and preferences are stored locally via Room and DataStore.
- **Offline Scheduling:** Custom reminders and widget refreshes operate locally through Android's `AlarmManager` and `WorkManager`.
- **Hardware-Backed App Lock:** Optional biometric or device-credential locking uses fail-closed Android Keystore `AES-256-GCM` encryption, a hard UI composition gate, and `FLAG_SECURE` window protection to block screenshots and recents previews when enabled.
- **Local JSON Backups:** Export and restore local backups with a pre-restore safety copy and 7-file rotating auto-backups via Android's Storage Access Framework / MediaStore.
  > **Current Backup Scope Note:** Schema v4 backups cover core tracking and island data, while `blocked_apps`, `focus_sessions`, `daily_thoughts`, `user_notes`, `custom_notifications`, and widget settings are not yet included in JSON exports.

---

## Download & Installation

> **Release Status:** Official release builds will be published under the repository's **Releases** section once physical-device verification is complete.

### Building from Source
1. Clone the repository:
   ```bash
   git clone <repository-url>
   cd <repository-folder>
   
2. Installation Guide

Since Build is distributed outside the Google Play Store, Android may display additional security warnings during installation.

1. Download the APK

- Open the "Build Releases" (YOUR_RELEASES_LINK) page.
- Download the latest APK.
- Open the downloaded file.

2. Allow Installation

- If prompted, allow your browser or file manager to install unknown apps.
- Return to the installer and tap Install.

3. Allow Restricted Settings (Required for certain features)

Android may restrict Accessibility access for sideloaded applications.

1. Open Settings → Apps → Build.
2. Tap the three-dot menu (⋮).
3. Select Allow restricted settings.
4. Confirm the action.
5. Return to Build and enable the required Accessibility permission.

4. Permissions

Depending on the features you use, Build may request:

- Usage Access
- Accessibility Access
- Notification Permission
- Other relevant Android permissions

Security Notice: Keep Google Play Protect and Advanced Protection enabled. Do not disable device-wide security protections to install Build. Only install APKs obtained from the official repository.
