package edu.umd.cs.findbugs.sarif;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Locale;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;

import edu.umd.cs.findbugs.BugInstance;
import edu.umd.cs.findbugs.BugPattern;
import edu.umd.cs.findbugs.DetectorFactoryCollection;
import edu.umd.cs.findbugs.FindBugs2;
import edu.umd.cs.findbugs.Plugin;
import edu.umd.cs.findbugs.PluginLoader;
import edu.umd.cs.findbugs.Priorities;
import edu.umd.cs.findbugs.Project;
import edu.umd.cs.findbugs.SourceLineAnnotation;
import edu.umd.cs.findbugs.Version;
import edu.umd.cs.findbugs.ba.AnalysisContext;
import edu.umd.cs.findbugs.ba.SourceFinder;
import edu.umd.cs.findbugs.classfile.ClassDescriptor;
import edu.umd.cs.findbugs.classfile.DescriptorFactory;
import edu.umd.cs.findbugs.classfile.Global;
import edu.umd.cs.findbugs.classfile.IAnalysisCache;
import edu.umd.cs.findbugs.classfile.impl.ClassFactory;
import edu.umd.cs.findbugs.classfile.impl.ClassPathImpl;
import edu.umd.cs.findbugs.internalAnnotations.DottedClassName;

class SarifBugReporterTest {

    private SarifBugReporter reporter;
    private StringWriter writer;

    @BeforeEach
    void setup() {
        Project project = new Project();
        reporter = new SarifBugReporter(project);
        writer = new StringWriter();
        reporter.setWriter(new PrintWriter(writer));
        reporter.setPriorityThreshold(Priorities.IGNORE_PRIORITY);
        DetectorFactoryCollection.resetInstance(new DetectorFactoryCollection());
        IAnalysisCache analysisCache = ClassFactory.instance().createAnalysisCache(new ClassPathImpl(), reporter);
        Global.setAnalysisCacheForCurrentThread(analysisCache);
        FindBugs2.registerBuiltInAnalysisEngines(analysisCache);
        AnalysisContext analysisContext = new AnalysisContext(project) {
            @Override
            public boolean isApplicationClass(@DottedClassName String className) {
                // treat all classes as application class, to report bugs in it
                return true;
            }
        };
        AnalysisContext.setCurrentAnalysisContext(analysisContext);
    }

    @AfterEach
    void teardown() {
        AnalysisContext.removeCurrentAnalysisContext();
        Global.removeAnalysisCacheForCurrentThread();
    }

    /**
     * Root object&apos;s first field should be {@code "version"}, and it should be {@code "2.1.0"}.
     * Root object also should have {@code "$schema"} field that points the JSON schema provided by SARIF community.
     */
    @Test
    void testVersionAndSchema() {
        reporter.finish();

        String json = writer.toString();
        JsonObject jsonObject = new Gson().fromJson(json, JsonObject.class);

        assertThat("the first key in JSON should be 'version'", json, startsWith("{\"version\""));
        assertThat(jsonObject.get("version").getAsString(), is("2.1.0"));
        assertThat(jsonObject.get("$schema").getAsString(), is(
                "https://raw.githubusercontent.com/oasis-tcs/sarif-spec/master/Schemata/sarif-schema-2.1.0.json"));
    }

    /**
     * {@code toolComponent} object in {@code "runs.tool.driver"} SHOULD have {@code "version"} (§3.19.2).
     * A toolComponent object SHALL contain a {@code "name"} property (§3.19.8).
     * A toolComponent object MAY contain a {@code "language"} property (§3.19.21).
     */
    @Test
    void testDriver() {
        final String EXPECTED_VERSION = Version.VERSION_STRING;
        final String EXPECTED_LANGUAGE = "ja";

        Locale defaultLocale = Locale.getDefault();
        try {
            Locale.setDefault(Locale.JAPANESE);
            reporter.finish();
        } finally {
            Locale.setDefault(defaultLocale);
        }

        String json = writer.toString();
        JsonObject jsonObject = new Gson().fromJson(json, JsonObject.class);
        JsonObject run = (JsonObject) jsonObject.getAsJsonArray("runs").get(0);
        JsonObject tool = run.getAsJsonObject("tool");
        JsonObject driver = tool.getAsJsonObject("driver");

        assertThat(driver.get("name").getAsString(), is("SpotBugs"));
        assertThat(driver.get("version").getAsString(), is(EXPECTED_VERSION));
        assertThat(driver.get("language").getAsString(), is(EXPECTED_LANGUAGE));
    }

