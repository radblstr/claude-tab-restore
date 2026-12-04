// The Claude tabs of the Terminal tool window and their split layout, kept in a file per project
// in the IDE config dir (claude-tab-restore/<project location hash>.json). A layout is a tree: a
// split node has mode (HORIZONTAL_SPLIT side by side, VERTICAL_SPLIT stacked), proportion, first
// and second; a pane node has tabs (in order) and selected (tab key or null). A Claude tab object
// has id (session id), name, cwd; a plain shell tab object has plain (a generated key), name, cwd.
// Plain tabs are kept too because the IDE saves no terminal tabs while the window is split.
// The layout is read from the Splitter components between the panes' content managers, and is
// rebuilt with the IDE's own TW.SplitAndMoveRight / TW.SplitAndMoveDown actions.

package io.github.radblstr.claudetabs;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.intellij.openapi.actionSystem.ActionManager;
import com.intellij.openapi.actionSystem.ActionPlaces;
import com.intellij.openapi.actionSystem.ActionUiKind;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.actionSystem.DataContext;
import com.intellij.openapi.actionSystem.PlatformCoreDataKeys;
import com.intellij.openapi.actionSystem.PlatformDataKeys;
import com.intellij.openapi.actionSystem.ex.ActionUtil;
import com.intellij.openapi.actionSystem.impl.SimpleDataContext;
import com.intellij.openapi.application.PathManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Splitter;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentManager;
import java.awt.Component;
import java.awt.Container;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.SwingUtilities;

final class TabLayout {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    sealed interface Snap permits Pane, Split {}

    record Pane(List<Content> tabs, Content selected) implements Snap {}

    record Split(String mode, float proportion, Snap first, Snap second) implements Snap {}

    private TabLayout() {}

    static JsonObject read(Project project) throws Exception {
        Path file = file(project);
        if (!Files.exists(file)) return null;
        JsonElement node = JsonParser.parseString(Files.readString(file));
        return node.isJsonObject() && node.getAsJsonObject().size() > 0
            ? node.getAsJsonObject() : null;
    }

