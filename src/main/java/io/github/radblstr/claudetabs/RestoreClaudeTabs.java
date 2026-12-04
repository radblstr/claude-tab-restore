// When a project opens: reopens the Claude tabs recorded for it (TabLayout), each a classic shell
// tab running <claude command> --resume <session id>, and the plain shell tabs, and splits them
// as recorded. The tabs the IDE itself opens at startup (copies of the tabs it saved, or its
// default tab) are closed then. A classic tab starts its shell only once it is shown, so each
// Claude tab is selected in turn until its shell has started. From then on it records all terminal tabs and their layout every
// RECORD_SEC seconds while the project is open, so the latest state survives the IDE being
// killed; recording stops when the project or IDE starts closing, as their tabs close then.

package io.github.radblstr.claudetabs;

import com.google.gson.JsonObject;
import com.intellij.ide.AppLifecycleListener;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectManager;
import com.intellij.openapi.project.ProjectManagerListener;
import com.intellij.openapi.startup.ProjectActivity;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.Key;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentManager;
import com.intellij.util.concurrency.AppExecutorUtil;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import kotlin.Unit;
import kotlin.coroutines.Continuation;

public final class RestoreClaudeTabs implements ProjectActivity {
    private static final Logger LOG = Logger.getInstance(RestoreClaudeTabs.class);
    private static final String TOOL_WINDOW = "Terminal";
    private static final long PORT_WAIT_MS = 30000;
    private static final long STARTUP_WAIT_MS = 10000;
    private static final long SHELL_WAIT_MS = 10000;
    private static final long RECORD_SEC = 3;
    private static final Key<Boolean> SEEN = Key.create("claude.tab.restore.seen");