    @Test
    void testRuleWithArguments() {
        // given
        final String EXPECTED_BUG_TYPE = "BUG_TYPE";
        final String EXPECTED_DESCRIPTION = "describing about this bug type...";
        BugPattern bugPattern = new BugPattern(EXPECTED_BUG_TYPE, "abbrev", "category", false, EXPECTED_DESCRIPTION,
                "describing about this bug type with value {0}...", "detailText", null, 0);
        DetectorFactoryCollection.instance().registerBugPattern(bugPattern);

        // when
        reporter.reportBug(new BugInstance(bugPattern.getType(), 0).addInt(10).addClass("the/target/Class"));
        reporter.finish();

        // then
        String json = writer.toString();
        JsonObject jsonObject = new Gson().fromJson(json, JsonObject.class);
        JsonObject run = jsonObject.getAsJsonArray("runs").get(0).getAsJsonObject();
        JsonArray rules = run.getAsJsonObject("tool").getAsJsonObject("driver").getAsJsonArray("rules");
        JsonArray results = run.getAsJsonArray("results");

        assertThat(rules.size(), is(1));
        JsonObject rule = rules.get(0).getAsJsonObject();
        assertThat(rule.get("id").getAsString(), is(bugPattern.getType()));
        String defaultText = rule.getAsJsonObject("messageStrings").getAsJsonObject("default").get("text").getAsString();
        assertThat(defaultText, is("describing about this bug type with value {0}..."));

        assertThat(results.size(), is(1));
        JsonObject result = results.get(0).getAsJsonObject();
        assertThat(result.get("ruleId").getAsString(), is(bugPattern.getType()));
        JsonObject message = result.getAsJsonObject("message");
        assertThat(message.get("id").getAsString(), is("default"));
        assertThat(message.get("text").getAsString(), is(bugPattern.getShortDescription()));
        JsonArray arguments = message.getAsJsonArray("arguments");
        assertThat(arguments.get(0).getAsInt(), is(10));
    }



    @Test
    void testRuleWithInvalidArguments() {
        // given
        final String EXPECTED_BUG_TYPE = "BUG_TYPE";
        final String EXPECTED_DESCRIPTION = "describing about this bug type...";
        BugPattern bugPattern = new BugPattern(EXPECTED_BUG_TYPE, "abbrev", "category", false, EXPECTED_DESCRIPTION,
                "describing about this bug type with value {1234}...", "detailText", null, 0);
        DetectorFactoryCollection.instance().registerBugPattern(bugPattern);

        // when
        reporter.reportBug(new BugInstance(bugPattern.getType(), 0).addInt(10).addClass("the/target/Class"));
        reporter.finish();

        // then
        String json = writer.toString();
        JsonObject jsonObject = new Gson().fromJson(json, JsonObject.class);
        JsonObject run = jsonObject.getAsJsonArray("runs").get(0).getAsJsonObject();
        JsonArray rules = run.getAsJsonObject("tool").getAsJsonObject("driver").getAsJsonArray("rules");
        JsonArray results = run.getAsJsonArray("results");

        assertThat(rules.size(), is(1));
        JsonObject rule = rules.get(0).getAsJsonObject();
        assertThat(rule.get("id").getAsString(), is(bugPattern.getType()));
        String defaultText = rule.getAsJsonObject("messageStrings").getAsJsonObject("default").get("text").getAsString();
        assertThat(defaultText, is("describing about this bug type with value {0}..."));

        assertThat(results.size(), is(1));
        JsonObject result = results.get(0).getAsJsonObject();
        assertThat(result.get("ruleId").getAsString(), is(bugPattern.getType()));
        JsonObject message = result.getAsJsonObject("message");
        assertThat(message.get("id").getAsString(), is("default"));
        assertThat(message.get("text").getAsString(), is(bugPattern.getShortDescription()));
        JsonArray arguments = message.getAsJsonArray("arguments");
        assertThat(arguments.get(0).getAsString(), is("?>?1234/2???"));
    }

