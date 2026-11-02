# Safe template editing implementation plan

Approved design: show rendered read-only sample text on the settings page; edit only through an explicit full-screen editor. Replace four ambiguous insertion buttons with an explanatory picker. Completing editing updates the page draft only; saving the template remains explicit. Cancel/back with changes requires discard confirmation. Following types offer an explicit switch to independent settings, not an editable body.

Keep the existing checkout and all prior uncommitted changes. Do not alter database schema or existing templates. Build 1.4.1 / versionCode 16. Do not install on the real phone without a request.

1. Add instrumented regression checks for read-only overview, explicit editor, cancel/complete, picker descriptions, selection insertion, and draft preservation.
2. Add a full-screen DialogFragment with saved draft state and fragment-result completion. Keep cancellation separate from page draft changes.
3. Replace inline body input and token row with sample preview and explicit edit action; refresh sample when link/disclaimer changes. Keep inherited raw values intact.
4. Run unit tests, emulator regressions and release build, inspect screenshots, verify signing. Report the built result without claiming installation.
