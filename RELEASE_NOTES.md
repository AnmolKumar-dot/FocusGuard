# FocusGuard 4.0.1

Fixes the accessibility service being switched off by Android.

## What's fixed
- **Accessibility turning off by itself:** FocusGuard now warns you straight away when Android or your phone maker switches the accessibility service off (after an update, restart or crash). The warning has one-tap **Turn on** and **App info** buttons, and a tap opens the right Settings screen.
- **Keeps checking in the background:** the check now works while the phone is asleep (Doze) instead of waiting for the old repeating alarm. If the service unbinds or crashes, FocusGuard re-checks within a few seconds.
- **Restores the lighter early-build behaviour:** removed the 4-second screen scan that ran even while idle (added in v3.0.2), moved slow daily-limit checks off the main thread, and made the screen walk iterative. These were the likely causes of Android/phone makers killing the service or turning the permission off.
- **Fewer crashes that cause Android to disable it:** the accessibility service now catches every error, so a bad screen or app update can't take the service down.
- **New Settings rows:** **App info (restricted settings)** for Android 13+ and **Keep blocking on** to set the battery to Unrestricted, which stops some phones from switching the service off.

## Good to know
- No app can switch its own accessibility service back on; Android requires you to confirm it. FocusGuard now makes that one tap and keeps warning until it is back on.
- Swipe the warning away to quiet it for 12 hours.