    @Test
    void testMissingClassNotification() {
        ClassDescriptor classDescriptor = DescriptorFactory.instance().getClassDescriptor("com/github/spotbugs/MissingClass");
        reporter.reportMissingClass(classDescriptor);
        reporter.finish();

        // then
        String json = writer.toString();
        JsonObject jsonObject = new Gson().fromJson(json, JsonObject.class);
        JsonObject run = jsonObject.getAsJsonArray("runs").get(0).getAsJsonObject();
        JsonArray toolConfigurationNotifications = run.getAsJsonArray("invocations")
                .get(0).getAsJsonObject()
                .getAsJsonArray("toolConfigurationNotifications");

        assertThat(toolConfigurationNotifications.size(), is(1));
        JsonObject notification = toolConfigurationNotifications.get(0).getAsJsonObject();
        assertThat(notification.getAsJsonObject("descriptor").get("id").getAsString(), is("spotbugs-missing-classes"));
        assertThat(notification.getAsJsonObject("message").get("text").getAsString(), is(
                "Classes needed for analysis were missing: [com.github.spotbugs.MissingClass]"));
    }

    @Test
    void testErrorNotification() {
        reporter.logError("Unexpected Error");
        reporter.finish();

        String json = writer.toString();
        JsonObject jsonObject = new Gson().fromJson(json, JsonObject.class);
        JsonObject run = jsonObject.getAsJsonArray("runs").get(0).getAsJsonObject();
        JsonArray toolExecutionNotifications = run.getAsJsonArray("invocations")
                .get(0).getAsJsonObject()
                .getAsJsonArray("toolExecutionNotifications");

        assertThat(toolExecutionNotifications.size(), is(1));
        JsonObject notification = toolExecutionNotifications.get(0).getAsJsonObject();
        assertThat(notification.getAsJsonObject("descriptor").get("id").getAsString(), is("spotbugs-error-0"));
        assertThat(notification.getAsJsonObject("message").get("text").getAsString(), is("Unexpected Error"));
        assertFalse(notification.has("exception"));
    }

    @Test
    void testExceptionNotification() {
        reporter.getProject().getSourceFinder().setSourceBaseList(Collections.singletonList(new File("src/test/java").getAbsolutePath()));
        reporter.logError("Unexpected Error", new Exception("Unexpected Problem"));
        reporter.finish();

        String json = writer.toString();
        JsonObject jsonObject = new Gson().fromJson(json, JsonObject.class);
        JsonObject run = jsonObject.getAsJsonArray("runs").get(0).getAsJsonObject();
        JsonArray toolExecutionNotifications = run.getAsJsonArray("invocations")
                .get(0).getAsJsonObject()
                .getAsJsonArray("toolExecutionNotifications");

        assertThat(toolExecutionNotifications.size(), is(1));
        JsonObject notification = toolExecutionNotifications.get(0).getAsJsonObject();
        assertThat(notification.getAsJsonObject("descriptor").get("id").getAsString(), is("spotbugs-error-0"));
        assertThat(notification.getAsJsonObject("message").get("text").getAsString(), is("Unexpected Error"));
        assertTrue(notification.has("exception"));
        JsonArray frames = notification.getAsJsonObject("exception").getAsJsonObject("stack").getAsJsonArray("frames");
        JsonObject physicalLocation = frames.get(0).getAsJsonObject().getAsJsonObject("location").getAsJsonObject("physicalLocation");
        String uri = physicalLocation.getAsJsonObject("artifactLocation").get("uri").getAsString();
        assertThat(uri, is("edu/umd/cs/findbugs/sarif/SarifBugReporterTest.java"));
    }

