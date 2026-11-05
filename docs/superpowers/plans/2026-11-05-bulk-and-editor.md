# Import visibility, bulk inventory and per-type editor repair

Approved: expiry picker remains visible above an open keyboard in full-screen import.
Batch operations select only UNUSED cards (including expired) in the current type;
GENERATED/SHIPPED cannot be selected. Explicit per-operation confirmation names
count, scope and deadline or irreversible deletion. Cancel performs no write.
Revalidate selected IDs/type/status in one transaction; reject stale selection.
Investigate per-type template editing by regression tests before fixing.
Version 1.5.1 / code 19; no database migration. Validate in emulator, cover-install
to connected phone without uninstall/data clearing, then push Gitee master.
