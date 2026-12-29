# 1.3.64-CALL-HOLD-TEST
Recovered Java baseline: verified complete 1.3.55 QF-CALL source. Versions 1.3.56–1.3.63 were previously distributed as APK-only; this is a source reconstruction, not byte-identical to 1.3.63. Restored test MEDIA691, visible phone-window validation and window-ID lease from the later design; improved serial GATT operations and write acknowledgment. No ESP firmware changes.

Test parked: first Test telefonu, then incoming and outgoing calls lasting at least 3 minutes, switch FM/MP3 and GPT independently, end call and confirm return to source. Copy diagnostics (window lease, GATT acknowledgment, decision T|) if it fails. Do not treat paired Bluetooth or a generic popup alone as a phone call. This is a test build, not a verified vehicle release.
