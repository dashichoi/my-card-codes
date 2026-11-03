# Template header actions

User delegated the layout choice and requested installation and cloud submission.

Decision: remove the duplicated full-preview action and bottom action bar; keep read-only inline preview. Move the explicit template save action to the top-right header and show saved/unsaved/saving state. Enable save only for changed or newly created templates. Keep confirmation, field inheritance and repository behavior unchanged. Release 1.4.2 / versionCode 17.

1. Extend overview regression: unchanged save disabled, save above tabs, completed draft enables save. Run and observe old implementation failing.
2. Replace footer XML with header action; update rendering and state propagation, remove duplicate preview handler.
3. Run full unit/device tests; inspect simulator layout, verify signature, cover-install to the specified phone without uninstall or data clearing.
4. Update release notes, commit only intended changes, fast-forward main and push Gitee; verify remote commit.
