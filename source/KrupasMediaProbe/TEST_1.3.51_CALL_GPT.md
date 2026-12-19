# 1.3.51 CALL GPT – test build based on 1.3.50
- Restore GPT:ON (5 s refresh), remove GPT branch SOURCE:OFF/CLEAR:ALL, keep brand heartbeat.
- Prioritize independently confirmed phone calls over GPT; exclude ChatGPT from phone notification candidates.
- Keep existing phone phase/identity handling and FM freshness policy; no firmware or CAN modifications.
- Test parked: cold boot and wake, FM metadata without opening NavRadio; GPT voice entry/exit and line 1/3; incoming/outgoing HFP calls including while GPT is active; caller name/number when available; end call restores current source; BLE reconnect during either overlay.
- If phone is still blank, collect CALL DECISION, CALL TRACE, AUDIO, QF OEM, LAST TX and run existing phone test. Actual OEM call evidence and GPT rendering depend on K706 and installed ESP firmware; this is not a hardware-verified fix.