    @Test
    void testExceptionNotificationWithoutMessage() {
        reporter.logError("Unexpected Error", new Exception());
        reporter.finish();

        String json = writer.toString();
        JsonObject jsonObject = new Gson().fromJson(json, JsonObject.class);
        JsonObject run = jsonObject.getAsJsonArray("runs").get(0).getAsJsonObject();
        JsonArray toolExecutionNotifications = run.getAsJsonArray("invocations")
                .get(0).getAsJsonObject()
                .getAsJsonArray("toolExecutionNotifications");

        assertThat(toolExecutionNotifications.size(), is(1));
        JsonObject notification = toolExecutionNotifications.get(0).getAsJsonObject();
        assertThat(notification.getAsJsonObject("descriptor").get("id").getAsString(), is("spotbugs-error-0"));
        assertThat(notification.getAsJsonObject("message").get("text").getAsString(), is("Unexpected Error"));
        assertTrue(notification.has("exception"));
    }

    @Test
    void testHelpUriAndTags() {
        BugPattern bugPattern = new BugPattern("TYPE", "abbrev", "category", false, "shortDescription",
                "longDescription", "detailText", "https://example.com/help.html", 0);
        DetectorFactoryCollection.instance().registerBugPattern(bugPattern);

        reporter.reportBug(new BugInstance(bugPattern.getType(), 0).addInt(10).addClass("the/target/Class"));
        reporter.finish();

        String json = writer.toString();
        JsonObject jsonObject = new Gson().fromJson(json, JsonObject.class);
        JsonObject run = jsonObject.getAsJsonArray("runs").get(0).getAsJsonObject();
        JsonArray rules = run.getAsJsonObject("tool").getAsJsonObject("driver").getAsJsonArray("rules");

        assertThat(rules.size(), is(1));
        JsonObject rule = rules.get(0).getAsJsonObject();
        assertThat(rule.get("helpUri").getAsString(), is("https://example.com/help.html#TYPE"));

        JsonArray tags = rule.getAsJsonObject("properties").getAsJsonArray("tags");
        assertThat(tags.size(), is(1));
        assertThat(tags.get(0).getAsString(), is("category"));
    }

    @Test
    void testExtensions() {
        PluginLoader pluginLoader = DetectorFactoryCollection.instance().getCorePlugin().getPluginLoader();
        Plugin plugin = new Plugin("pluginId", "version", null, pluginLoader, true, false);
        DetectorFactoryCollection dfc = new DetectorFactoryCollection(plugin);
        try {
            DetectorFactoryCollection.resetInstance(dfc);
            reporter.finish();
        } finally {
            DetectorFactoryCollection.resetInstance(null);
        }

        String json = writer.toString();
        JsonObject jsonObject = new Gson().fromJson(json, JsonObject.class);
        JsonObject run = jsonObject.getAsJsonArray("runs").get(0).getAsJsonObject();
        JsonObject tool = run.getAsJsonObject("tool");
        JsonArray extensions = tool.getAsJsonArray("extensions");

        assertThat(extensions.size(), is(1));
        JsonObject extension = extensions.get(0).getAsJsonObject();

        assertThat(extension.get("name").getAsString(), is("pluginId"));
        assertThat(extension.get("version").getAsString(), is("version"));
    }

