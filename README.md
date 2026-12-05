# Edge Panels

A home-screen side panel for Android phones, in the style of Samsung's edge panel. Samsung's own app will not run on some phones (for example a RedMagic), so this is an original overlay. It does not use Samsung's package or artwork.

A handle sits on the right edge of the screen (it can be moved to the left in settings). Swipe in to open a panel of the apps you picked — not the full app drawer. Swipe the other way to close it. Settings live in the app itself, not on the overlay.

The handle stays up using Android's accessibility setting, with some limits: a force-stop still kills it until the app is opened again, and a full-screen game can cover the handle. After a sideload on Android 15, you may need to allow restricted settings once, then turn the accessibility switch on.

The apps page can show a SuperGrok weekly percent after a one-time sign-in on the phone. The phone talks to grok.com itself. You do not need another computer to be on, and no off-phone token belongs in this project.

## Current status

Source is in this folder, at version 2.5 (version code 16). There is no Play Store page. It is installed by sideload only.

## Who it's for

Anyone who wants a Samsung-style edge panel on a phone that will not run Samsung's own app.

## Package and stack

- Package name: `island.singh.edgepanel`
- Version: 2.5 (version code 16)
- Language: Java 17, no AndroidX libraries
- min SDK 26 (Android 8), compile and target SDK 35
- Android Gradle Plugin 8.7.3

## Permissions

- Internet (for the optional Grok sign-in and percent)
- Notifications
- Run at boot (so the handle can come back after a restart)
- Ask to ignore battery optimizations ("Keep it awake")
- Read contacts
- Accessibility service (this is how the handle stays over other apps; the service description says it does not read what is on screen)

## What's in this folder

- `app/` — the Android app source
- `local.properties.example` — copy this to `local.properties` and fill in the Grok client id (do not commit that file)

## How to build

1. Install Android Studio (it includes the Android SDK). You also need Java 17.
2. This project does not include the usual `gradlew` helper. The first time you open the folder in Android Studio, it may offer to add a Gradle wrapper — say yes. If you build from the command line, install Gradle 8.11 or newer yourself.
3. Copy `local.properties.example` to `local.properties`. Android Studio will also add an `sdk.dir` line pointing at the SDK. Add the Grok OAuth client id if you want the percent feature. Never commit `local.properties`.
4. In Android Studio: Build > Build Bundle(s) / APK(s) > Build APK(s).
5. Sideload the debug APK onto the phone. On Android 15, open App info, allow restricted settings if needed, then open this app and turn the panel on. You can also turn on "Keep it awake" so Android is less likely to sleep it.

## Do not put in git

Passwords, API keys, Grok tokens, on-phone sign-in tokens, `local.properties`, keystores, or APKs.

## To-do

- Add a Gradle wrapper so a command-line build is one step
- Keep Grok tokens out of this repo
