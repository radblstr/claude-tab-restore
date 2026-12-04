<!-- Keep a Changelog guide -> https://keepachangelog.com -->

# Claude Tab Restore Changelog

## [Unreleased]

## [1.0.0] - 2026-12-04

### Added

- Reopen the Claude Code sessions of the Terminal tool window when a project opens, each resumed
  with `claude --resume` in its own tab and started during the restore
- Restore plain shell tabs and the split layout of the Terminal tool window. A restored plain
  shell tab that is not selected starts its shell when it is first selected
- Start a new Claude session in one click: the New Claude Tab action, with its own button in
  the main toolbar and an entry in the Tools menu, opens a new terminal tab in the project folder
  and runs Claude Code in it
- Every tab the plugin opens or restores is a classic terminal tab, whichever terminal engine is
  set. A Claude session started by hand in a new-terminal tab is restored as a plain shell tab
- The tabs the IDE reopens by itself at startup, and its default tab, are closed when the plugin
  restores the recorded tabs
- When the Claude Code [Beta] plugin is installed, restored sessions wait for its IDE connection,
  read from the lock file that plugin writes
- Setting for the Claude config directory, for when `CLAUDE_CONFIG_DIR` is not visible to the IDE
- Setting for the Claude command, `claude` when empty

[Unreleased]: https://github.com/radblstr/claude-tab-restore/compare/v1.0.0...HEAD
[1.0.0]: https://github.com/radblstr/claude-tab-restore/commits/v1.0.0
