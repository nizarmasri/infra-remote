# POCO X8 Pro Max: measured IR behaviour (2026-12-19)

Device: model 2602BPC18G ("dash"), MT6991, Android 16 (SDK 36), HyperOS 3.0, 1280x2772 @520dpi.
Method: `adb shell service call consumer_ir ...` (the shell holds TRANSMIT_IR), sending harmless burst
trains with no remote-control header, timing each call on the device and reading the vendor HAL log
(tag `ConsumerIrHal`: "IRTX: Send to driver : Enter/Exit", "Done, Turn OFF IRTX"). Nothing was
installed. Raw output: `qa/phone/irprobe-service-call.out`.

| Question | Result |
|---|---|
| `hasIrEmitter()` | true |
| `getCarrierFrequencies()` | six single-value ranges: 30, 33, 36, 38, 40, 56 kHz |
| Carriers outside that list (20, 25, 35, 36.7, 38.4, 57.6, 60, 70 kHz) | accepted without an exception (whether the emitted frequency is exact is unknown) |
| Longest single call | 1.9 s accepted and really sent (HAL send time 1907 ms). **No 500 ms limit on this phone** |
| Most entries in one call | 4001 accepted (HAL send time 427 ms for 400 ms). **No 1024-entry limit** |
| Odd vs even pattern length | both accepted |
| Trailing OFF gap | honoured: a pattern ending in a 100 ms gap blocks about 100 ms longer |
| Per-call overhead | about 2 to 3 ms in the HAL (12 to 13 ms for a 10.2 ms pattern) |
| Errors in the HAL log | none in 54 sends |
| HAL | MediaTek IRTX, "PWM only solution", duty 25% |

Consequences for the app:
- The send engine does not need to split long air-conditioner frames on this phone; sending a frame
  whole gives exact inter-section gaps. Splitting stays as a fallback for phones that reject long calls.
- The carrier list is discrete, so protocol carriers such as 38.4 kHz are not "in range": the engine's
  snap-to-nearest policy (38 kHz) applies. The HAL also accepts unlisted values.
- To confirm a transmission during USB debugging: `adb logcat -s ConsumerIrHal` shows Enter/Exit per send.

Not verified: that an appliance reacts (no receiver was involved), and app-level behaviour on the phone
(installing the app needs the owner's confirmation of the phone's "Install via USB" prompt).