    static void write(Project project, JsonObject node) throws Exception {
        Path file = file(project);
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(tmp, GSON.toJson(node));
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    // The tab objects of a layout, in pane order.
    static List<JsonObject> tabs(JsonObject node) {
        List<JsonObject> tabs = new ArrayList<>();
        if (node != null) collect(node, tabs);
        return tabs;
    }

    // Moves each tab in ids into its recorded pane, splitting the panes as recorded. Tabs not in
    // the layout stay in the first pane. Runs on the EDT.
    static void apply(ToolWindow tw, JsonObject node, Map<Content, String> ids) throws Exception {
        place(tw, tw.getContentManager(), node, ids);
    }

    // Runs on the EDT; the tabs are resolved off it by toJson.
    static Snap snapshot(ToolWindow tw) throws Exception {
        Set<ContentManager> panes = new LinkedHashSet<>();
        for (Content c : tw.getContentManager().getContentsRecursively()) {
            if (c.getManager() != null) panes.add(c.getManager());
        }
        if (panes.isEmpty()) return new Pane(List.of(), null);
        if (panes.size() == 1) return pane(panes.iterator().next());

        // The root of the split tree is the innermost component holding every pane.
        Component root = panes.iterator().next().getComponent();
        while (!holdsAll(root, panes)) {
            root = root.getParent();
            if (root == null) throw new IllegalStateException("panes have no common parent");
        }
        return snap(root, panes);
    }

    // tabs maps each Claude or plain shell tab to its tab object; other tabs are left out.
    static JsonObject toJson(Snap s, Map<Content, JsonObject> tabs) {
        JsonObject node = new JsonObject();
        if (s instanceof Split sp) {
            node.addProperty("mode", sp.mode());
            node.addProperty("proportion", sp.proportion());
            node.add("first", toJson(sp.first(), tabs));
            node.add("second", toJson(sp.second(), tabs));
            return node;
        }
        Pane p = (Pane) s;
        JsonArray list = new JsonArray();
        String selected = null;
        for (Content c : p.tabs()) {
            JsonObject t = tabs.get(c);
            if (t == null) continue;
            list.add(t);
            if (c == p.selected()) selected = key(t);
        }
        node.add("tabs", list);
        node.addProperty("selected", selected);
        return node;
    }

    static List<Content> contents(Snap s) {
        if (s instanceof Split sp) {
            List<Content> all = new ArrayList<>(contents(sp.first()));
            all.addAll(contents(sp.second()));
            return all;
        }
        return ((Pane) s).tabs();
    }

    // The session id of a Claude tab, else the plain tab key.
    static String key(JsonObject t) {
        return t.has("id") ? t.get("id").getAsString() : t.get("plain").getAsString();
    }

    static Path file(Project project) {
        return Path.of(PathManager.getConfigPath(), "claude-tab-restore",
            project.getLocationHash() + ".json");
    }

    private static void place(ToolWindow tw, ContentManager cm, JsonObject node,
                              Map<Content, String> ids) throws Exception {
        if (node.has("tabs")) {
            JsonElement sel = node.get("selected");
            if (sel == null || sel.isJsonNull()) return;
            for (Content c : cm.getContents()) {
                if (sel.getAsString().equals(ids.get(c))) cm.setSelectedContent(c, false);
            }
            return;
        }

        // A side whose recorded tabs are all gone is dropped.
        JsonObject first = node.getAsJsonObject("first");
        JsonObject second = node.getAsJsonObject("second");
        Set<String> secondIds = new HashSet<>();
        for (JsonObject t : tabs(second)) secondIds.add(key(t));
        List<Content> moved = new ArrayList<>();
        for (Content c : cm.getContents()) {
            if (secondIds.contains(ids.get(c))) moved.add(c);
        }
        if (moved.isEmpty()) {
            place(tw, cm, first, ids);
            return;
        }
        if (moved.size() == cm.getContentCount()) {
            place(tw, cm, second, ids);
            return;
        }
        Content stays = null;
        for (Content c : cm.getContents()) {
            if (!moved.contains(c)) stays = c;
        }

        // The split action puts the given tab in a new second pane and all others in a new first
        // pane; the remaining second-pane tabs are then moved as the platform moves them.
        boolean vertical = "VERTICAL_SPLIT".equals(node.get("mode").getAsString());
        split(tw, cm, moved.get(0), vertical ? "TW.SplitAndMoveDown" : "TW.SplitAndMoveRight");
        ContentManager cm1 = stays.getManager();
        ContentManager cm2 = moved.get(0).getManager();
        if (cm1 == null || cm2 == null || cm1 == cm2 || cm2 == cm) {
            throw new IllegalStateException("split action did not split the pane");
        }
        for (Content c : moved.subList(1, moved.size())) move(c, cm2);
        splitter(cm1, cm2).setProportion(node.get("proportion").getAsFloat());
        place(tw, cm1, first, ids);
        place(tw, cm2, second, ids);
    }

    // Runs the IDE's split action on the tab c of the pane cm, as its tab context menu does.
    private static void split(ToolWindow tw, ContentManager cm, Content c, String actionId) {
        AnAction action = ActionManager.getInstance().getAction(actionId);
        if (action == null) throw new IllegalStateException("no action " + actionId);
        cm.setSelectedContent(c);
        DataContext context = SimpleDataContext.builder()
            .add(CommonDataKeys.PROJECT, tw.getProject())
            .add(PlatformDataKeys.TOOL_WINDOW, tw)
            .add(PlatformDataKeys.TOOL_WINDOW_CONTENT_MANAGER, cm)
            .add(PlatformCoreDataKeys.CONTEXT_COMPONENT, cm.getComponent())
            .build();
        AnActionEvent e = AnActionEvent.createEvent(action, context, null, ActionPlaces.UNKNOWN,
            ActionUiKind.NONE, null);
        ActionUtil.updateAction(action, e);
        if (!e.getPresentation().isEnabled()) {
            throw new IllegalStateException("action " + actionId + " is disabled");
        }
        ActionUtil.performAction(action, e);
    }

    // A Pane when comp holds one pane (a content manager's component), else a Split at the
    // outermost Splitter in comp with panes on both sides
    private static Snap snap(Component comp, Set<ContentManager> panes) {
        Set<ContentManager> inside = new LinkedHashSet<>();
        for (ContentManager cm : panes) {
            if (SwingUtilities.isDescendingFrom(cm.getComponent(), comp)) inside.add(cm);
        }
        if (inside.size() == 1) return pane(inside.iterator().next());
        Splitter s = outerSplitter(comp, inside);
        if (s == null) throw new IllegalStateException("no splitter between terminal panes");
        return new Split(
            s.getOrientation() ? "VERTICAL_SPLIT" : "HORIZONTAL_SPLIT",
            s.getProportion(),
            snap(s.getFirstComponent(), inside),
            snap(s.getSecondComponent(), inside));
    }

    private static Pane pane(ContentManager cm) {
        return new Pane(List.of(cm.getContents()), cm.getSelectedContent());
    }

    // The Splitter nearest to comp (breadth first, not looking inside panes) with a pane on each
    // side, or null
    private static Splitter outerSplitter(Component comp, Set<ContentManager> panes) {
        Set<Component> paneComps = new HashSet<>();
        for (ContentManager cm : panes) paneComps.add(cm.getComponent());
        Deque<Component> queue = new ArrayDeque<>(List.of(comp));
        while (!queue.isEmpty()) {
            Component x = queue.poll();
            if (paneComps.contains(x)) continue;
            if (x instanceof Splitter s && s.getFirstComponent() != null
                && s.getSecondComponent() != null && holdsAny(s.getFirstComponent(), panes)
                && holdsAny(s.getSecondComponent(), panes)) {
                return s;
            }
            if (x instanceof Container box) queue.addAll(List.of(box.getComponents()));
        }
        return null;
    }

    // Same steps as the platform's move of a tab between split panes (InternalDecoratorImpl
    // moveContent), less marking the source pane as being split: that only stops the pane from
    // being merged into its neighbour when emptied, and the source pane here keeps a tab.
    private static void move(Content c, ContentManager to) {
        ContentManager from = c.getManager();
        if (from == null || from == to) return;
        Boolean removed = c.getUserData(Content.TEMPORARY_REMOVED_KEY);
        try {
            c.putUserData(Content.TEMPORARY_REMOVED_KEY, true);
            from.removeContent(c, false);
            to.addContent(c);
        } finally {
            c.putUserData(Content.TEMPORARY_REMOVED_KEY, removed);
        }
    }

    // The Splitter between the two panes of a split just made
    private static Splitter splitter(ContentManager cm1, ContentManager cm2) {
        Component x = cm1.getComponent();
        while (x != null && !SwingUtilities.isDescendingFrom(cm2.getComponent(), x)) {
            x = x.getParent();
        }
        if (x instanceof Splitter s) return s;
        throw new IllegalStateException("no splitter between the split panes");
    }

    private static boolean holdsAll(Component comp, Set<ContentManager> panes) {
        for (ContentManager cm : panes) {
            if (!SwingUtilities.isDescendingFrom(cm.getComponent(), comp)) return false;
        }
        return true;
    }

    private static boolean holdsAny(Component comp, Set<ContentManager> panes) {
        for (ContentManager cm : panes) {
            if (SwingUtilities.isDescendingFrom(cm.getComponent(), comp)) return true;
        }
        return false;
    }

    private static void collect(JsonObject node, List<JsonObject> tabs) {
        if (node.has("tabs")) {
            for (JsonElement e : node.getAsJsonArray("tabs")) tabs.add(e.getAsJsonObject());
            return;
        }
        collect(node.getAsJsonObject("first"), tabs);
        collect(node.getAsJsonObject("second"), tabs);
    }
}
