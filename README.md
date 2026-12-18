# Edge Panels

A home-screen side panel for Android phones, in the style of Samsung's edge panel. Samsung's own app will not run on some phones (for example a RedMagic), so this is an original overlay. It does not use Samsung's package or artwork.

A handle sits on the right edge of the screen (it can be moved to the left in settings). Swipe in to open a panel of the apps you picked — not the full app drawer. Swipe the other way to close it. Settings live in the app itself, not on the overlay.

The handle stays up using Android's accessibility setting, with some limits: a force-stop still kills it until the app is opened again, and a full-screen game can cover the handle. After a sideload on Android 15, you may need to allow restricted settings once, then turn the accessibility switch on.

The apps page shows a stock price. It uses SPCX, which is SpaceX on Nasdaq, until you type a different symbol in settings. The phone reads the quote from CNBC. There is no key to put in the app. You see the symbol, the price, and how much it is up or down today, in dollars and in percent. The panel does not add a pre-market, after-hours, or closed line under that.

The same price stays in the status bar, including a pre-market or after-hours price when there is one. While the US market is open it refreshes about once a minute. Before the open and after the close it refreshes every few minutes. Overnight and on weekends it refreshes about every half hour. The notification makes no sound. It is on unless you turn it off in settings. It comes back after a restart, and it stays if you swipe the app away. A force-stop still ends it until you open the app again, the same as the edge handle. If the phone is offline, the last price stays up and the app says so. A symbol it does not recognize shows as having no quote, and the rest of the app keeps working.

There is also a Medications page. You can photograph a bottle or box, get a reminder when a dose is due, and mark it taken or skipped from the notification, the Medications screen, or the Meds panel.

## Current status

Source is in this folder, at version 2.10 (version code 21). There is no Play Store page. It is installed by sideload only.

## Who it's for

Anyone who wants a Samsung-style edge panel on a phone that will not run Samsung's own app, and who wants simple medication reminders on that same phone.

## Package and stack

- Package name: `island.singh.edgepanel`
- Version: 2.10 (version code 21)
- Language: Java 17. The screens use the built-in Android APIs.
- Label reading uses an on-device library (ML Kit). That library needs the AndroidX switch turned on in the build file. The app screens themselves are still the normal Android ones.
- min SDK 26 (Android 8), compile and target SDK 35
- Android Gradle Plugin 8.7.3

## Medications

Open the app and tap Medications. The list is ordered by reminder time, earliest first. A medicine with no time, including an as-needed one, is listed after the ones that have a time.

### Add one

1. Tap **Take a photo of a label** and photograph the bottle, box, or supplement. You can also choose a picture you already took, or type everything yourself.
2. The phone reads the words on the label and fills in the name, strength, directions, how many are in the bottle, and refills. Check them. Fix anything that looks wrong. The photo never leaves the phone.
3. Tap **Look up public info** if it did not look the name up for you. The phone sends only the medicine name to free public sites run by the U.S. National Library of Medicine and the FDA. It does not use WebMD. It does not send the photo.
4. Read the reason under each suggested time. Change any time you want, then tap Save.

Suggestions are not medical advice. They are a starting point from the directions you confirmed and from public label text. A pharmacist or doctor should confirm what is right for you.

### How a time is chosen

The app looks at:

- The directions you confirmed, such as "with food", "before breakfast", or "at bedtime".
- Whether the public label mentions drowsiness or trouble sleeping. A drowsy medicine is suggested toward bedtime. One that can keep you up is suggested in the morning.
- The wake, breakfast, lunch, dinner, and bed times you set on the Medications screen.
- A general spacing note: iron, calcium, zinc, magnesium, and multivitamins are usually kept a few hours away from medicines they can block, such as thyroid medicine and some antibiotics. This is the kind of note printed on those labels. It is not a personal instruction.
- Wording on a public label, when that label names another medicine you take.

Many supplements are not in the FDA drug list. You can still save them. The app says so, and the times come from the directions on your bottle. A public supplement label, when one matches the name, may be a different brand than yours.

There used to be a free interaction checker from the National Library of Medicine. That service is no longer online, so this app cannot promise a complete interaction list. If something looks incomplete, ask a pharmacist.

### Reminders

At each dose time you get a notification. Tap **Took it** or **Skip** on the notification, or **Snooze** for 10 minutes.

On the Medications screen, **Take** and **Skip** sit beside each medicine. They apply to the next dose that is still open today. **Skip** records that you did not take it, and it clears the reminder the same way **Take** does.

On Android 12 and later, a reminder lands on the exact minute only if you allow alarms for this app. The Medications screen has a button for that. If you leave that off, the reminder can still arrive, but Android may move it by a few minutes.

Reminders are set again after a restart. If the app was force-stopped, open it once so they come back, the same as the edge handle.

### The Meds panel

The Meds panel starts turned on. You can turn it off in the panel list, like the other panels. Each dose is listed by its own time, earliest first. As-needed medicines sit at the bottom, in the same order as on the Medications screen.

Swipe in from the edge, then swipe sideways to the Meds page (swipe on the title if a dose row is under your finger). It shows today's doses, what is next, and what is overdue. Tap **Take** or swipe the dose to mark it taken. Tap **Skip** to record that you skipped it. Tap **Undo** to clear a taken or skipped dose. That is the same record as the notification.

As-needed medicines do not get a clock reminder, and they have no Skip. Tap the row when you take one.

A short history of taken, skipped, and missed doses stays on the phone, on the Medications screen. Uninstalling the app deletes that list. Nothing in this project stores it.

## Permissions

- Internet (for the stock price, and for looking up a medicine name)
- Notifications (the stock price in the status bar, dose reminders, and the note if the panel is off after a restart)
- Foreground service (this keeps the stock price in the status bar on Android 14 and 15; the notification is quiet and has no sound)
- Camera (to photograph a label; you can type a medication instead)
- Alarms and reminders (so a dose reminder can fire at the minute you set)
- Run at boot (so the stock price and the dose reminders can come back after a restart, and so the app can remind you if the handle is off)
- Ask to ignore battery optimizations ("Keep it awake")
- Read contacts
- Accessibility service (this is how the handle stays over other apps; the service description says it does not read what is on screen)

## What's in this folder

- `app/` — the Android app source
- `gradlew` — builds the app from the command line
- `local.properties.example` — copy this to `local.properties` if you build on your own computer (do not commit that file). The app does not need a key in it.

## How to build

1. Install Android Studio (it includes the Android SDK). You also need Java 17.
2. Copy `local.properties.example` to `local.properties` if that file is not already there. Android Studio adds an `sdk.dir` line pointing at the SDK. Never commit `local.properties`.
3. In Android Studio: Build > Build Bundle(s) / APK(s) > Build APK(s). Or from a terminal in this folder: `./gradlew assembleDebug`
4. `./gradlew test` checks the label reading, the time suggestions, the stock quote, and the medication order. It does not need a phone.
5. Sideload the debug APK onto the phone. On Android 15, open App info, allow restricted settings if needed, then open this app and turn the panel on. You can also turn on "Keep it awake" so Android is less likely to sleep it.

## Do not put in git

Passwords, API keys, `local.properties`, keystores, or APKs.

Do not put medication lists, label photos, or dose history in git either. Those stay on the phone.
