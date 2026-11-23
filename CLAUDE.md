# Frost Mobile

## After every fresh install of Frost on the phone

Run this once (also after clearing Frost's data or uninstalling):

```bash
adb shell pm grant org.frost.launcher android.permission.WRITE_SECURE_SETTINGS
```

Why: UPI and banking apps (GPay, PhonePe, BHIM, Paytm) refuse to pay while any accessibility
service is enabled. With this permission Frost's `LockService` switches itself on only for the
moment it locks the screen and off again ~1.5 s later. Without it, double-tap to lock and the Lock
tile don't work, and Frost settings › Home shows this command.

- Never make `LockService` stay on, and never put features on it that need it always on
  (overlays, event listening). The Notes strip and panel use "Display over other apps"
  (`system/Notes.kt`, `TYPE_APPLICATION_OVERLAY`) for this reason.
- Check with `adb shell settings get secure enabled_accessibility_services`: it should be
  empty (or not list Frost) except for a moment after a lock.
