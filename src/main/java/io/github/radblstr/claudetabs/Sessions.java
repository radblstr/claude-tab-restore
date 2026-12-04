// Finds the Claude Code session running in a terminal tab and starts tabs that resume one. A
// tab's session is that of a process under the tab's shell that has a session file, else of one
// named claude, read from <Claude config dir>/sessions/<pid>.json (the config dir is the plugin's
// Claude config directory setting, else CLAUDE_CONFIG_DIR, else ~/.claude). The shell is known
// only for classic terminal tabs; a new-terminal (reworked) tab counts as a plain shell tab.
// The tabs this plugin opens are classic terminal tabs with a terminal runner that the IDE does
// not save; this plugin restores them instead. The Claude Code plugin is optional: whether its
// MCP server runs is read from the lock file that plugin writes to <Claude config dir>/ide.

package io.github.radblstr.claudetabs;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.intellij.ide.plugins.PluginManagerCore;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.extensions.PluginId;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Key;
import com.intellij.terminal.frontend.toolwindow.TerminalToolWindowTab;
import com.intellij.terminal.frontend.toolwindow.TerminalToolWindowTabsManager;
import com.intellij.terminal.frontend.view.TerminalView;
import com.intellij.terminal.ui.TerminalWidget;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentManager;
import com.jediterm.terminal.ProcessTtyConnector;
import com.jediterm.terminal.TtyConnector;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.plugins.terminal.LocalTerminalDirectRunner;
import org.jetbrains.plugins.terminal.ShellTerminalWidget;
import org.jetbrains.plugins.terminal.TerminalTabState;
import org.jetbrains.plugins.terminal.TerminalToolWindowManager;
import org.jetbrains.plugins.terminal.arrangement.TerminalWorkingDirectoryManager;

final class Sessions {
    private static final Logger LOG = Logger.getInstance(Sessions.class);
    private static final String CLAUDE_PLUGIN = "com.anthropic.code.plugin";
    private static final Key<String> MISS = Key.create("claude.tab.restore.miss");
    private static final Key<String> LOOKUP_STAMP = Key.create("claude.tab.restore.lookupStamp");
    private static final Key<JsonObject> LOOKUP_TAB = Key.create("claude.tab.restore.lookupTab");
    private static final Key<Long> LOOKUP_PID = Key.create("claude.tab.restore.lookupPid");
    private static final Key<String> CWD = Key.create("claude.tab.restore.cwd");
    private static final Pattern STATUS_PREFIX = Pattern.compile("^[^\\p{L}\\p{N}\\s]+\\s+");
    private static final Pattern DRIVE_PATH = Pattern.compile("^([A-Za-z]):/(.*)$");
    private static final Pattern WSL_PATH = Pattern.compile("^//wsl[^/]*/[^/]+/(.*)$");

    // The tab object of a tab this plugin started, used until its claude process is found and for
    // its name while the session has no name set by the user
    static final Key<JsonObject> STARTED = Key.create("claude.tab.restore.started");

    // The key of a plain shell tab
    static final Key<String> PLAIN = Key.create("claude.tab.restore.plain");

    private Sessions() {}

    static Path configDir() {
        String set = PluginSettings.configDir();
        if (!set.isEmpty()) return Path.of(set);
        String cfg = System.getenv("CLAUDE_CONFIG_DIR");
        if (cfg != null && !cfg.isBlank()) return Path.of(cfg);
        return Path.of(System.getProperty("user.home"), ".claude");
    }

    // A stamp of the sessions dir: each session file's name and modification time. Claude keeps a
    // <pid>.json there only for running sessions and rewrites it as the session changes. Null
    // when the dir cannot be read.
    static String sessionsStamp() {
        try (var files = Files.list(configDir().resolve("sessions"))) {
            StringBuilder b = new StringBuilder();
            files.filter(f -> f.toString().endsWith(".json")).sorted().forEach(f -> {
                b.append(f.getFileName()).append('@');
                try {
                    b.append(Files.getLastModifiedTime(f).toMillis());
                } catch (Exception ignored) {}
                b.append(';');
            });
            return b.toString();
        } catch (Exception e) {
            return null;
        }
    }

