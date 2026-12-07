# Claude Tab Restore

[![Build](https://github.com/radblstr/claude-tab-restore/actions/workflows/build.yml/badge.svg)](https://github.com/radblstr/claude-tab-restore/actions/workflows/build.yml)
[![JetBrains Marketplace](https://img.shields.io/jetbrains/plugin/v/36808)](https://plugins.jetbrains.com/plugin/36808-claude-tab-restore)
[![Downloads](https://img.shields.io/jetbrains/plugin/d/36808)](https://plugins.jetbrains.com/plugin/36808-claude-tab-restore)
[![Release](https://img.shields.io/github/v/release/radblstr/claude-tab-restore)](https://github.com/radblstr/claude-tab-restore/releases/latest)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

A plugin for PyCharm and other JetBrains IDEs that keeps your
[Claude Code](https://code.claude.com/docs/en/overview) terminal sessions across IDE restarts and
adds a one-click button that starts a new one.

## What it does

- **Restores Claude sessions.** When a project opens, the plugin reopens the Claude Code sessions
  that were running in the Terminal tool window. Each one is resumed in its own tab with
  `claude --resume <session id>`, in the folder it was running in.
- **Restores the rest of the terminal.** Plain shell tabs and the split layout of the Terminal
  tool window come back too.
- **Uses the classic terminal.** The plugin opens and restores tabs in the classic terminal,
  whichever terminal engine is set in the IDE (see [Terminal types](#terminal-types)).
- **Starts a new session in one click.** The plugin's **New Claude Tab** button (the Claude
  mark with a plus in the lower right corner) in the main toolbar opens a new terminal tab in the
  project folder and runs Claude Code in it.

## Why

In the 2026.3 IDEs the terminal header no longer shows the agent launcher that earlier versions
had, and the toolbar button of the Claude Code [Beta] plugin is reported to do nothing
([anthropics/claude-code#111147](https://github.com/anthropics/claude-code/issues/111147)). That
leaves typing `claude` by hand as the only way to start a session, and the IDE does not bring
running sessions back after a restart. This plugin covers both.

## Requirements

- A JetBrains IDE, version 2026.1 or later, with the bundled Terminal plugin enabled
- The Claude Code command-line tool, installed so that `claude` runs in the IDE terminal
- Optional: the Claude Code [Beta] plugin. When it is installed, the plugin waits for its IDE
  connection before it resumes sessions.

## Install

### From JetBrains Marketplace (recommended)

1. Open **Settings > Plugins** and go to the **Marketplace** tab.
2. Search for **Claude Tab Restore** and click **Install**.
3. Restart the IDE.

The plugin's page is
[plugins.jetbrains.com/plugin/36808-claude-tab-restore](https://plugins.jetbrains.com/plugin/36808-claude-tab-restore).

### From the plugin repository

The IDE also finds new versions by itself this way.

1. Open **Settings > Plugins**, click the gear icon and choose **Manage Plugin Repositories**.
2. Add this address:

   ```
   https://raw.githubusercontent.com/radblstr/claude-tab-restore/main/updatePlugins.xml
   ```

3. On the **Marketplace** tab, search for **Claude Tab Restore** and click **Install**.
4. Restart the IDE.

### From a file

1. Download `claude-tab-restore-<version>.zip` from the
   [latest release](https://github.com/radblstr/claude-tab-restore/releases/latest).
2. Open **Settings > Plugins**, click the gear icon and choose **Install Plugin from Disk**.
3. Pick the zip and restart the IDE.

The 2026.3 IDEs show a *Cannot update plugin* warning for a plugin installed from a file, because
they do not know where its updates come from. To stop it, add the repository address above, then
open the plugin on the **Installed** tab and set **Additional info > Updates from** to that
repository.

## Use

- Click the **New Claude Tab** button (the Claude mark with a plus in the lower right
  corner) at the top right of the main toolbar, or choose **Tools > New Claude Tab**, to start a
  new Claude session.
- Work as usual. Every few seconds the plugin records which terminal tabs are open, which Claude
  session each one runs and how the Terminal tool window is split.
- Close or restart the IDE. When the project opens again, the tabs and sessions come back.

### The New Claude Tab button

The button belongs to this plugin and is shown whenever a project is open, whether or not the
Claude Code [Beta] plugin is installed. This plugin does not change the Claude Code plugin's own
button. The New Claude Tab action has no shortcut by default; to give it one, open
**Settings > Keymap** and search for **New Claude Tab**.

## How it works

- A terminal tab counts as a Claude tab when a Claude Code process runs under its shell. The plugin
  reads that session's id and folder from Claude Code's own session files in `~/.claude`
  (or `CLAUDE_CONFIG_DIR`, or the folder set as **Claude config directory** in the settings).
- The recorded layout is one JSON file per project in the IDE configuration folder, under
  `claude-tab-restore`.
- A session is resumed only when Claude Code still has its conversation on disk.
- Restored tabs are classic terminal tabs (see [Terminal types](#terminal-types)). A classic tab
  starts its shell only once it is shown, so after a restore the plugin selects each Claude tab in
  turn until its shell has started and runs the resume command, then selects the tabs that were selected before. A plain
  shell tab that is not selected starts its shell when you first select it.
- The IDE does not save the tabs the plugin opens. Tabs you open yourself are saved by the IDE as
  usual and reopened by it at startup; the plugin closes those copies, and the IDE's default tab,
  when it restores the recorded tabs.
- With the Claude Code plugin installed, the plugin waits up to 30 seconds for the lock file that
  plugin writes for this IDE and project to the `ide` folder of the Claude config directory.
- The plugin sends nothing over the network and stores nothing outside those files.

### Terminal types

Every tab the plugin opens is a classic terminal tab, whichever terminal engine is set in the IDE,
and that covers the New Claude Tab button and every tab the plugin restores. A tab that you opened
yourself comes back after a restart as shown below, so all restored tabs are classic tabs,
including the ones that were new-terminal tabs before.

| Tab before the restart | After the restart |
|---|---|
| Classic tab, plain shell | Classic shell tab with the same name and folder |
| Classic tab running Claude Code | Classic tab that resumes the session |
| New-terminal tab, plain shell | Classic shell tab with the same name and folder |
| New-terminal tab running Claude Code | Classic shell tab; the Claude session is not resumed |

## Compatibility and limits

- Developed and used on Windows with PyCharm 2026.1 through 2026.3. Other JetBrains IDEs,
  macOS and Linux have not been tested. If you use it on macOS, Linux or another JetBrains IDE,
  reports of what works and what doesn't are welcome, as an issue or a pull request.
- A Claude session is found by a process under the tab's shell that has a Claude Code session
  file, or else one named `claude` or `claude.exe`. A tab whose session cannot be found is
  restored as a plain shell tab.
- The IDE's public API does not expose the shell process of a new-terminal tab, so the plugin
  cannot tell which Claude session runs in it (see [Terminal types](#terminal-types)). Sessions
  started with the New Claude Tab button are not affected.
- The Claude command is sent to the terminal exactly as written: the
  **Settings > Tools > Claude Tab Restore > Claude command** setting, else `claude`. The Claude
  Code plugin's own *Claude command* setting is not read. A command that is a path containing
  spaces must be quoted the way your shell needs.
- The plugin reads `CLAUDE_CONFIG_DIR` from the IDE's own environment. When it is set only in a
  shell profile or in the terminal's environment settings, set
  **Settings > Tools > Claude Tab Restore > Claude config directory** to the same folder. Tabs
  that use different config directories at the same time are not supported. When the Claude
  Code plugin's own *Claude config directory* setting is set, set this one to the same folder,
  or restored sessions start only after the 30 second wait.
- The plugin uses only public IDE and Terminal plugin API, some of it marked experimental:
  reading the folder of a new-terminal tab and the data key used to split the Terminal tool
  window. Splitting uses the IDE's own split actions and reads the split layout from its Swing
  components. A future IDE version can break them. When that happens the plugin logs a warning
  in `idea.log` and leaves the terminal as the IDE restored it. The build fails when the
  JetBrains Plugin Verifier finds internal API usage.

## Build from source

The build needs only a JDK to start Gradle. The Gradle wrapper downloads everything else.

```
./gradlew buildPlugin
```

The plugin zip is written to `build/distributions`. Other useful tasks:

| Task | What it does |
|---|---|
| `./gradlew runIde` | starts a sandbox IDE with the plugin installed |
| `./gradlew check` | runs the tests |
| `./gradlew verifyPlugin` | runs the JetBrains Plugin Verifier |

## Contributing

Bug reports and pull requests are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md). Changes are
listed in [CHANGELOG.md](CHANGELOG.md).

## License

[MIT](LICENSE)

This is an independent project. It is not affiliated with or endorsed by Anthropic or JetBrains.
Claude is a trademark of Anthropic. PyCharm and JetBrains are trademarks of JetBrains s.r.o.

The Claude mark in the plugin's icons belongs to Anthropic and is not covered by this project's
license. The save and restore symbols in the plugin icon are from
[Lucide](https://lucide.dev), used under the ISC license.
