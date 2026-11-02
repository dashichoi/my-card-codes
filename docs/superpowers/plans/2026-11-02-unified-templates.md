# Unified templates implementation plan

**Goal:** One shared template with per-field overrides, preserving all existing data.
**Architecture:** Store a reserved shared row in card_templates and three explicit inheritance flags on type rows. Resolve fields centrally for preview and delivery. Existing rows retain independent values; new types inherit once a shared template exists.
**Stack:** Existing Kotlin/XML, Room, Material Components; no new dependencies.

## Constraints
- Never uninstall, clear data, force downgrade, or replace signing keys.
- Existing templates and historical delivery snapshots remain unchanged on upgrade.
- Shared-template setup requires selecting a source; connecting existing types requires explicit confirmation with differences visible.
- Independent empty optional fields mean empty, not inherited.
- Backups preserve shared row and inheritance flags; legacy backups remain independent.

## Tasks (inline execution)
- [x] Add failing resolver/backup tests for partial inheritance, empty overrides, legacy rows, and shared-row round-trip.
- [x] Add inheritance flags and additive Room 4→5 migration, central resolver, repository transactions and backup v5 support.
- [x] Replace template editor with shared editor / type settings list, field switches, source selection, effective preview, save/error/unsaved states.
- [x] Run unit tests and release build; compare APK and installed certificate. Verify migration/schema and UI without modifying existing user templates.
- [x] Report verified results and any remaining device checks.
