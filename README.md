# DashStart

A minimal `app_process` template.

It builds Kotlin/JVM code into dex, pushes it to the device, and runs it directly with `app_process`:

```bash
./gradlew x
```

This entry point does not rely on APK installation state or the Android app component lifecycle. It is useful for PoCs that need to run with shell privileges.
