# Android ConsumerIrManager: how it really behaves (notes for Infra's transmit layer)

Status: COMPLETE for the AOSP/kernel parts (2026-12-19). Items marked **UNVERIFIED** need a measurement on the owner's POCO X8 Pro Max.

All quotes below were read from source text fetched on 2026-12-19:
- `ConsumerIrService.java` (AOSP `main`, plus tags android-4.4_r1, 10.0.0_r1, 12.0.0_r1, 13.0.0_r1, 14.0.0_r1, 15.0.0_r1, 16.0.0_r1): https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/services/core/java/com/android/server/ConsumerIrService.java
- `ConsumerIrManager.java`: https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/hardware/ConsumerIrManager.java
- JNI `com_android_server_ConsumerIrService.cpp`, `SystemServer.java`, `SystemServiceRegistry.java`, `Parcel.java`, `core/res/AndroidManifest.xml` (same tree)
- HAL interfaces: `hardware/interfaces/ir/aidl/android/hardware/ir/IConsumerIr.aidl`, `hardware/interfaces/ir/1.0/IConsumerIr.hal`, AIDL example service `hardware/interfaces/ir/aidl/default/main.cpp`, legacy demo module `hardware/libhardware/modules/consumerir/consumerir.c`
- LineageOS generic IR HAL used by most Xiaomi devices: https://github.com/LineageOS/android_hardware_lineage_interfaces/blob/lineage-24.0/ir/ConsumerIr.cpp (+ `ir.sysprop`), and older Xiaomi/LG HALs in LineageOS device trees
- MediaTek IR transmitter kernel driver `drivers/misc/mediatek/irtx/mtk_irtx_pwm.c` (copy in LineageOS/android_kernel_xiaomi_gale-modules; same file in xiaomi_mt6785, xiaomi_earth and nothing_mt6878 trees)
- Linux `drivers/media/rc/lirc_dev.c` and `include/media/rc-core.h` (mainline, and tags v5.4 to v6.18)
- Emulator trees: `device/generic/goldfish` (main, whole tree grepped) and `device/google/cuttlefish`

## 1. The API in one page

| Call | What the source says |
|---|---|
| `context.getSystemService(ConsumerIrManager::class.java)` | `SystemServer` only registers the service `if (context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CONSUMER_IR))`. Without it, `SystemServiceRegistry`'s fetcher catches `ServiceNotFoundException`, logs a warning and the call returns **null**. |
| `hasIrEmitter()` | Returns `mHasNativeHal`, i.e. whether an AIDL HAL `android.hardware.ir.IConsumerIr/default` or a HIDL `android.hardware.ir@1.0::IConsumerIr` was found at boot. Needs no permission (`@RequiresNoPermission`). |
| `getCarrierFrequencies()` | Needs `TRANSMIT_IR`. Returns `CarrierFrequencyRange[]` (inclusive min/max in Hz), or **null** "if there was an error communicating with the Consumer IR Service" or the service returned an odd count. On the HIDL path a failed HAL query returns a null `int[]`, and the manager then dereferences `freqs.length`, so wrap the call in `try/catch`. |
| `transmit(carrierFrequency, pattern)` | Javadoc: "This method is synchronous; when it returns the pattern has been transmitted. Only patterns shorter than 2 seconds will be transmitted." `@param carrierFrequency The IR carrier frequency in Hertz.` `@param pattern The alternating on/off pattern in microseconds to transmit.` |

Manifest permission: `<permission android:name="android.permission.TRANSMIT_IR" ... android:protectionLevel="normal" />`, so it is granted at install with no runtime prompt.

## 2. Exact semantics of `transmit()`

### 2.1 Validation in `ConsumerIrService` (identical from Android 4.4 to 16)

```java
private static final int MAX_XMIT_TIME = 2000000; /* in microseconds */
...
for (int slice : pattern) {
    if (slice <= 0) {
        throw new IllegalArgumentException("Non-positive IR slice");
    }
    totalXmitTime += slice;
}
if (totalXmitTime > MAX_XMIT_TIME ) {
    throw new IllegalArgumentException("IR pattern too long");
}
throwIfNoIrEmitter();   // UnsupportedOperationException("IR emitter not available")
```

