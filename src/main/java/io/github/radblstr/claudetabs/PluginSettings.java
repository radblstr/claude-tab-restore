// The plugin's settings, kept in the IDE's application properties, and their page under
// Settings > Tools > Claude Tab Restore

package io.github.radblstr.claudetabs;

import com.intellij.ide.util.PropertiesComponent;
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory;
import com.intellij.openapi.options.Configurable;
import com.intellij.openapi.ui.TextFieldWithBrowseButton;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.FormBuilder;
import com.intellij.util.ui.UIUtil;
import javax.swing.JComponent;

public final class PluginSettings implements Configurable {
    private static final String CONFIG_DIR = "io.github.radblstr.claudetabs.claudeConfigDir";
    private static final String CLAUDE_COMMAND = "io.github.radblstr.claudetabs.claudeCommand";
    private TextFieldWithBrowseButton configDirField;
    private JBTextField claudeCommandField;

    // The Claude config dir set on the settings page, trimmed; empty when unset
    static String configDir() {
        return PropertiesComponent.getInstance().getValue(CONFIG_DIR, "").trim();
    }

    // A blank value removes the setting.
    static void setConfigDir(String value) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty()) {
            PropertiesComponent.getInstance().unsetValue(CONFIG_DIR);
        } else {
            PropertiesComponent.getInstance().setValue(CONFIG_DIR, v);
        }
    }

    // The Claude command set on the settings page, trimmed; empty when unset
    static String claudeCommand() {
        return PropertiesComponent.getInstance().getValue(CLAUDE_COMMAND, "").trim();
    }

    // A blank value removes the setting.
    static void setClaudeCommand(String value) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty()) {
            PropertiesComponent.getInstance().unsetValue(CLAUDE_COMMAND);
        } else {
            PropertiesComponent.getInstance().setValue(CLAUDE_COMMAND, v);
        }
    }

    @Override
    public String getDisplayName() {
        return "Claude Tab Restore";
    }

    @Override
    public JComponent createComponent() {
        configDirField = new TextFieldWithBrowseButton();
        configDirField.addBrowseFolderListener(null,
            FileChooserDescriptorFactory.createSingleFolderDescriptor()
                .withTitle("Claude Config Directory"));
        JBLabel configDirHint = new JBLabel(
            "<html>Where Claude Code keeps its sessions. Leave empty to use CLAUDE_CONFIG_DIR,"
            + " else ~/.claude.<br>This only tells the plugin where to look; it does not change"
            + " where Claude Code writes.</html>");
        configDirHint.setForeground(UIUtil.getContextHelpForeground());
        claudeCommandField = new JBTextField();
        claudeCommandField.getEmptyText().setText("claude");
        JBLabel claudeCommandHint = new JBLabel(
            "<html>The command that starts Claude Code in a terminal tab. Leave empty to use"
            + " claude.<br>It is sent to the terminal as written, so a path containing spaces"
            + " must be quoted the way the shell needs.</html>");
        claudeCommandHint.setForeground(UIUtil.getContextHelpForeground());
        return FormBuilder.createFormBuilder()
            .addLabeledComponent("Claude config directory:", configDirField)
            .addComponent(configDirHint)
            .addLabeledComponent("Claude command:", claudeCommandField)
            .addComponent(claudeCommandHint)
            .addComponentFillVertically(new javax.swing.JPanel(), 0)
            .getPanel();
    }

    @Override
    public boolean isModified() {
        return configDirField != null && !configDirField.getText().trim().equals(configDir())
            || claudeCommandField != null
            && !claudeCommandField.getText().trim().equals(claudeCommand());
    }

    @Override
    public void apply() {
        if (configDirField != null) setConfigDir(configDirField.getText());
        if (claudeCommandField != null) setClaudeCommand(claudeCommandField.getText());
    }

    @Override
    public void reset() {
        if (configDirField != null) configDirField.setText(configDir());
        if (claudeCommandField != null) claudeCommandField.setText(claudeCommand());
    }

    @Override
    public void disposeUIResources() {
        configDirField = null;
        claudeCommandField = null;
    }
}