    @Override
    public Object execute(Project project, Continuation<? super Unit> continuation) {
        AtomicBoolean closing = new AtomicBoolean();
        var bus = ApplicationManager.getApplication().getMessageBus().connect(project);
        bus.subscribe(AppLifecycleListener.TOPIC, new AppLifecycleListener() {
            @Override
            public void appWillBeClosed(boolean isRestart) {
                closing.set(true);
            }
        });
        bus.subscribe(ProjectManager.TOPIC, new ProjectManagerListener() {
            @Override
            public void projectClosingBeforeSave(Project p) {
                if (p == project) closing.set(true);
            }
        });
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            boolean hadTabs = restore(project);
            if (project.isDisposed()) return;

            // An empty layout is written only once terminal tabs were seen in this run (or none
            // were recorded), so a Terminal tool window not yet opened does not erase the recorded
            // tabs.
            AtomicBoolean allowEmpty = new AtomicBoolean(!hadTabs);
            String[] last = new String[1];
            ScheduledFuture<?> task = AppExecutorUtil.getAppScheduledExecutorService()
                .scheduleWithFixedDelay(() -> record(project, closing, allowEmpty, last),
                    RECORD_SEC, RECORD_SEC, TimeUnit.SECONDS);
            Disposer.register(project, () -> task.cancel(false));
        });
        return Unit.INSTANCE;
    }

    // Returns true when tabs were recorded for the project, or when restoring failed.
    private static boolean restore(Project project) {
        try {
            JsonObject layout = TabLayout.read(project);
            List<JsonObject> recorded = TabLayout.tabs(layout);
            LOG.info(recorded.size() + " Claude tab(s) recorded in " + TabLayout.file(project));
            List<JsonObject> tabs = new ArrayList<>();
            boolean claude = false;
            for (JsonObject t : recorded) {
                if (!t.has("id")) {
                    tabs.add(t);
                } else if (Sessions.resumable(t)) {
                    tabs.add(t);
                    claude = true;
                } else {
                    LOG.info("skipping Claude tab with no conversation: " + t.get("id"));
                }
            }
            if (tabs.isEmpty()) return !recorded.isEmpty();
            List<Content> startup = startupTabs(project);
            if (startup == null) return true;

            // Terminals started after the Claude Code plugin's MCP server get its port.
            long end = System.currentTimeMillis() + PORT_WAIT_MS;
            while (claude && !Sessions.claudePortReady(project)) {
                if (project.isDisposed()) return true;
                if (System.currentTimeMillis() > end) {
                    LOG.warn("Claude Code port not ready; starting tabs without it");
                    break;
                }
                Thread.sleep(200);
            }
            String cmd = Sessions.claudeCommand();
            ApplicationManager.getApplication().invokeAndWait(() -> {
                if (!project.isDisposed()) open(project, layout, tabs, cmd, startup);
            });
            return true;
        } catch (Exception e) {
            LOG.warn("restoring Claude tabs failed", e);
            return true;
        }
    }

    // The tabs the IDE itself opens in the Terminal tool window at startup, other than this
    // plugin's: the classic tabs it saved (opened as the window's content is created), else the
    // new-terminal tabs it saved (opened when the window is first shown, in 2026.1 once the
    // terminal backend replies), else its default tab (opened when the window shows empty). The
    // window is shown, and the tabs are read once it has one, or after STARTUP_WAIT_MS. Null when
    // there is no Terminal tool window.
    private static List<Content> startupTabs(Project project) throws InterruptedException {
        AtomicReference<ContentManager> cm = new AtomicReference<>();
        ApplicationManager.getApplication().invokeAndWait(() -> {
            if (project.isDisposed()) return;
            ToolWindow tw = ToolWindowManager.getInstance(project).getToolWindow(TOOL_WINDOW);
            if (tw == null) return;
            cm.set(tw.getContentManager());
            if (!tw.isVisible()) tw.show();
        });
        if (cm.get() == null) {
            LOG.warn("no Terminal tool window; Claude tabs not restored");
            return null;
        }
        List<Content> startup = new ArrayList<>();
        long end = System.currentTimeMillis() + STARTUP_WAIT_MS;
        while (true) {
            AtomicBoolean any = new AtomicBoolean();
            ApplicationManager.getApplication().invokeAndWait(() -> {
                if (project.isDisposed()) return;
                startup.clear();
                for (Content c : cm.get().getContentsRecursively()) {
                    any.set(true);
                    if (!Sessions.isNotSaved(c)) startup.add(c);
                }
            });
            if (any.get() || project.isDisposed() || System.currentTimeMillis() > end) break;
            Thread.sleep(200);
        }
        return startup;
    }

    // Opens the recorded tabs, then closes the IDE's startup tabs, starts the Claude tabs (start)
    // and splits the recorded tabs. Runs on the EDT.
    private static void open(Project project, JsonObject layout, List<JsonObject> tabs,
                             String cmd, List<Content> startup) {
        try {
            ToolWindow tw = ToolWindowManager.getInstance(project).getToolWindow(TOOL_WINDOW);
            if (tw == null) {
                LOG.warn("no Terminal tool window; Claude tabs not restored");
                return;
            }
            ContentManager cm = tw.getContentManager();

            // The startup tabs are copies of recorded tabs or the default tab. Their names are
            // cleared so that the recorded tabs keep theirs, and they are closed once the recorded
            // tabs are selected. Tabs opened after them were opened by the user and are kept.
            Map<Content, String> names = new HashMap<>();
            for (Content c : startup) {
                names.put(c, c.getDisplayName());
                c.setDisplayName("");
            }
            Map<Content, String> ids = new HashMap<>();
            List<Content> claude = new ArrayList<>();
            for (JsonObject t : tabs) {
                Content c = Sessions.openTab(project, cm, t.get("name").getAsString(),
                    t.get("cwd").getAsString());
                if (t.has("id")) {
                    claude.add(c);
                    c.putUserData(Sessions.STARTED, t);
                    Sessions.sendCommand(c, cmd + " --resume " + t.get("id").getAsString());
                } else {
                    c.putUserData(Sessions.PLAIN, t.get("plain").getAsString());
                }
                ids.put(c, TabLayout.key(t));
            }

            // The split actions run only on a pane that is showing. The platform selects each
            // new tab once the window is active; the startup tabs are closed and the layout is
            // applied after those selections, as a runnable given to activate runs after the ones
            // given before it.
            tw.activate(() -> {
                try {
                    if (project.isDisposed()) return;
                    for (Content c : startup) {
                        ContentManager owner = c.getManager();
                        if (owner == null) continue;
                        LOG.info("closing terminal tab the IDE opened at startup: "
                            + names.get(c));
                        owner.removeContent(c, true);
                    }
                    ApplicationManager.getApplication().executeOnPooledThread(
                        () -> start(project, tw, layout, ids, claude));
                } catch (Exception e) {
                    LOG.warn("opening Claude tabs failed", e);
                }
            });
        } catch (Exception e) {
            LOG.warn("opening Claude tabs failed", e);
        }
    }

    // Selects each Claude tab in turn until its shell has started, or for SHELL_WAIT_MS, so that
    // the shell runs the queued resume command, then splits the recorded tabs and selects them
    // as recorded. Runs off the EDT.
    private static void start(Project project, ToolWindow tw, JsonObject layout,
                              Map<Content, String> ids, List<Content> claude) {
        try {
            LOG.info("starting " + claude.size() + " Claude tab(s)");
            for (Content c : claude) {
                long end = System.currentTimeMillis() + SHELL_WAIT_MS;
                AtomicBoolean done = new AtomicBoolean();
                while (true) {
                    ApplicationManager.getApplication().invokeAndWait(() -> {
                        ContentManager owner = c.getManager();
                        if (project.isDisposed() || owner == null || Sessions.shellStarted(c)) {
                            done.set(true);
                        } else if (owner.getSelectedContent() != c) {
                            owner.setSelectedContent(c, false);
                        }
                    });
                    if (done.get()) {
                        LOG.info("shell of terminal tab '" + c.getDisplayName() + "' started");
                        break;
                    }
                    if (System.currentTimeMillis() > end) {
                        LOG.warn("shell of terminal tab '" + c.getDisplayName()
                            + "' not started; its Claude session starts when it is selected");
                        break;
                    }
                    Thread.sleep(100);
                }
            }
            ApplicationManager.getApplication().invokeAndWait(() -> {
                if (project.isDisposed()) return;
                try {
                    TabLayout.apply(tw, layout, ids);
                    LOG.info("restored " + ids.size() + " terminal tab(s)");
                } catch (Exception e) {
                    LOG.warn("opening Claude tabs failed", e);
                }
            });
        } catch (Exception e) {
            LOG.warn("opening Claude tabs failed", e);
        }
    }

    private static void record(Project project, AtomicBoolean closing, AtomicBoolean allowEmpty,
                               String[] last) {
        try {
            if (closing.get() || project.isDisposed()) return;
            AtomicReference<TabLayout.Snap> snap = new AtomicReference<>();
            ApplicationManager.getApplication().invokeAndWait(() -> {
                try {
                    if (project.isDisposed()) return;
                    ToolWindow tw =
                        ToolWindowManager.getInstance(project).getToolWindow(TOOL_WINDOW);
                    if (tw == null || tw.getContentManagerIfCreated() == null) return;
                    snap.set(TabLayout.snapshot(tw));
                } catch (Exception e) {
                    LOG.warn("reading terminal split layout failed", e);
                }
            }, ModalityState.any());
            if (snap.get() == null || closing.get()) return;

            Map<Content, JsonObject> tabs = new HashMap<>();
            String stamp = Sessions.sessionsStamp();
            for (Content c : TabLayout.contents(snap.get())) {
                JsonObject t = Sessions.runningCached(project, c, stamp);
                if (t != null) {
                    c.putUserData(SEEN, true);
                } else if (c.getUserData(SEEN) == null) {
                    t = c.getUserData(Sessions.STARTED);
                }
                if (t == null) t = Sessions.plain(project, c);
                if (t == null) continue;
                tabs.put(c, t);
            }

            if (tabs.isEmpty() && !allowEmpty.get()) return;
            if (!tabs.isEmpty()) allowEmpty.set(true);
            JsonObject node = tabs.isEmpty() ? new JsonObject()
                : TabLayout.toJson(snap.get(), tabs);
            String json = node.toString();
            if (json.equals(last[0]) || closing.get()) return;
            TabLayout.write(project, node);
            last[0] = json;
            LOG.info("recorded " + tabs.size() + " terminal tab(s): " + json);
        } catch (Exception e) {
            LOG.warn("recording Claude tabs failed", e);
        }
    }
}
