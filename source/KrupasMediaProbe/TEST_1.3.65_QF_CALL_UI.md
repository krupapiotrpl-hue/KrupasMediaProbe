# 1.3.65-QF-CALL-UI-TEST

Test branch from 1.3.64. No ESP/BLE protocol, FM, MP3 or signing changes to the app source.

* Restore transmission of the detected floating-panel flag from the scanner to the detector. Geometry is corroboration only, not standalone call proof.
* Recognize an exact call status ("Połączenie") together with an exposed number in a known QF/SystemUI phone context, or a call-specific resource marker plus corroboration. Do not equate Bluetooth pairing, the status-bar clock, a generic popup or GPT voice with a call.
* Scan window changes, broaden accessibility discovery, and sample the event source without joining unrelated apps' labels.
* Keep actual positive UI evidence for up to 4 seconds after the popup disappears, instead of requiring a simultaneous window hint. Explicit hangup beats the cache. Retain the last redacted candidate/positive diagnostics for troubleshooting.
* The K706 OEM firmware may expose neither labels nor icons to the accessibility service; this cannot be verified in CI. If the test still fails, save the report during the visible call window and after hanging up.

Parked test: manual phone test, outgoing call (dialing -> connection), incoming call, 3-minute call with screen minimized, hang-up, a GPT-only voice session and FM/MP3 recovery. Verify T| and GATT ACK, and that generic popups do not latch telephone mode. Use the existing private signing key for in-place installation if available; a differently signed debug APK requires uninstalling the previous package (settings and permissions must then be restored).