    @Test
    void testSourceLocation() throws IOException {
        Path tmpDir = Files.createTempDirectory("spotbugs");
        new File(tmpDir.toFile(), "SampleClass.java").createNewFile();
        SourceFinder sourceFinder = reporter.getProject().getSourceFinder();
        sourceFinder.setSourceBaseList(Collections.singleton(tmpDir.toString()));

        BugPattern bugPattern = new BugPattern("TYPE", "abbrev", "category", false, "shortDescription",
                "longDescription", "detailText", "https://example.com/help.html", 0);
        DetectorFactoryCollection.instance().registerBugPattern(bugPattern);

        reporter.reportBug(new BugInstance(bugPattern.getType(), 0).addInt(10).addClass("SampleClass"));
        reporter.finish();

        String json = writer.toString();
        JsonObject jsonObject = new Gson().fromJson(json, JsonObject.class);
        JsonObject run = jsonObject.getAsJsonArray("runs").get(0).getAsJsonObject();

        JsonObject originalUriBaseIds = run.getAsJsonObject("originalUriBaseIds");
        String uriBaseId = takeFirstKey(originalUriBaseIds).get();
        assertThat(URI.create(originalUriBaseIds.getAsJsonObject(uriBaseId).get("uri").getAsString()), is(tmpDir.toUri()));

        JsonArray results = run.getAsJsonArray("results");
        assertThat(results.size(), is(1));
        JsonObject result = results.get(0).getAsJsonObject();
        JsonObject artifactLocation = result.getAsJsonArray("locations").get(0).getAsJsonObject().getAsJsonObject("physicalLocation").getAsJsonObject(
                "artifactLocation");
        String relativeUri = artifactLocation.get("uri").getAsString();
        assertThat("relative URI that can be resolved by the uriBase",
                relativeUri, is("SampleClass.java"));
        assertThat(artifactLocation.get("uriBaseId").getAsString(), is(uriBaseId));
    }

    @Test
    void testCweTaxonomy() throws IOException {
        String type = "TYPE_WITH_CWE";
        int cweid = 502;

        Path tmpDir = Files.createTempDirectory("spotbugs");
        new File(tmpDir.toFile(), "SampleClass.java").createNewFile();
        SourceFinder sourceFinder = reporter.getProject().getSourceFinder();
        sourceFinder.setSourceBaseList(Collections.singleton(tmpDir.toString()));

        BugPattern bugPattern = new BugPattern(type, "abbrev", "category", false, "shortDescription",
                "longDescription", "detailText", "https://example.com/help.html", cweid);
        DetectorFactoryCollection.instance().registerBugPattern(bugPattern);

        reporter.reportBug(new BugInstance(bugPattern.getType(), 0).addInt(10)
                .addClass("SampleClass"));
        reporter.finish();

        String json = writer.toString();
        JsonObject jsonObject = new Gson().fromJson(json, JsonObject.class);
        JsonObject run = jsonObject.getAsJsonArray("runs").get(0).getAsJsonObject();

        /* test rules part */
        JsonObject tool = run.getAsJsonObject("tool");
        JsonObject driver = tool.getAsJsonObject("driver");
        JsonObject rule = driver.getAsJsonArray("rules").get(0).getAsJsonObject();
        JsonObject relationship = rule.getAsJsonArray("relationships").get(0).getAsJsonObject();

        assertThat(rule.get("id").getAsString(), is(type));
        assertThat(relationship.getAsJsonObject("target").get("id").getAsInt(), is(cweid));
        assertThat(relationship.getAsJsonArray("kinds").get(0).getAsString(), is("superset"));

        /* test supported taxonomies part */
        assertThat(driver.getAsJsonArray("supportedTaxonomies").get(0).getAsJsonObject().get("name").getAsString(),
                is("CWE"));

        /* test taxonomies */
        JsonArray taxonomies = run.getAsJsonArray("taxonomies");
        assertThat(taxonomies.size(), is(1));

        JsonObject cweTaxonomy = taxonomies.get(0).getAsJsonObject();
        assertThat(cweTaxonomy.get("organization").getAsString(), is("MITRE"));
        assertThat(cweTaxonomy.get("name").getAsString(), is("CWE"));

        JsonArray taxa = cweTaxonomy.getAsJsonArray("taxa");
        assertThat(taxonomies.size(), is(1));

        JsonObject cwe502taxon = taxa.get(0).getAsJsonObject();
        assertThat(cwe502taxon.get("id").getAsInt(), is(cweid));
        assertThat(cwe502taxon.get("shortDescription").getAsJsonObject().get("text").getAsString(),
                is("Deserialization of Untrusted Data"));
    }

