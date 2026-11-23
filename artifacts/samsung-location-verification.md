# Samsung work-presence acquisition fix

Verified on 2026-11-23 against the connected Samsung and Android API 37 emulator.

## Reproduced cause

The phone's saved outcome was “Position non confirmée”. Its saved radius was 50 m. The framework fused provider reported a point 0.1 m from the zone center but with 100 m horizontal accuracy; the existing presence rule requires accuracy at most 25 m for this radius. Network/GPS had previously reported more precise positions, but the app selected only the fused provider.

Phone location history showed both the balanced request and the high-accuracy one-shot retry delivered immediately, milliseconds apart. Permissions were granted and both requests were permitted/foreground. The retry ended on the same inadequate fix instead of waiting for refinement.

## Fix

High-accuracy acquisition now listens for updates from available fused, network and GPS providers, waits for the caller's required accuracy, and unregisters on success/cancellation/timeout. The service supplies the existing radius/2 precision requirement and retains its 20-second retry bound. Balanced active-session updates listen to fused and network providers, with GPS fallback when neither exists. Provider registration failure does not discard other available sources. GPS bursts remain bounded; the zone and presence/exit rules are unchanged.

The Android [single-fix API](https://developer.android.com/reference/android/location/LocationManager#getCurrentLocation(java.lang.String,android.location.LocationRequest,android.os.CancellationSignal,java.util.concurrent.Executor,java.util.function.Consumer)) may return a recent fix; requesting higher quality alone does not guarantee a useful refinement of that fix.

## Regression evidence

`WorkRoutineInstrumentationTest#manualStartWaitsForAnAccurateNetworkFixWhenFusedStaysCoarse` simulates a persistent 100 m fused fix alongside a 10 m network fix at the center of a 50 m area. It uses the real controller, service and LocationManager test providers.

- Before the fix: failed with expected `AtWork`, actual `null` and the unconfirmed-location outcome.
- After the fix: passed. All 10 work-routine instrumentation tests also pass, including exit confirmation, returning, expiry, outside rejection, duplicate starts, persistence and stop races.
- Debug/instrumentation builds, lint and all 24 unit tests pass.

## Hardware verification

Installed the updated debug APK on the connected Samsung using `adb install -r`, preserving saved settings. Tapped the actual **Démarrer maintenant** button. The phone obtained a fresh 13.5 m accuracy fix 0.4 m from the saved center, and its persisted session reached `AtWork` with “Présence confirmée au travail”. The original 50 m zone remained unchanged, and tracking was left running for the user.

Raw coordinates, credentials and device logs were not saved in the repository. No mock providers, test APK or permission overrides were installed on the phone. Real-world walking/exit behavior was not re-tested on hardware; the emulator suite covers that lifecycle.
