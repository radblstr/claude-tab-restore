# Security policy

## Supported versions

Only the latest release gets fixes.

## Reporting a vulnerability

Please do not open a public issue for a security problem. Report it privately through
[GitHub security advisories](https://github.com/radblstr/claude-tab-restore/security/advisories/new).

Include the plugin version, the IDE version, and the steps that show the problem.

## What the plugin touches

- It reads Claude Code's session files in `~/.claude` (or `CLAUDE_CONFIG_DIR`).
- It writes one layout file per project in the IDE configuration folder, under
  `claude-tab-restore`.
- It runs the Claude command in terminal tabs it opens.
- It makes no network connections.