    @Test
    void testNullInResultsOrTaxa() {
        reporter.finish();

        String json = writer.toString();
        JsonObject jsonObject = new Gson().fromJson(json, JsonObject.class);
        JsonObject run = jsonObject.getAsJsonArray("runs").get(0).getAsJsonObject();

        // "results" may be empty or null, but not missing,
        // https://docs.oasis-open.org/sarif/sarif/v2.1.0/errata01/os/sarif-v2.1.0-errata01-os-complete.html#_Toc141790757
        JsonElement results = run.get("results");
        assertNotNull(results);
        if (results != JsonNull.INSTANCE) {
            assertThat(results.getAsJsonArray().size(), is(0));
        }

        // "taxonomies" may not be or contain null, but may be missing
        // https://docs.oasis-open.org/sarif/sarif/v2.1.0/errata01/os/sarif-v2.1.0-errata01-os-complete.html#_Toc141790742
        JsonElement taxonomies = run.get("taxonomies");
        assertThat(taxonomies, not(JsonNull.INSTANCE));
        if (taxonomies != null) {
            assertThat(taxonomies.getAsJsonArray().size(), is(0));
        }
    }

    @Test
    void testInvocationSuccessfulOnBugPresence() {
        BugPattern bugPattern = new BugPattern("TYPE", "abbrev", "category", false, "shortDescription",
                "longDescription", "detailText", "https://example.com/help.html", 0);
        DetectorFactoryCollection.instance().registerBugPattern(bugPattern);

        reporter.reportBug(new BugInstance(bugPattern.getType(), 0).addInt(10).addClass("the/target/Class"));
        reporter.finish();

        String json = writer.toString();
        JsonObject jsonObject = new Gson().fromJson(json, JsonObject.class);
        JsonObject run = jsonObject.getAsJsonArray("runs").get(0).getAsJsonObject();
        JsonObject invocation = run.getAsJsonArray("invocations").get(0).getAsJsonObject();

        assertThat(invocation.get("exitCode").getAsInt(), is(1));
        assertThat(invocation.get("exitCodeDescription").getAsString(), is("BUGS FOUND"));
        assertThat(invocation.get("executionSuccessful").getAsBoolean(), is(true));
    }

    @Test
    void testUnknownSourceFileDoesNotWriteStackTraceToStderr() {
        BugPattern bugPattern = new BugPattern("TYPE", "abbrev", "category", false, "shortDescription",
                "longDescription", "detailText", "https://example.com/help.html", 0);
        DetectorFactoryCollection.instance().registerBugPattern(bugPattern);

        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        PrintStream originalErr = System.err;
        try {
            System.setErr(new PrintStream(stderr, true, StandardCharsets.UTF_8));
            reporter.reportBug(new BugInstance(bugPattern.getType(), 0)
                    .addClass("org.hsqldb.lib.SampleClass")
                    .addSourceLine(new SourceLineAnnotation("org.hsqldb.lib.SampleClass",
                            SourceLineAnnotation.UNKNOWN_SOURCE_FILE, 1, 1, 0, 0)));
            reporter.finish();
        } finally {
            System.setErr(originalErr);
        }

        String stderrOutput = stderr.toString(StandardCharsets.UTF_8);
        assertThat(stderrOutput, not(containsString("URISyntaxException")));
        assertThat(stderrOutput, not(containsString("Location$ArtifactLocation")));

        String json = writer.toString();
        JsonObject jsonObject = new Gson().fromJson(json, JsonObject.class);
        JsonObject result = jsonObject.getAsJsonArray("runs").get(0).getAsJsonObject()
                .getAsJsonArray("results").get(0).getAsJsonObject();
        JsonObject location = result.getAsJsonArray("locations").get(0).getAsJsonObject();

        assertFalse(location.has("physicalLocation"));
        assertThat(location.getAsJsonArray("logicalLocations").get(0).getAsJsonObject()
                .get("fullyQualifiedName").getAsString(), is("org.hsqldb.lib.SampleClass"));
    }

