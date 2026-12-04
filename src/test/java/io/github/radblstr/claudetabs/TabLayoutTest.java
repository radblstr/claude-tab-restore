// Tests of the layout tree helpers of TabLayout that need no running IDE

package io.github.radblstr.claudetabs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import org.junit.Test;

public class TabLayoutTest {
    private static final String SPLIT = """
        {"mode": "HORIZONTAL_SPLIT", "proportion": 0.4,
         "first": {"tabs": [{"id": "a", "name": "one", "cwd": "C:/x"},
                            {"plain": "p", "name": "Local", "cwd": "C:/x"}], "selected": "a"},
         "second": {"tabs": [{"id": "b", "name": "two", "cwd": "C:/y"}], "selected": "b"}}
        """;

    @Test
    public void tabsOfNullLayoutAreEmpty() {
        assertTrue(TabLayout.tabs(null).isEmpty());
    }

    @Test
    public void tabsAreListedInPaneOrder() {
        JsonObject layout = JsonParser.parseString(SPLIT).getAsJsonObject();
        List<JsonObject> tabs = TabLayout.tabs(layout);
        assertEquals(3, tabs.size());
        assertEquals("a", TabLayout.key(tabs.get(0)));
        assertEquals("p", TabLayout.key(tabs.get(1)));
        assertEquals("b", TabLayout.key(tabs.get(2)));
    }

    @Test
    public void keyIsSessionIdForClaudeTabAndPlainKeyOtherwise() {
        assertEquals("s1", TabLayout.key(Sessions.tab("s1", "name", "C:/x")));
        JsonObject plain = new JsonObject();
        plain.addProperty("plain", "k1");
        assertEquals("k1", TabLayout.key(plain));
    }
}
