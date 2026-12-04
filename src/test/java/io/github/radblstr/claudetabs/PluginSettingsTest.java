// Tests of the Claude config directory and Claude command settings and their settings page

package io.github.radblstr.claudetabs;

import com.intellij.openapi.ui.TextFieldWithBrowseButton;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.UIUtil;
import java.nio.file.Path;
import javax.swing.JComponent;

public class PluginSettingsTest extends BasePlatformTestCase {
    @Override
    protected void tearDown() throws Exception {
        try {
            PluginSettings.setConfigDir("");
            PluginSettings.setClaudeCommand("");
        } finally {
            super.tearDown();
        }
    }

    public void testConfigDirIsEmptyWhenUnset() {
        PluginSettings.setConfigDir("");
        assertEquals("", PluginSettings.configDir());
    }

    public void testSetConfigDirTrims() {
        PluginSettings.setConfigDir("  C:/claude-config  ");
        assertEquals("C:/claude-config", PluginSettings.configDir());
    }

    public void testBlankConfigDirClearsIt() {
        PluginSettings.setConfigDir("C:/claude-config");
        PluginSettings.setConfigDir("   ");
        assertEquals("", PluginSettings.configDir());
    }

    public void testSessionsUseConfigDirSetting() {
        PluginSettings.setConfigDir("C:/claude-config");
        assertEquals(Path.of("C:/claude-config"), Sessions.configDir());
    }

    public void testClaudeCommandIsEmptyWhenUnset() {
        PluginSettings.setClaudeCommand("");
        assertEquals("", PluginSettings.claudeCommand());
        assertEquals("claude", Sessions.claudeCommand());
    }

    public void testSetClaudeCommandTrims() {
        PluginSettings.setClaudeCommand("  claude --model opus  ");
        assertEquals("claude --model opus", PluginSettings.claudeCommand());
    }

    public void testBlankClaudeCommandClearsIt() {
        PluginSettings.setClaudeCommand("claude --model opus");
        PluginSettings.setClaudeCommand("   ");
        assertEquals("", PluginSettings.claudeCommand());
    }

    public void testSessionsUseClaudeCommandSetting() {
        PluginSettings.setClaudeCommand("\"C:/Program Files/claude/claude.exe\"");
        assertEquals("\"C:/Program Files/claude/claude.exe\"", Sessions.claudeCommand());
    }

    public void testSessionsUseDefaultsWithoutTheClaudeCodePlugin() {
        assertEquals("claude", Sessions.claudeCommand());
        assertTrue(Sessions.claudePortReady(getProject()));
    }

    public void testSettingsPage() {
        PluginSettings page = new PluginSettings();
        JComponent panel = page.createComponent();
        page.reset();
        assertFalse(page.isModified());

        TextFieldWithBrowseButton field =
            UIUtil.findComponentOfType(panel, TextFieldWithBrowseButton.class);
        assertNotNull(field);
        field.setText("C:/claude-config");
        assertTrue(page.isModified());

        page.apply();
        assertEquals("C:/claude-config", PluginSettings.configDir());
        assertFalse(page.isModified());

        field.setText("C:/other-config");
        assertTrue(page.isModified());
        page.disposeUIResources();
        assertFalse(page.isModified());
    }

    public void testSettingsPageClaudeCommand() {
        PluginSettings page = new PluginSettings();
        JComponent panel = page.createComponent();
        page.reset();
        JBTextField field = null;
        for (JBTextField f : UIUtil.findComponentsOfType(panel, JBTextField.class)) {
            if ("claude".equals(f.getEmptyText().getText())) field = f;
        }
        assertNotNull(field);
        assertEquals("", field.getText());

        field.setText(" claude --model opus ");
        assertTrue(page.isModified());
        page.apply();
        assertEquals("claude --model opus", PluginSettings.claudeCommand());
        assertFalse(page.isModified());
        page.disposeUIResources();
    }
}
