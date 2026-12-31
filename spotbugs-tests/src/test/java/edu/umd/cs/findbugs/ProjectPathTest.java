package edu.umd.cs.findbugs;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProjectPathTest {
    @Test
    void savesPathsRelativeToWholeDirectoryNames(@TempDir Path root) throws IOException {
        Path base = Files.createDirectory(root.resolve("application"));
        Path sibling = Files.createDirectory(root.resolve("app"));
        Path destination = base.resolve("project.fbp");
        try (Project project = new Project()) {
            project.addFile(sibling.resolve("Library.jar").toString());
            project.addFile(base.resolve("MyClasses.jar").toString());
            project.writeXML(destination.toFile(), null);
        }

        String xml = Files.readString(destination);
        assertTrue(xml.contains(".." + File.separator + "app" + File.separator + "Library.jar"), xml);
        assertTrue(xml.contains("." + File.separator + "MyClasses.jar"), xml);
    }
}
