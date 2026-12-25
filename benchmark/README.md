# ProBoo device performance checks

Use an unlocked, charged test phone with English UI and USB debugging. Reserve a dedicated test installation. Android's instrumentation tools install, stop and may remove the target package and its data. The benchmark variant uses a debug signature and the app ID `com.proboo.app`. Keep regular user data on a separate device. No special access grants are required. The test skips onboarding.

## Record a baseline profile

Use a device running Android 14 or later. From the project root in PowerShell run

```powershell
.\gradlew.bat :benchmark:connectedBenchmarkAndroidTest -PcaptureProfile "-Pandroid.testInstrumentationRunnerArguments.class=com.proboo.benchmark.ProfileGenerator"
Get-ChildItem .\benchmark\build\outputs -Recurse -Filter '*baseline-prof*.txt'
```

The profile generator exercises startup, Home scrolling and each bottom tab. The capture property disables shrinking and obfuscation on this test build so the generated rules refer to original symbols. Inspect the text profile from the latest run in the additional test output or use the path printed in Android Studio. Place the reviewed file at `app/src/main/baseline-prof.txt`. Rebuild without the property. Check `assets/dexopt/baseline.prof` in the optimized APK with Android Studio's APK Analyzer. Runtime libraries can contribute bundled profiles even before you add ProBoo's own profile.

## Measure the optimized app

Run the benchmark class separately, with normal release optimizations.

```powershell
.\gradlew.bat :benchmark:connectedBenchmarkAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.proboo.benchmark.ProBooBenchmark"
```

Compare ten cold starts per compilation mode and five dashboard scrolling iterations. Record device model, API level, refresh rate, app data volume, battery and thermal conditions, median time to initial display and frame timing percentiles. The default compilation mode can use packaged baseline profiles. To isolate the custom profile's effect, repeat the default test on the same build with and without its rules. Inspect Perfetto traces and JSON under `benchmark/build/outputs` to evaluate frame overruns. These measurements do not establish alarm wakeup reliability or battery drain.

This module uses the [Android Macrobenchmark setup](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview), [Benchmark 1.4.1](https://developer.android.com/jetpack/androidx/releases/benchmark#1.4.1) and [BaselineProfileRule](https://developer.android.com/reference/kotlin/androidx/benchmark/macro/junit4/BaselineProfileRule). It does not run automatically when building an APK.

