package com.gitlab.srcmc.rctmod.client.utils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DownloadPathResolverTest {
    @TempDir
    Path gameDirectory;

    @TempDir
    Path outsideDirectory;

    @Test
    void allowsLegitimateNestedDownloadPath() throws IOException {
        var path = DownloadPathResolver.resolve(gameDirectory, "rctmod-graphs/player-series-20261017_120000.png");

        Assertions.assertEquals(gameDirectory.toRealPath().resolve("rctmod-graphs/player-series-20261017_120000.png"), path);
        Assertions.assertTrue(Files.isDirectory(path.getParent()));
    }

    @Test
    void rejectsTraversalAndAbsolutePaths() {
        Assertions.assertThrows(IOException.class,
            () -> DownloadPathResolver.resolve(gameDirectory, Path.of("..", "outside.txt").toString()));
        Assertions.assertThrows(IOException.class,
            () -> DownloadPathResolver.resolve(gameDirectory, gameDirectory.resolve("outside.txt").toString()));
    }

    @Test
    void rejectsWritesOutsideTheGraphExportDirectory() {
        Assertions.assertThrows(IOException.class,
            () -> DownloadPathResolver.resolve(gameDirectory, "options.txt"));
        Assertions.assertThrows(IOException.class,
            () -> DownloadPathResolver.resolve(gameDirectory, "config/rctmod/settings.json"));
        Assertions.assertThrows(IOException.class,
            () -> DownloadPathResolver.resolve(gameDirectory, "rctmod-graphs/readme.txt"));
        Assertions.assertThrows(IOException.class,
            () -> DownloadPathResolver.resolve(gameDirectory, "rctmod-graphs/../outside.png"));
    }

    @Test
    void rejectsSymbolicLinkParents() throws IOException {
        var link = gameDirectory.resolve("linked");
        try {
            Files.createSymbolicLink(link, outsideDirectory);
        } catch(IOException | UnsupportedOperationException | SecurityException e) {
            Assumptions.assumeTrue(false, "Test environment cannot create symbolic links: " + e.getMessage());
        }

        Assertions.assertThrows(IOException.class,
            () -> DownloadPathResolver.resolve(gameDirectory, "linked/outside.txt"));
    }
}
