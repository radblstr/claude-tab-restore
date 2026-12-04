// Tests of when the New Claude Tab action is shown

package io.github.radblstr.claudetabs;

import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.DataContext;
import com.intellij.openapi.actionSystem.impl.SimpleDataContext;
import com.intellij.testFramework.TestActionEvent;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;

public class NewClaudeTabTest extends BasePlatformTestCase {
    public void testShownWithAProject() {
        AnActionEvent e = update(SimpleDataContext.getProjectContext(getProject()));
        assertTrue(e.getPresentation().isVisible());
        assertTrue(e.getPresentation().isEnabled());
    }

    public void testHiddenWithoutAProject() {
        AnActionEvent e = update(DataContext.EMPTY_CONTEXT);
        assertFalse(e.getPresentation().isVisible());
        assertFalse(e.getPresentation().isEnabled());
    }

    private static AnActionEvent update(DataContext context) {
        NewClaudeTab action = new NewClaudeTab();
        AnActionEvent e = TestActionEvent.createTestEvent(action, context);
        action.update(e);
        return e;
    }
}
