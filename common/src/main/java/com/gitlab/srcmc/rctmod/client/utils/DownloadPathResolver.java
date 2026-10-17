package com.gitlab.srcmc.rctmod.client.utils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/** Resolves server-supplied download names without allowing writes outside the game directory. */
public final class DownloadPathResolver {
    private DownloadPathResolver() {
    }

    public static Path resolve(Path gameDirectory, String filename) throws IOException {
        if(filename == null || filename.isBlank()) {
            throw new IOException("Downloaded filename is empty");
        }

        final Path requestedPath;
        try {
            requestedPath = Path.of(filename);
        } catch(InvalidPathException e) {
            throw new IOException("Downloaded filename is invalid", e);
        }

        if(requestedPath.isAbsolute()) {
            throw new IOException("Downloaded filename must be relative");
        }

        if(requestedPath.getNameCount() < 2
                || !"rctmod-graphs".equals(requestedPath.getName(0).toString())) {
            throw new IOException("Downloaded files must be inside the RCT graph export directory");
        }
        for(var segment : requestedPath) {
            if(".".equals(segment.toString()) || "..".equals(segment.toString())) {
                throw new IOException("Downloaded filename cannot contain traversal segments");
            }
        }

        var filenameLower = requestedPath.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        if(!filenameLower.endsWith(".png") && !filenameLower.endsWith(".svg")) {
            throw new IOException("Only PNG and SVG graph exports can be downloaded");
        }

        var root = gameDirectory.toRealPath();
        var filePath = root.resolve(requestedPath).normalize();
        if(filePath.equals(root) || !filePath.startsWith(root)) {
            throw new IOException("Downloaded filename escapes the game directory");
        }

        var parent = filePath.getParent();
        if(parent == null) {
            throw new IOException("Downloaded filename has no parent directory");
        }

        var current = root;
        for(var part : root.relativize(parent)) {
            current = current.resolve(part);
            if(Files.exists(current, LinkOption.NOFOLLOW_LINKS)) {
                if(Files.isSymbolicLink(current)
                        || !Files.isDirectory(current, LinkOption.NOFOLLOW_LINKS)
                        || !current.toRealPath().startsWith(root)) {
                    throw new IOException("Downloaded filename uses an unsafe parent directory");
                }
            } else {
                Files.createDirectory(current);
            }
        }

        if(Files.isSymbolicLink(filePath)) {
            throw new IOException("Downloaded filename targets a symbolic link");
        }

        return filePath;
    }
}