- Units: Hz for the carrier, **microseconds** for every pattern element, first element = carrier ON.
- The 2,000,000 µs limit is on the **sum of every element, including the final off period**. The exception is `IllegalArgumentException("IR pattern too long")`, thrown in system_server and re-thrown in the app across Binder.
- Zero or negative elements throw `IllegalArgumentException("Non-positive IR slice")`, so never emit a 0-length gap (merge adjacent same-level durations instead).
- **The framework does not check the carrier against the reported ranges.** That is left to the HAL (see 2.4).
- `TRANSMIT_IR` missing gives `SecurityException` (Android 14+ uses `@EnforcePermission(TRANSMIT_IR)`; earlier versions check by hand; same result).

### 2.2 Does the pattern have to end with an off period?

No. Both HAL interfaces say: "The carrier should be turned off at the end of a transmit even if there are an odd number of entries in the pattern array." What happens to a trailing off period depends on the HAL:
- **LineageOS generic HAL** (most Xiaomi phones on LineageOS): "Kernel needs pattern to have an odd size, which means ending with an on period. If pattern is even in size, **drop the last off period**." The trailing gap is not transmitted and not waited for.
- **MediaTek stock HAL** (inferred from the MediaTek kernel driver comment "lirc txbuf is odd, consumerir will append a "1" at last if original pattern_len is even"): it appends a 1 µs mark, so the trailing gap stays inside the timed write; the driver then drops the 1 µs mark.
- Practical rule: **never rely on the trailing gap of a `transmit()` call for inter-frame spacing.** Put gaps that matter *between* frames inside one pattern, and pace separate calls with the app's own clock.

### 2.3 Blocking, locking, threading

- **Blocks until done.** The manager makes a synchronous Binder call; the service calls the HAL, whose contract says "This call must return when the transmit is complete or encounters an error." The Linux lirc layer enforces it: after `tx_ir()` it sleeps until `start + duration` ("The lircd gap calculation expects the write function to wait for the actual IR signal to be transmitted before returning"). The MediaTek driver additionally does `usleep_range(total_time, total_time + 100)`.
- **Serialised device-wide**: `synchronized (mHalLock)` around the HAL call ("Right now there is no mechanism to ensure fair queing of IR requests"). Calls from several threads or apps queue up; there is no cancellation.
- **Thread-safety for the app**: the manager is a thin Binder proxy and safe to call from any thread, but because it blocks for the whole pattern duration (up to 2 s) it **must not run on the main thread**. Use one dedicated single-thread executor/coroutine dispatcher for all IR work so presses stay ordered.
- **Errors are mostly swallowed.** On the HIDL path a HAL failure is only logged: `Slog.e(TAG, "Error transmitting: " + err)`. On the AIDL path a `RemoteException` is logged ("Error transmitting frequency: ..."), but service-specific exception codes are *not* caught: `Parcel` maps `EX_UNSUPPORTED_OPERATION` to `UnsupportedOperationException` and `EX_ILLEGAL_STATE` to `IllegalStateException`, and those cross Binder back to the app. So with an AIDL HAL the app can see:
  - `UnsupportedOperationException` (carrier out of range, LineageOS HAL; carrier <= 0, AOSP example HAL)
  - `IllegalStateException` (LineageOS HAL could not open `/dev/lirc0` or the kernel rejected the write, e.g. too long, see 2.5)
  - With a HIDL HAL the same failures are silent.

### 2.4 Carrier frequency ranges

