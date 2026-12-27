package cn.edu.buaa.soft.polypet.kernel.startup;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AppPathsTest {

    @TempDir
    Path directory;

    @Test
    void usesOverrideThenAppDataThenUserHome() {
        Path appData = directory.resolve("AppData");
        Path override = directory.resolve("sub/../dev");

        assertEquals(directory.resolve("dev"), AppPaths.resolve(override.toString(), appData.toString(), directory).homeDir());
        assertEquals(appData.resolve("Polypet"), AppPaths.resolve(" ", appData.toString(), directory).homeDir());
        assertEquals(directory.resolve(".polypet"), AppPaths.resolve(null, null, directory).homeDir());
    }

    @Test
    void resolvesFilesAndFoldersUnderTheSameHome() {
        AppPaths paths = new AppPaths(directory);

        assertEquals(directory.resolve("polypet.json"), paths.configFile());
        assertEquals(directory.resolve("plugins"), paths.pluginsDir());
        assertEquals(directory.resolve("data"), paths.dataDir());
        assertEquals(directory.resolve(".shadow"), paths.shadowDir());
        assertEquals(directory.resolve("logs/error.log"), paths.errorLog());
        assertEquals(directory.resolve(".lock"), paths.lockFile());
    }
}
