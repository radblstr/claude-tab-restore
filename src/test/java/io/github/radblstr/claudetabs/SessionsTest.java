// Tests of the Claude Code lock file lookup of Sessions, on lock files written to a temporary dir

package io.github.radblstr.claudetabs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class SessionsTest {
    private static final String LOCK = """
        {"workspaceFolders": ["/mnt/c/work/proj", "/mnt/c/work/other"], "pid": 4242,
         "ideName": "PyCharm", "transport": "ws", "runningInWindows": true, "authToken": "x"}
        """;

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void lockFoldersOfDrivePath() {
        assertEquals(Set.of("C:/work/proj", "/mnt/c/work/proj"),
            Sessions.lockFolders("C:\\work\\proj"));
    }

    @Test
    public void lockFoldersOfWslPath() {
        assertEquals(Set.of("//wsl.localhost/Ubuntu/home/me/proj", "/home/me/proj"),
            Sessions.lockFolders("//wsl.localhost/Ubuntu/home/me/proj"));
    }

    @Test
    public void lockFoldersOfPlainPath() {
        assertEquals(Set.of("/home/me/proj"), Sessions.lockFolders("/home/me/proj"));
    }

    @Test
    public void lockFileOfThisProcessAndProjectIsFound() throws Exception {
        Path dir = tmp.newFolder("ide").toPath();
        Files.writeString(dir.resolve("61004.lock"), LOCK);
        assertTrue(Sessions.lockFileFor(dir, 4242, "C:/work/proj"));
    }

    @Test
    public void lockFileOfAnotherProcessIsIgnored() throws Exception {
        Path dir = tmp.newFolder("ide").toPath();
        Files.writeString(dir.resolve("61004.lock"), LOCK);
        assertFalse(Sessions.lockFileFor(dir, 4243, "C:/work/proj"));
    }

    @Test
    public void lockFileOfAnotherProjectIsIgnored() throws Exception {
        Path dir = tmp.newFolder("ide").toPath();
        Files.writeString(dir.resolve("61004.lock"), LOCK);
        assertFalse(Sessions.lockFileFor(dir, 4242, "C:/work/third"));
    }

    @Test
    public void otherFilesAndBadLockFilesAreIgnored() throws Exception {
        Path dir = tmp.newFolder("ide").toPath();
        Files.writeString(dir.resolve("61004.json"), LOCK);
        Files.writeString(dir.resolve("61005.lock"), "not json");
        assertFalse(Sessions.lockFileFor(dir, 4242, "C:/work/proj"));
    }

    @Test
    public void missingDirOrBasePathFindsNothing() throws Exception {
        Path dir = tmp.getRoot().toPath().resolve("none");
        assertFalse(Sessions.lockFileFor(dir, 4242, "C:/work/proj"));
        assertFalse(Sessions.lockFileFor(tmp.getRoot().toPath(), 4242, null));
    }
}
