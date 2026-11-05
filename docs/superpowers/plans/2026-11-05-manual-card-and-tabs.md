# Selected type visibility, compact import and individual-card delivery

Approved by user: keep chosen type visible on delivery/inventory, avoid periodic
scroll resets, compact ~5-line import while keeping keyboard controls visible.
Also approved both entry points: choose a specific card on delivery, use this
card from inventory, and confirm marking a GENERATED inventory card shipped.

Never directly mark UNUSED as shipped. Preserve pending-order single-card
reservation per type and all history. Explicit stale/wrong-type/expired selection
must reject rather than silently deliver another card. Show confirmation before
new reservation; existing pending card is reused only for the same explicit ID.
Keep auto FIFO as default, preserve manual selection over recreation.
No schema change. Build/test, cover-install to connected phone, push Gitee master.
