// The "New Claude Tab" action: opens a new classic tab in the Terminal tool window, in the
// project dir, and runs the Claude command in it. The tab gets the runner the IDE does not save,
// as the restored Claude tabs do, and is recorded by RestoreClaudeTabs as a Claude tab once its
// claude process runs.

package io.github.radblstr.claudetabs;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentManager;

public final class NewClaudeTab extends AnAction implements DumbAware {
    private static final Logger LOG = Logger.getInstance(NewClaudeTab.class);
    private static final String TOOL_WINDOW = "Terminal";
    private static final String TAB_NAME = "Claude";

    @Override
    public ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override
    public void update(AnActionEvent e) {
        e.getPresentation().setEnabledAndVisible(e.getProject() != null);
    }

    @Override
    public void actionPerformed(AnActionEvent e) {
        Project project = e.getProject();
        if (project != null) start(project);
    }

    // Opens the tab and runs the Claude command in it. Runs on the EDT.
    static void start(Project project) {
        try {
            ToolWindow tw = ToolWindowManager.getInstance(project).getToolWindow(TOOL_WINDOW);
            if (tw == null) {
                LOG.warn("no Terminal tool window; Claude session not started");
                return;
            }
            ContentManager cm = tw.getContentManager();
            Content c = Sessions.openTab(project, cm, TAB_NAME, project.getBasePath());
            Sessions.sendCommand(c, Sessions.claudeCommand());
            cm.setSelectedContent(c, true);
            tw.activate(null);
            LOG.info("started a new Claude session tab");
        } catch (Exception ex) {
            LOG.warn("starting a new Claude session failed", ex);
        }
    }
}
