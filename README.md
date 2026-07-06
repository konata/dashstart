# DashStart

A minimal shell-side `app_process` installer for Android package install sessions.

## Background

Some vivo builds intercept ADB/package-installer flows with
`com.android.packageinstaller/.PackageInterceptActivity`, which adds a scan and
user-confirmation step before an APK can be installed.

DashStart runs from `adb shell` through `app_process`. It creates a
`PackageInstaller` session as `com.android.shell`, writes the APK into the
session, commits it, waits until the session is committed and sealed, and then
calls `setPermissionsResult(sessionId, true)` so the install can continue
without manual confirmation.

## Requirements

- A connected Android device with normal `adb shell` access.
- Root is not required.
- The APK must already be on the device and readable by shell.
- The device build must expose the framework APIs used by this dex. This was
  tested on a normal non-root vivo build.

## Usage

Install an APK from the host:

```bash
./gradlew install --apk=/path/to/app.apk
```

The `install` task reuses `/data/local/tmp/install.dex` when it already exists
on the connected device, so normal runs do not rebuild or repush the installer
dex. If the dex is missing, the task builds and pushes it once through
`./gradlew deploy`.

To build and push only the installer dex:

```bash
./gradlew deploy
```

You can also invoke the pushed dex manually against an APK already on the
device:

```bash
adb shell CLASSPATH=/data/local/tmp/install.dex app_process / _ /data/local/tmp/to-be-install.apk
```

Expected success output:

```text
code:-1, message:active commit
code:0, message:INSTALL_SUCCEEDED: Session installed
```

## Limitations

- This completes the install unattended, but it may still launch the vivo
  PackageInstaller confirmation UI. The current goal is to approve and finish
  the session, not to suppress the UI surface.
- OEM behavior can differ. Treat this as a shell-side helper for the tested vivo
  flow, not as a universal silent installer.
