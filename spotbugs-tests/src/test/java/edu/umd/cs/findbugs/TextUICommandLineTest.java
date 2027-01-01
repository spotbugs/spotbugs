package edu.umd.cs.findbugs;

import edu.umd.cs.findbugs.ba.ClassContext;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.isA;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.sameInstance;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextUICommandLineTest {
    private static final String TEST_PLUGIN_ID = "com.example.choose-plugins-test-plugin";
    private static final String TEST_BUG_TYPE = "TEST_REPORT_EVERY_CLASS";

    @Test
    void handleOutputFileReturnsRemainingPart() throws IOException {
        Path file = Files.createTempFile("spotbugs", ".xml");
        TextUICommandLine commandLine = new TextUICommandLine();
        SortingBugReporter reporter = new SortingBugReporter();
        String result = commandLine.handleOutputFilePath(reporter, "withMessages=" + file.toFile().getAbsolutePath());

        assertThat(result, is("withMessages"));
    }

    @Test
    void handleOutputFilePathUsesGzip() throws IOException {
        Path file = Files.createTempFile("spotbugs", ".xml.gz");
        TextUICommandLine commandLine = new TextUICommandLine();
        SortingBugReporter reporter = new SortingBugReporter();
        commandLine.handleOutputFilePath(reporter, "withMessages=" + file.toFile().getAbsolutePath());

        reporter.finish();
        byte[] written = Files.readAllBytes(file);
        assertThat("GZip file should have 31 as its header", written[0], is((byte) 31));
        assertThat("GZip file should have -117 as its header", written[1], is((byte) -117));
    }

    @Test
    void handleOutputFileTruncatesExisting() throws IOException {
        Path file = Files.createTempFile("spotbugs", ".html");
        Files.writeString(file, "content");
        TextUICommandLine commandLine = new TextUICommandLine();
        SortingBugReporter reporter = new SortingBugReporter();
        commandLine.handleOutputFilePath(reporter, "withMessages=" + file.toFile().getAbsolutePath());

        reporter.finish();
        byte[] written = Files.readAllBytes(file);
        assertThat("Output file should be truncated to 0 bytes", written.length, is(0));
    }

    @Test
    void htmlReportWithOption() throws IOException {
        Path xmlFile = Files.createTempFile("spotbugs", ".xml");
        Path htmlFile = Files.createTempFile("spotbugs", ".html");
        Path sarifFile = Files.createTempFile("spotbugs", ".sarif");
        Path emacsFile = Files.createTempFile("spotbugs", ".emacs");
        Path xdocsFile = Files.createTempFile("spotbugs", ".xdocs");
        Path textFile = Files.createTempFile("spotbugs", ".txt");

        TextUICommandLine commandLine = new TextUICommandLine();
        try (FindBugs2 findbugs = new FindBugs2()) {
            commandLine.handleOption("-xml", "=" + xmlFile.toFile().getAbsolutePath());
            commandLine.handleOption("-html", "fancy-hist.xsl=" + htmlFile.toFile().getAbsolutePath());
            commandLine.handleOption("-sarif", "=" + sarifFile.toFile().getAbsolutePath());
            commandLine.handleOption("-emacs", "=" + emacsFile.toFile().getAbsolutePath());
            commandLine.handleOption("-xdocs", "=" + xdocsFile.toFile().getAbsolutePath());
            commandLine.handleOption("-sortByClass", "=" + textFile.toFile().getAbsolutePath());
            commandLine.configureEngine(findbugs);
            findbugs.getBugReporter().finish();
        }
        String html = Files.readString(htmlFile, StandardCharsets.UTF_8);
        assertThat(html, containsString("#historyTab"));

        assertTrue(xmlFile.toFile().isFile());
        assertTrue(sarifFile.toFile().isFile());
        assertTrue(emacsFile.toFile().isFile());
        assertTrue(xdocsFile.toFile().isFile());
        assertTrue(textFile.toFile().isFile());
    }

    @Test
    void sharedOutputFilesAreNotDuplicated() throws Exception {
        Path file = Files.createTempFile("spotbugs", ".html");
        TextUICommandLine commandLine = new TextUICommandLine();
        try (FindBugs2 findbugs = new FindBugs2()) {
            commandLine.handleOption("-html", "fancy-hist.xsl=" + file.toFile().getAbsolutePath());
            commandLine.handleOption("-xml", "withMessages=" + file.toFile().getAbsolutePath());
            commandLine.handleOption("-xml", "=" + file.toFile().getAbsolutePath());
            commandLine.handleOption("-sarif", "=" + file.toFile().getAbsolutePath());
            commandLine.handleOption("-emacs", "=" + file.toFile().getAbsolutePath());
            commandLine.handleOption("-xdocs", "=" + file.toFile().getAbsolutePath());
            commandLine.handleOption("-sortByClass", "=" + file.toFile().getAbsolutePath());

            commandLine.configureEngine(findbugs);
            var configuredReporter = findbugs.getBugReporter();
            // this is a horrible hack: This would be a BugReportDispatcher if there was more than one reporter
            assertThat(configuredReporter, not(isA(BugReportDispatcher.class)));
            configuredReporter.finish();
        }
        // we don't even *really* need to finish analysis, but it's better to explicitly check
        String html = Files.readString(file, StandardCharsets.UTF_8);
        assertThat(html, containsString("#historyTab"));
    }

    @Test
    void deduplicationUsesCanonicalPaths() throws Exception {
        Path tmpdir = Files.createTempDirectory("spotbugs");
        Files.createDirectory(tmpdir.resolve("sibling1"));
        Files.createDirectory(tmpdir.resolve("sibling2"));
        Path file = Files.createTempFile(tmpdir.resolve("sibling1"), "tempFile", ".xml");
        Path altFile = tmpdir.resolve("sibling2").resolve("..").resolve(file.getFileName());
        TextUICommandLine commandLine = new TextUICommandLine();
        try (FindBugs2 findbugs = new FindBugs2()) {
            commandLine.handleOption("-xml", "=" + file);
            commandLine.handleOption("-xml", "=" + altFile);

            commandLine.configureEngine(findbugs);
            var configuredReporter = findbugs.getBugReporter();
            // this is a horrible hack: This would be a BugReportDispatcher if there was more than one reporter
            assertThat(configuredReporter, not(isA(BugReportDispatcher.class)));
            configuredReporter.finish();
        }
        // we don't even *really* need to finish analysis, but it's better to explicitly check
        String xml = Files.readString(file, StandardCharsets.UTF_8);
        assertThat(xml, containsString("BugCollection"));
    }

    /**
     * Regression test for Issue 4268:
     * {@code -conserveSpace} must set the same analysis effort settings as
     * {@code -effort:min}.
     */
    @Test
    void conserveSpaceSetsMinEffort() {
        TextUICommandLine conserveSpace = new TextUICommandLine();
        conserveSpace.handleOption("-conserveSpace", "");

        TextUICommandLine effortMin = new TextUICommandLine();
        effortMin.handleOption("-effort", "min");

        assertThat("Both flags must resolve to the same MIN_EFFORT setting array",
                conserveSpace.getSettingList(), is(effortMin.getSettingList()));
    }

    /**
     * Regression test for Issue 4268:
     * {@code -conserveSpace} starts from {@link FindBugs#MIN_EFFORT} and must
     * not interfere with the default effort level.
     */
    @Test
    void conserveSpaceDoesNotUseDefaultEffort() {
        TextUICommandLine commandLine = new TextUICommandLine();

        assertThat("Default settingList should be DEFAULT_EFFORT before any option",
                commandLine.getSettingList(), is(FindBugs.DEFAULT_EFFORT));

        commandLine.handleOption("-conserveSpace", "");

        assertThat("After -conserveSpace, settingList must be MIN_EFFORT",
                commandLine.getSettingList(), is(FindBugs.MIN_EFFORT));
    }

    /**
     * Regression test for Issue 2617:
     * {@code -choosePlugins -id} must keep the detectors of that plugin out of the analysis.
     */
    @Test
    void choosePluginsDisablesPlugin() throws Exception {
        try (Plugin plugin = loadTestPlugin()) {
            try {
                assertThat(analyzeWithOptions(), containsString(TEST_BUG_TYPE));
                assertThat(analyzeWithOptions("-choosePlugins", "-" + TEST_PLUGIN_ID), not(containsString(TEST_BUG_TYPE)));

                // The test plugin declares the bug code "NP" too, the one of the core plugin has to survive
                BugCode bugCode = DetectorFactoryCollection.instance().lookupBugCode("NP");
                assertThat(bugCode, sameInstance(findBugCode(DetectorFactoryCollection.instance().getCorePlugin(), "NP")));
            } finally {
                Plugin.removeCustomPlugin(plugin);
            }
        }
    }

    /**
     * Regression test for Issue 2617:
     * {@code -choosePlugins +id} must enable a plugin which is known but not enabled by default,
     * as it is the case for the plugins in the {@code optionalPlugin} directory.
     */
    @Test
    void choosePluginsEnablesOptionalPlugin() throws Exception {
        try (Plugin plugin = loadTestPlugin()) {
            try {
                DetectorFactoryCollection.instance().unLoadPlugin(plugin);

                assertThat(analyzeWithOptions(), not(containsString(TEST_BUG_TYPE)));
                assertThat(analyzeWithOptions("-choosePlugins", "+" + TEST_PLUGIN_ID), containsString(TEST_BUG_TYPE));
            } finally {
                Plugin.removeCustomPlugin(plugin);
            }
        }
    }

    @Test
    void choosePluginsRejectsUnknownPlugin() {
        TextUICommandLine commandLine = new TextUICommandLine();
        assertThrows(IllegalArgumentException.class,
                () -> commandLine.handleOptionWithArgument("-choosePlugins", "-com.example.unknown"));
    }

    private static BugCode findBugCode(Plugin plugin, String abbrev) {
        return plugin.getBugCodes().stream().filter(code -> abbrev.equals(code.getAbbrev())).findFirst().orElseThrow();
    }

    /**
     * Analyzes this test class and returns the XML report.
     */
    private static String analyzeWithOptions(String... optionAndArgument) throws Exception {
        Path xmlFile = Files.createTempFile("spotbugs", ".xml");
        TextUICommandLine commandLine = new TextUICommandLine();
        try (FindBugs2 findbugs = new FindBugs2()) {
            commandLine.handleOption("-xml", "=" + xmlFile.toFile().getAbsolutePath());
            if (optionAndArgument.length > 0) {
                commandLine.handleOptionWithArgument(optionAndArgument[0], optionAndArgument[1]);
            }
            commandLine.getProject().addFile(Path.of(TextUICommandLineTest.class.getResource("TextUICommandLineTest.class").toURI()).toString());
            commandLine.configureEngine(findbugs);
            findbugs.execute();
        }
        return Files.readString(xmlFile, StandardCharsets.UTF_8);
    }

    private static Plugin loadTestPlugin() throws Exception {
        Path jar = Files.createTempFile("spotbugs-test-plugin", ".jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            writeJarEntry(out, "findbugs.xml", "<FindbugsPlugin pluginid=\"" + TEST_PLUGIN_ID + "\">"
                    + "<Detector class=\"" + ReportEveryClass.class.getName() + "\" reports=\"" + TEST_BUG_TYPE + "\"/>"
                    + "<BugPattern type=\"" + TEST_BUG_TYPE + "\" abbrev=\"NP\" category=\"CORRECTNESS\"/>"
                    + "</FindbugsPlugin>");
            writeJarEntry(out, "messages.xml", "<MessageCollection>"
                    + "<Plugin><ShortDescription>Test plugin</ShortDescription></Plugin>"
                    + "<Detector class=\"" + ReportEveryClass.class.getName() + "\"><Details>Test</Details></Detector>"
                    + "<BugPattern type=\"" + TEST_BUG_TYPE + "\"><ShortDescription>Test</ShortDescription>"
                    + "<LongDescription>Test</LongDescription><Details>Test</Details></BugPattern>"
                    + "<BugCode abbrev=\"NP\">Test plugin code</BugCode>"
                    + "</MessageCollection>");
        }
        jar.toFile().deleteOnExit();
        return Plugin.loadCustomPlugin(jar.toFile(), null);
    }

    private static void writeJarEntry(JarOutputStream out, String name, String content) throws IOException {
        out.putNextEntry(new JarEntry(name));
        out.write(content.getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
    }

    /**
     * Detector of the test plugin, reports every analyzed class.
     */
    public static class ReportEveryClass implements Detector {
        private final BugReporter bugReporter;

        public ReportEveryClass(BugReporter bugReporter) {
            this.bugReporter = bugReporter;
        }

        @Override
        public void visitClassContext(ClassContext classContext) {
            bugReporter.reportBug(new BugInstance(this, TEST_BUG_TYPE, Priorities.HIGH_PRIORITY)
                    .addClass(classContext.getJavaClass()));
        }

        @Override
        public void report() {
            // nothing left to report
        }
    }
}