    @Test
    void testKnownSourceFileWithoutSourceBaseUsesFullFormattedPathWithoutLineSuffix() {
        BugPattern bugPattern = new BugPattern("TYPE", "abbrev", "category", false, "shortDescription",
                "longDescription", "detailText", "https://example.com/help.html", 0);
        DetectorFactoryCollection.instance().registerBugPattern(bugPattern);

        reporter.reportBug(new BugInstance(bugPattern.getType(), 0)
                .addClass("org.hsqldb.lib.SampleClass", "SampleClass.java")
                .addSourceLine(new SourceLineAnnotation("org.hsqldb.lib.SampleClass",
                        "SampleClass.java", 1, 1, 0, 0)));
        reporter.finish();

        String json = writer.toString();
        JsonObject jsonObject = new Gson().fromJson(json, JsonObject.class);
        JsonObject artifactLocation = jsonObject.getAsJsonArray("runs").get(0).getAsJsonObject()
                .getAsJsonArray("results").get(0).getAsJsonObject()
                .getAsJsonArray("locations").get(0).getAsJsonObject()
                .getAsJsonObject("physicalLocation")
                .getAsJsonObject("artifactLocation");

        assertThat(artifactLocation.get("uri").getAsString(), is("org/hsqldb/lib/SampleClass.java"));
        assertFalse(artifactLocation.has("uriBaseId"));
    }

    Optional<String> takeFirstKey(JsonObject object) {
        return object.keySet().stream().findFirst();
    }

    /**
     * The report is read by other tools, so its values must not depend on the language of the machine: in Turkish the
     * lower case of {@code I} is not {@code i}, and in Arabic numbers may be formatted with other digits.
     */
    @ParameterizedTest
    @ValueSource(strings = { "tr-TR", "ar-EG" })
    void testValuesDoNotDependOnDefaultLocale(String languageTag) {
        BugPattern bugPattern = new BugPattern("BUG_TYPE", "abbrev", "MT_CORRECTNESS", false, "describing about this bug type...",
                "describing about this bug type with value {0}...", "detailText", null, 0);
        DetectorFactoryCollection.instance().registerBugPattern(bugPattern);

        Locale defaultLocale = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag(languageTag));
            BugInstance bug = new BugInstance(bugPattern.getType(), Priorities.NORMAL_PRIORITY).addInt(10).addClass("the/target/Class");
            assertThat(Level.fromBugRank(bug.getBugRank()), is(Level.WARNING));
            reporter.reportBug(bug);
            reporter.logError("Unexpected Error");
            reporter.finish();
        } finally {
            Locale.setDefault(defaultLocale);
        }

        JsonObject run = new Gson().fromJson(writer.toString(), JsonObject.class).getAsJsonArray("runs").get(0).getAsJsonObject();
        JsonObject rule = run.getAsJsonObject("tool").getAsJsonObject("driver").getAsJsonArray("rules").get(0).getAsJsonObject();
        assertThat(rule.getAsJsonObject("messageStrings").getAsJsonObject("default").get("text").getAsString(),
                is("describing about this bug type with value {0}..."));

        JsonObject result = run.getAsJsonArray("results").get(0).getAsJsonObject();
        assertThat(result.get("level").getAsString(), is("warning"));

        JsonObject notification = run.getAsJsonArray("invocations").get(0).getAsJsonObject()
                .getAsJsonArray("toolExecutionNotifications").get(0).getAsJsonObject();
        assertThat(notification.getAsJsonObject("descriptor").get("id").getAsString(), is("spotbugs-error-0"));
    }
}
