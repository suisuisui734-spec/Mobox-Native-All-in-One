package com.suisuisui.moboxnative;

import android.content.Context;
import android.content.ContextWrapper;
import org.junit.Test;
import java.io.File;
import java.nio.file.Files;
import java.util.List;
import static org.junit.Assert.*;

public class GameLibraryManagerTest {
    private Context context(File filesDir) {
        return new ContextWrapper(null) {
            @Override public File getFilesDir() { return filesDir; }
        };
    }

    @Test public void listsImportedExecutablesRecursivelyAndIgnoresOtherFiles() throws Exception {
        File files = Files.createTempDirectory("mobox-game-library").toFile();
        ContainerConfig config = ContainerManager.create(context(files), "Library Test");
        File gameDir = new File(files, "containers/" + config.id + "/games/Example/bin");
        assertTrue(gameDir.mkdirs());
        assertTrue(new File(gameDir, "Example.exe").createNewFile());
        assertTrue(new File(gameDir, "support.dll").createNewFile());
        assertTrue(new File(gameDir, "readme.txt").createNewFile());

        List<GameLibraryManager.GameEntry> games = GameLibraryManager.list(context(files), config);
        assertEquals(1, games.size());
        assertEquals("Example", games.get(0).displayName);
        assertEquals("games/Example/bin/Example.exe", games.get(0).relativePath);
        assertTrue(games.get(0).executable.isFile());
    }

    @Test public void preservesExeNamesAndAvoidsOverwritingPreviousImports() throws Exception {
        File files = Files.createTempDirectory("mobox-game-import").toFile();
        File gameDir = new File(files, "games");
        File first = GameLibraryManager.uniqueExecutableDestination(gameDir, "game.exe");
        assertEquals("game.exe", first.getName());
        assertTrue(first.createNewFile());
        File second = GameLibraryManager.uniqueExecutableDestination(gameDir, "game.exe");
        assertEquals("game (1).exe", second.getName());
    }

    @Test public void missingGamesFolderReturnsEmptyList() throws Exception {
        File files = Files.createTempDirectory("mobox-game-empty").toFile();
        ContainerConfig config = ContainerManager.create(context(files), "Empty Library");
        assertTrue(GameLibraryManager.list(context(files), config).isEmpty());
    }
}