    // As running, but reuses the tab's last result while the sessions dir stamp and the tab name
    // are unchanged and the tab's claude process (if any) is alive, as a lookup lists every
    // process on the machine.
    static JsonObject runningCached(Project project, Content c, String sessionsStamp) {
        String stamp = sessionsStamp == null ? null : sessionsStamp + '|' + baseName(c);
        if (stamp != null && stamp.equals(c.getUserData(LOOKUP_STAMP))) {
            Long pid = c.getUserData(LOOKUP_PID);
            if (pid == null || ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)) {
                return c.getUserData(LOOKUP_TAB);
            }
        }
        c.putUserData(LOOKUP_PID, null);
        JsonObject t = running(project, c);
        c.putUserData(LOOKUP_TAB, t);
        c.putUserData(LOOKUP_STAMP, stamp);
        return t;
    }

    // The tab object (id, name, cwd) of the session running in the tab, or null
    static JsonObject running(Project project, Content c) {
        try {
            ProcessTtyConnector p = shellTty(c);
            if (p == null) return null;

            // The pty process does not support toHandle(), so its handle is looked up by pid.
            long pid = p.getProcess().pid();
            ProcessHandle shell = ProcessHandle.of(pid).orElse(null);
            if (shell == null) return miss(c, "no process " + pid);
            java.util.List<ProcessHandle> under = shell.descendants().toList();
            Path dir = configDir().resolve("sessions");
            ProcessHandle claude = under.stream()
                .filter(h -> Files.exists(dir.resolve(h.pid() + ".json"))).findFirst()
                .orElse(null);
            if (claude == null) {
                claude = under.stream().filter(h -> {
                    String cmd = h.info().command().orElse("");
                    String exe = Path.of(cmd.isEmpty() ? "x" : cmd).getFileName().toString()
                        .toLowerCase(Locale.ROOT);
                    return exe.equals("claude.exe") || exe.equals("claude");
                }).findFirst().orElse(null);
            }
            if (claude == null) return miss(c, "no claude process under " + pid);
            c.putUserData(LOOKUP_PID, claude.pid());
            Path f = configDir().resolve("sessions").resolve(claude.pid() + ".json");
            if (!Files.exists(f)) return miss(c, "no " + f);
            JsonObject s = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
            String id = text(s, "sessionId");
            String cwd = text(s, "cwd");
            if (id == null || cwd == null) return miss(c, "no sessionId or cwd in " + f);
            c.putUserData(MISS, null);

            // A name Claude generates on start (nameSource other than user) is replaced by the
            // session's own name seconds later, so it is not used.
            String name = "user".equals(text(s, "nameSource")) ? text(s, "name") : null;
            JsonObject started = c.getUserData(STARTED);
            if ((name == null || name.isBlank()) && started != null) {
                name = started.get("name").getAsString();
            }
            return tab(id, name == null || name.isBlank() ? baseName(c) : name, cwd);
        } catch (Exception e) {
            return miss(c, e.toString());
        }
    }

    // Logs why a tab's session was not found, once per change of reason.
    private static JsonObject miss(Content c, String reason) {
        if (!reason.equals(c.getUserData(MISS))) {
            c.putUserData(MISS, reason);
            LOG.info("no Claude session in tab '" + c.getDisplayName() + "': " + reason);
        }
        return null;
    }

    // The tab object (plain, name, cwd) of a shell tab without a Claude session, or null when it
    // has no terminal. The key is generated once per tab and kept on it. The cwd of a classic tab
    // whose shell has not started yet (a tab starts its shell when first shown) is the dir this
    // plugin opened it in.
    static JsonObject plain(Project project, Content c) {
        TerminalWidget w = TerminalToolWindowManager.findWidgetByContent(c);
        TerminalView view = w == null ? reworkedView(project, c) : null;
        if (w == null && view == null) return null;
        String key = c.getUserData(PLAIN);
        if (key == null) {
            key = UUID.randomUUID().toString();
            c.putUserData(PLAIN, key);
        }
        String cwd = null;
        try {
            cwd = w != null ? TerminalWorkingDirectoryManager.getWorkingDirectory(w)
                : view.getCurrentDirectory();
        } catch (Exception ignored) {}
        if (cwd == null || cwd.isBlank()) cwd = c.getUserData(CWD);
        if (cwd == null || cwd.isBlank()) cwd = project.getBasePath();
        JsonObject t = new JsonObject();
        t.addProperty("plain", key);
        t.addProperty("name", baseName(c));
        t.addProperty("cwd", cwd);
        return t;
    }

    // The tab's name without the status glyph Claude puts before its title (spinner frames such as
    // "◐ ", "◑ ", or "✳ "): a leading run of characters other than letters, digits and spaces,
    // followed by whitespace
    static String baseName(Content c) {
        return STATUS_PREFIX.matcher(c.getDisplayName()).replaceFirst("");
    }

    static JsonObject tab(String id, String name, String cwd) {
        JsonObject t = new JsonObject();
        t.addProperty("id", id);
        t.addProperty("name", name);
        t.addProperty("cwd", cwd);
        return t;
    }

    // Claude keeps a session's conversation in projects/<cwd with every character other than a
    // letter or digit replaced by '-'>/<id>.jsonl; a session without one cannot be resumed.
    static boolean resumable(JsonObject tab) {
        String proj = tab.get("cwd").getAsString().replaceAll("[^A-Za-z0-9]", "-");
        Path f = configDir().resolve("projects").resolve(proj)
            .resolve(tab.get("id").getAsString() + ".jsonl");
        return Files.exists(f);
    }

    // The Claude command setting, else claude
    static String claudeCommand() {
        String set = PluginSettings.claudeCommand();
        return set.isEmpty() ? "claude" : set;
    }

    // True once the Claude Code plugin's MCP server for the project runs (it gives terminals
    // started after it CLAUDE_CODE_SSE_PORT), or when the Claude Code plugin is not loaded
    static boolean claudePortReady(Project project) {
        if (!PluginManagerCore.isLoaded(PluginId.getId(CLAUDE_PLUGIN))) return true;
        return lockFileFor(configDir().resolve("ide"), ProcessHandle.current().pid(),
            project.getBasePath());
    }

    // True when dir holds a Claude Code lock file (<port>.lock, JSON) whose pid is the given
    // process id and whose workspaceFolders hold the project folder basePath. The Claude Code
    // plugin writes the file right before it keeps the port for the terminals it starts.
    static boolean lockFileFor(Path dir, long pid, String basePath) {
        if (basePath == null) return false;
        Set<String> folders = lockFolders(basePath);
        List<Path> locks;
        try (var files = Files.list(dir)) {
            locks = files.filter(f -> f.toString().endsWith(".lock")).toList();
        } catch (Exception e) {
            return false;
        }
        for (Path f : locks) {
            try {
                JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
                JsonElement p = o.get("pid");
                JsonElement ws = o.get("workspaceFolders");
                if (p == null || p.getAsLong() != pid || ws == null || !ws.isJsonArray()) continue;
                for (JsonElement e : ws.getAsJsonArray()) {
                    if (folders.contains(e.getAsString())) return true;
                }
            } catch (Exception ignored) {}
        }
        return false;
    }

    // The forms in which the Claude Code plugin can write the folder path to a lock file: with '/'
    // separators, a Windows drive path as /mnt/<drive letter in lower case>/..., a WSL network
    // path as /...
    static Set<String> lockFolders(String path) {
        String p = path.replace('\\', '/');
        Set<String> forms = new HashSet<>(List.of(p));
        Matcher drive = DRIVE_PATH.matcher(p);
        if (drive.matches()) {
            forms.add("/mnt/" + drive.group(1).toLowerCase(Locale.ROOT) + "/" + drive.group(2));
        }
        Matcher wsl = WSL_PATH.matcher(p);
        if (wsl.matches()) forms.add("/" + wsl.group(1));
        return forms;
    }

    // Opens a classic terminal tab with the runner the IDE does not save, named name, in the dir
    // cwd, and returns it. The platform call also activates the Terminal tool window and selects
    // the tab, later when the window is not active yet. Runs on the EDT.
    static Content openTab(Project project, ContentManager cm, String name, String cwd) {
        TerminalTabState state = new TerminalTabState();
        state.myTabName = name;
        state.myWorkingDirectory = cwd;
        NotSavedRunner runner = new NotSavedRunner(project);
        TerminalToolWindowManager.getInstance(project).createNewSession(runner, state);
        for (Content c : cm.getContentsRecursively()) {
            if (TerminalToolWindowManager.getRunnerByContent(c) == runner) {
                c.putUserData(CWD, cwd);
                return c;
            }
        }
        throw new IllegalStateException("new terminal tab '" + name + "' not found");
    }

    // True when the shell of a classic tab has started, read as the tab having a tty connector
    static boolean shellStarted(Content c) {
        TerminalWidget w = TerminalToolWindowManager.findWidgetByContent(c);
        return w != null && w.getTtyConnector() != null;
    }

    // True when the tab was opened by this plugin
    static boolean isNotSaved(Content c) {
        return TerminalToolWindowManager.getRunnerByContent(c) instanceof NotSavedRunner;
    }

    // Runs a command in a classic tab; a tab whose shell has not started yet runs it once the
    // shell starts. Runs on the EDT.
    static void sendCommand(Content c, String command) {
        TerminalWidget w = TerminalToolWindowManager.findWidgetByContent(c);
        if (w == null) {
            LOG.warn("no terminal in tab '" + c.getDisplayName() + "'; command not sent");
            return;
        }
        w.sendCommandToExecute(command);
    }

    static final class NotSavedRunner extends LocalTerminalDirectRunner {
        NotSavedRunner(Project project) {
            super(project);
        }

        @Override
        public boolean isTerminalSessionPersistent() {
            return false;
        }
    }

    // The connector holding the shell process of a classic tab, or null (the reason is logged)
    private static ProcessTtyConnector shellTty(Content c) {
        TerminalWidget w = TerminalToolWindowManager.findWidgetByContent(c);
        if (w == null) {
            miss(c, "not a classic terminal tab");
            return null;
        }
        TtyConnector tty = w.getTtyConnector();
        if (tty == null) {
            miss(c, "no tty connector");
            return null;
        }
        ProcessTtyConnector p = ShellTerminalWidget.getProcessTtyConnector(tty);
        if (p == null) miss(c, "not a process tty: " + tty.getClass().getName());
        return p;
    }

    // The TerminalView of a new-terminal tab, or null for other contents
    private static TerminalView reworkedView(Project project, Content c) {
        try {
            for (TerminalToolWindowTab tab
                : TerminalToolWindowTabsManager.getInstance(project).getTabs()) {
                if (tab.getContent() == c) return tab.getView();
            }
        } catch (Exception e) {
            miss(c, "new-terminal tab lookup failed: " + e);
        }
        return null;
    }

    private static String text(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? null : e.getAsString();
    }
}
