# Contributing

Thanks for taking the time to help.

## Reporting a bug

Open an issue with the bug report form. The most useful things to include are:

- the IDE name and full version (**Help > About**), and the operating system
- how Claude Code is installed, and whether the Claude Code [Beta] plugin is installed
- the lines from `idea.log` (**Help > Show Log in Explorer/Finder**) that mention `claudetabs`

## Building and running

The build needs only a JDK to start Gradle.

| Task | What it does |
|---|---|
| `./gradlew buildPlugin` | builds the plugin zip into `build/distributions` |
| `./gradlew runIde` | starts a sandbox IDE with the plugin installed |
| `./gradlew runIde263` | starts a sandbox IntelliJ IDEA 2026.3 with the plugin installed |
| `./gradlew check` | runs the tests |
| `./gradlew verifyPlugin` | runs the JetBrains Plugin Verifier |

When the project is open in IntelliJ IDEA, the same tasks are available as the run
configurations *Run Plugin*, *Run Tests* and *Run Verifications*.

## Pull requests

- Keep a pull request to one change.
- Follow the style of the code around your change. Lines wrap at 100 characters.
- Add a line to the `[Unreleased]` section of `CHANGELOG.md`.
- The plugin is built against the oldest supported IDE version. Code that needs a class from a
  later version must reach it by reflection, so the plugin still loads in the older one.
- Run `./gradlew check` before you push. The Build workflow runs the same checks on the pull
  request.

## Releasing

1. Set the new version in `gradle.properties` and merge to `main`.
2. The Build workflow creates a draft release with the notes from the `[Unreleased]` section.
3. Publish the draft. The Release workflow builds the zip, attaches it to the release, and
   updates `CHANGELOG.md` and `updatePlugins.xml` on `main`. A pre-release only gets the zip
   attached.
4. The Release workflow pushes to `main`, so a branch protection rule on `main` must allow the
   GitHub Actions bot to push.