| Implementation | Reported ranges | Out-of-range behaviour |
|---|---|---|
| LineageOS generic HAL (Xiaomi gemini, natrium, scorpio, sweet, surya, gauguin, tucana, peridot, garnet, sm8150/8250/8350/8450/8550 commons, ...) | property `vendor.ir.carrier_freqs`, default **30000-60000** | `LOG(ERROR) << "Unsupported carrier "` and `EX_UNSUPPORTED_OPERATION` |
| Older Xiaomi HALs (mido, msm8956 family) | 30000-60000 | passes carrier to `LIRC_SET_SEND_CARRIER` |
| MediaTek `mtk_irtx_pwm` kernel driver | any non-zero carrier accepted (`if (!carrier) return -EINVAL`) | the HAL decides |
| LG G-series HAL (libcir_driver) | discrete 30000, 33000, 36000, 38000, 40000, 56000 (min == max) | passes through |
| AOSP demo HAL / Cuttlefish | discrete 30000, 33000, 36000, 38000, 40000, 56000 | AIDL example only rejects carrier <= 0 |

What the owner's POCO reports is **UNVERIFIED**: log `getCarrierFrequencies()` once on the device. Expect a single 30-60 kHz style range (Xiaomi convention) but code for discrete lists.

Implications for the protocols in our database:
- 33k (Thomson), 36k (RC5/RC6), 36.7k (Emerson), 37k-38.4k (most), 40k (Sony, Pioneer), 56k-58k (RCA 58k, Dish 57.6k, Panasonic_Old 57.6k) all fall inside 30-60 kHz.
- **455k (B&O) cannot be sent** on any phone HAL above; hide such code sets or mark them unsupported.
- With **discrete** lists (LG, Cuttlefish) an exact 37.9k or 38.4k is "not in range". Snap to the nearest supported value when it is within about ±10% (IR receiver band-pass filters are a few kHz wide; a 38 kHz receiver still decodes 36-40 kHz at reduced range). Only fail when nothing is close.
- MediaTek PWM resolution: `h_l_period = round(26 MHz / (carrier * 3))`, so 38000 Hz becomes 38,012 Hz; every on/off duration is rounded to whole carrier periods (about ±13 µs at 38 kHz). Negligible for IR receivers.

### 2.5 Hard limits below the framework (the important surprise)

Xiaomi's IR path, stock and LineageOS, goes through the Linux remote-control core (`/dev/lirc0`; MediaTek's driver registers `RC_DRIVER_IR_RAW_TX` with `rc-core`). `lirc_dev.c` rejects a write with `-EINVAL` when:

```c
#define LIRCBUF_SIZE	1024
...
if (count > LIRCBUF_SIZE || count % 2 == 0) { ret = -EINVAL; ... }
...
if (txbuf[i] > IR_MAX_DURATION - duration || !txbuf[i]) { ret = -EINVAL; ... }
```

and `include/media/rc-core.h` has `#define IR_MAX_DURATION MS_TO_US(500)` in every release from v5.10 to **v6.18** (v5.4 has the same 500 ms in ns). Only mainline after v6.18 raised it to `MS_TO_US(1000)`. Android 16 phones ship GKI 6.1/6.6/6.12 kernels, so:

