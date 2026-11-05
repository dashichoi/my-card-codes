# Card expiry and stock ordering

Approved: optional fixed date/time for a batch (paste or TXT), editable per card.
Show expiry countdown and highlight the final 24 hours in the app. Expired
unused cards remain stored but are excluded from automatic pickup and available
counts. Existing cards have no expiry. Stable stock-first ordering on delivery
and inventory screens preserves explicit selection. Previously reserved orders
and delivery history are not rewritten.

- Add tests for exact deadline filtering, countdown and backup round-trip.
- Add nullable expiry via additive Room migration, preserve it in backup.
- Wire stock counts and selection to time, plus date/time picker and labels.
- Build and test using emulator only; no physical install or push requested.