- **One `transmit()` call on a lirc-based phone must contain at most 1023 entries (odd count after the HAL's fix-up) and at most about 500 ms of total signal**, even though the framework allows 2 s. A longer call is rejected by the kernel; with the LineageOS HAL the app gets `IllegalStateException`, and with a vendor HAL it may fail silently.
- Keep every call at or below **450 ms total** (including any trailing gap that a MediaTek-style HAL keeps) and at or below **1000 entries**, as a safety margin.
- This applies to the POCO X8 Pro Max (MediaTek, Android 16) unless Xiaomi patched it, which is **UNVERIFIED**. Test once with a 480 ms and a 520 ms pattern and look for an exception or a log line.

### 2.6 Per-call latency of back-to-back calls

Each call costs a Binder round trip into system_server, a HAL Binder call, `open("/dev/lirc0")`, two ioctls and, on MediaTek, a `dma_alloc_coherent` of the waveform buffer, regulator enable and PWM programming. No source states a number. Expect a few milliseconds of overhead on top of the pattern duration; **measure it on the POCO** with `System.nanoTime()` around `transmit()` (**UNVERIFIED**).

### 2.7 What this means for hold-to-repeat

NEC repeats every 108 ms (ditto `+9024 -2256 +564` then a gap to 108 ms); Sony every 45 ms; RC5/RC6 every 114/107 ms with the toggle bit held constant.

Recommended scheme (fits every limit above):
1. **Press:** send the first frame and, for protocols that need it, the minimum repeats, in **one** pattern: NEC1 = frame + 1 ditto; Sony = 3 frames (Flipper and Harmony send at least 3; IRremoteESP8266 `kSonyMinRepeat = 2` extra); RC5/RC6 = frame twice with the same toggle; Samsung32 = frame + 1 repeat. Keep the inter-frame gaps inside the pattern.
2. **Hold:** on the IR thread loop `{ t0 = now; transmit(repeatChunk); sleep(until t0 + chunkPeriod) }` where `repeatChunk` holds k repeat frames with their internal gaps and the **trailing gap removed** (so HALs that drop or keep it behave the same). Choose k so the chunk is about 200-450 ms (NEC: 4 dittos = 432 ms; Sony: 8 frames = 360 ms). This hides per-call latency and keeps release latency under one chunk.
3. **Release:** stop scheduling. A chunk already in flight cannot be cancelled, so the TV may see up to one chunk of extra repeats; keep chunks short for volume keys (2 dittos = 216 ms is a good compromise).
4. Flip the RC5/RC6 toggle only on a new press, never between repeats.

### 2.8 Long air-conditioner frames

Typical AC frames run 100-300 pulses and 100-200 ms per frame. Some protocols send 2-3 frames in one press (Daikin sends three frames, many others send the same frame twice), so the whole burst can approach or pass the 500 ms kernel limit. Rule: **split at the inter-frame gaps** so each `transmit()` stays at or below 450 ms and 1000 entries, then send the parts back to back with the app sleeping for the gap that was cut (minus measured call overhead). Never split inside a frame.

## 3. Device-specific behaviour

| Device family | Behaviour | How open-source apps handle it |
|---|---|---|
| **Samsung on Android 4.4.0-4.4.2** | The pattern was interpreted as **carrier cycles**, not microseconds; fixed in 4.4.3. Samsung published "Workaround to solve issues with the ConsumerIrManager in Android version lower than 4.4.3 KitKat" (developer.samsung.com, now offline). | TVKILL `Pattern.java`, AndroidInfraRed `PatternAdapterType.java` and twinone IR-Remote `SignalCorrector.java` all parse `Build.VERSION.RELEASE.substring(lastIndexOf('.')+1)` and send cycles when `MANUFACTURER == samsung`, SDK == 19 and minor < 3. Irrelevant for Infra if `minSdk >= 21`. |
| Samsung on Android < 4.4 | Proprietary `IrdaManager` with a string format | AndroidInfraRed `ToObsoleteSamsungString`; irrelevant. |
| HTC One (M7/M8 era) | Shipped HTC's own IR SDK before ConsumerIr support | AndroidInfraRed has a special `ToCyclesHtcPattern`; TVKILL treats HTC like API 21+. Irrelevant for `minSdk >= 21`. |
| LG G3-G5, V10/V20 | Standard microseconds; HAL reports **discrete** carriers 30/33/36/38/40/56 kHz; logs `transmitting pattern at %d Hz` | AndroidInfraRed uses plain intervals for LG/LeEco. |
| CyanogenMod (old) | Some builds had the cycles bug | twinone `SignalCorrector.isCyanogen()`. |
| Huawei/Honor (EMUI, IR models) | No primary-source quirk found. | Treat as standard. |
| **Xiaomi / Redmi / POCO** | Kernel lirc path: 500 ms per write, 1024 entries, odd count (section 2.5). Carrier range usually 30-60 kHz. LineageOS HAL reports out-of-range carriers as `UnsupportedOperationException`. Snapdragon models use `ir-spi`, MediaTek models use `mtk_irtx_pwm`. A recent GitHub PR (aureontv/Aureontv#2, unverified by its author) claims some Xiaomi phones report the IR emitter without the expected feature check succeeding. | Gate on `getSystemService(...) != null && hasIrEmitter()` rather than `hasSystemFeature()` alone. |

No reliability bug specific to HyperOS on MediaTek was found in issue trackers or Xiaomi community pages (searched 2026-12-19). Reported "IR not working" threads are custom-ROM kernel problems (for example whyred, vayu and onclite on LineageOS) or Mi Remote app issues.

## 4. Android 14, 15 and 16

Diffing `ConsumerIrService.java` across release tags:
- **Android 13** added the AIDL HAL path: `IConsumerIr.DESCRIPTOR + "/default"` via `ServiceManager.waitForDeclaredService`, falling back to HIDL. This is what makes `UnsupportedOperationException`/`IllegalStateException` possible (section 2.3).
- **Android 14**: permission checks moved to `@EnforcePermission(TRANSMIT_IR)` / `@RequiresNoPermission`. No behaviour change.
- **Android 15**: identical to 14.
- **Android 16**: only adds lazy JNI registration (`LazyJniRegistrar.registerConsumerIrService()`). No behaviour change. `main` (Dec 2026) is identical to 16.
- `ConsumerIrManager` itself is unchanged; `TRANSMIT_IR` is still a normal install-time permission. No foreground-service, background-execution or "nearby devices" permission applies to IR.

Manifest best practice:

```xml
<uses-permission android:name="android.permission.TRANSMIT_IR" />
<uses-feature android:name="android.hardware.consumerir" android:required="false" />
```

`required="false"` keeps the app installable on phones without IR (Play filters on required features), and the app then explains that no blaster was found. `ConsumerIrManager` is annotated `@RequiresFeature(PackageManager.FEATURE_CONSUMER_IR)`.

## 5. Confirming transmissions during USB debugging (no TV present)

1. **Feature and service:** `adb shell pm has-feature android.hardware.consumerir`, `adb shell service check consumer_ir`, and `adb shell service list | grep -i ir` (an AIDL HAL shows as `android.hardware.ir.IConsumerIr/default`). `ConsumerIrService` has no `dump()`, so `dumpsys consumer_ir` prints nothing useful.
2. **Timing (best signal):** because `transmit()` blocks for the pattern duration, log `elapsed = nanoTime() - t0` next to the pattern's total µs. Elapsed ≈ duration (plus a few ms) means the HAL drove the LED; elapsed ≈ 0 for a long pattern means it was dropped.
3. **logcat tags:**
   - `ConsumerIrService`: framework errors only (`Error transmitting: -1`, `Error transmitting frequency: N`, `Error getting carrier frequencies.`).
   - `ConsumerIr`: LineageOS HAL errors (`Unsupported carrier`, `Failed to open /dev/lirc0`, `Failed to write pattern, N entries, error: 22`). Errno 22 = EINVAL = too long or too many entries.
   - `ConsumerIrHal`: AOSP demo HAL success line `transmit for %d uS at %d Hz` (Cuttlefish).
   - MediaTek kernel (dmesg / `logcat -b kernel` where readable): `mtk_pwm_ir_tx() irtx len=0x.., pwm=N` and `[IRTX] done, clean up` per transmission, `pwm_set_spec_config fail` on errors. User builds may block kernel-log access.
   - The Xiaomi stock vendor HAL tag is unknown (**UNVERIFIED**). Run `adb logcat -v brief | grep -i -E "ir|lirc|consumer"` while pressing a key to find it.
4. **Exceptions:** surface `IllegalArgumentException`, `UnsupportedOperationException` and `IllegalStateException` from `transmit()` in a debug overlay.
5. **Optical check:** many phone cameras (often the front camera) show an IR LED as a flickering purple-white dot. Point the POCO's blaster at another phone's camera.

## 6. Emulator

- The **Android Studio emulator (goldfish/ranchu)** has no IR: grepping the whole `device/generic/goldfish` tree finds no `consumerir`, `android.hardware.ir` or IR HAL. So `FEATURE_CONSUMER_IR` is absent, the service is not registered, and `getSystemService(ConsumerIrManager::class.java)` returns null. **Infra needs an injectable fake transmitter** for emulator and UI tests.
- **Cuttlefish** (`device/google/cuttlefish`) does ship IR: `shared/consumerir/device_vendor.mk` adds `com.google.cf.ir`, an APEX built from `com.android.hardware.ir` (the AIDL example service) plus the legacy `consumerir.default` demo module. On Cuttlefish `hasIrEmitter()` is true, `getCarrierFrequencies()` returns the six discrete values, and `transmit()` sleeps for the pattern duration and logs `ConsumerIrHal: transmit for N uS at F Hz`. That makes it usable for an end-to-end integration test of the real API.

Suggested abstraction:

```kotlin
interface IrTransmitter {
    val isAvailable: Boolean
    val carrierRanges: List<IntRange>        // empty = unknown
    @WorkerThread fun transmit(carrierHz: Int, patternUs: IntArray)   // throws on failure
}
class ConsumerIrTransmitter(ctx: Context) : IrTransmitter { /* wraps ConsumerIrManager */ }
class FakeIrTransmitter : IrTransmitter { val sent = mutableListOf<Pair<Int, IntArray>>() /* records, optionally sleeps sum(pattern) */ }
```

## 7. Implementation checklist for the transmit layer

1. Manifest: `TRANSMIT_IR` plus `<uses-feature android:name="android.hardware.consumerir" android:required="false"/>`.
2. Availability = `getSystemService(ConsumerIrManager::class.java)?.hasIrEmitter() == true`. Treat a null manager as "no blaster". Do not rely on `hasSystemFeature()` alone.
3. Read `getCarrierFrequencies()` once inside `try/catch`, cache it, and treat null or empty as "unknown, allow 30-60 kHz".
4. Carrier policy: if the requested carrier is in a range, send it; else snap to the nearest supported frequency within ±10%; else report "unsupported on this phone" (455 kHz B&O, 0k unmodulated codes).
5. Patterns: microseconds, start with ON, every element >= 1 (merge zero-length and adjacent same-level slices), no reliance on a trailing gap.
6. Per-call budget: **<= 450 ms total and <= 1000 entries** (kernel lirc limit of 500 ms / 1024 entries), far below the framework's 2 s / `IllegalArgumentException("IR pattern too long")`.
7. Long signals (AC bursts, multi-frame codes) are split at inter-frame gaps into several calls; the app sleeps the cut gap between calls.
8. All IR work runs on one dedicated background thread (single-thread executor or `limitedParallelism(1)`), never on the main thread; presses are queued in order.
9. Press = first frame + protocol minimum repeats in one pattern (NEC1 +1 ditto, Sony x3, RC5/RC6 x2 with the same toggle). Hold = chunks of repeat frames of about 200-450 ms paced by the app clock (`t0 + chunkPeriod`), trailing gap trimmed. Release = stop scheduling.
10. Keep RC5/RC6/RC6-6-xx toggle state per device; flip once per new press.
11. Catch `IllegalArgumentException`, `UnsupportedOperationException`, `IllegalStateException` and `SecurityException` around `transmit()`; map them to a short user message and a debug log. Never crash.
12. Debug builds log carrier, entry count, total µs and measured elapsed µs per call (tag `InfraIr`). This doubles as the "was it sent?" check without a TV.
13. Haptic feedback on key-down (before the blocking call) so the UI feels instant even though `transmit()` blocks for 50-450 ms.
14. Inject `IrTransmitter` (fake on the emulator and in UI tests, `ConsumerIrTransmitter` on devices). Cuttlefish can run real-API integration tests.
15. `minSdk >= 21` removes the Samsung 4.4.0-4.4.2 "cycles" bug and the HTC/IrdaManager special cases entirely.
