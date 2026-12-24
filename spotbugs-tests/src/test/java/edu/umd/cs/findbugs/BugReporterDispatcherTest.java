package edu.umd.cs.findbugs;

import edu.umd.cs.findbugs.charsets.UTF8;
import edu.umd.cs.findbugs.classfile.DescriptorFactory;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;

class BugReporterDispatcherTest {

    @Test
    void createWithNoReportToDelegate() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> {
            new BugReportDispatcher(new ArrayList<>());
        });
    }

    @Test
    void dispatchingMethod() {
        SortingBugReporter bugReporter = new SortingBugReporter();
        ByteArrayOutputStream outStream = new ByteArrayOutputStream();
        bugReporter.setOutputStream(new PrintStream(outStream, false, StandardCharsets.UTF_8));

        BugReportDispatcher dispatcher = new BugReportDispatcher(Arrays.asList(bugReporter));
        dispatcher.setErrorVerbosity(BugReporter.NORMAL);
        dispatcher.getProjectStats();
        dispatcher.getBugCollection();
        dispatcher.logError("dispatchingMethod");
        dispatcher.logError("dispatchingMethod", new Exception());
        dispatcher.observeClass(DescriptorFactory.instance().getClassDescriptor("some/UnknownClass"));
        dispatcher.addObserver(bugInstance -> {
        });
        dispatcher.reportMissingClass(DescriptorFactory.instance().getClassDescriptor("some/UnknownClass"));
        dispatcher.reportMissingClass(new ClassNotFoundException());

        PrintStream stderr = System.err;
        try {
            System.setErr(UTF8.printStream(new ByteArrayOutputStream()));
            dispatcher.reportQueuedErrors();
            dispatcher.finish();
        } finally {
            System.setErr(stderr);
        }

        assertThat(bugReporter.getQueuedErrors().size(), is(2));
    }

    @Test
    void finishCopiesClassStatsWithoutChangingWarningCounts() {
        try (Project project = new Project()) {
            BugCollectionBugReporter first = new BugCollectionBugReporter(project);
            BugCollectionBugReporter second = new BugCollectionBugReporter(project);
            BugReportDispatcher dispatcher = new BugReportDispatcher(Arrays.asList(first, second));
            dispatcher.getProjectStats().addClass("example.Sample", "Sample.java", false, 10);

            // Give the second report an extra warning so copying counts from the first would be visible.
            BugInstance warning = new BugInstance("NP_ALWAYS_NULL", Priorities.HIGH_PRIORITY).addClass("example.Sample", "Sample.java");
            first.getBugCollection().add(warning);
            second.getBugCollection().add(warning);
            second.getBugCollection().add(new BugInstance("DLS_DEAD_LOCAL_STORE", Priorities.NORMAL_PRIORITY)
                    .addClass("example.Sample", "Sample.java"));

            dispatcher.finish();

            assertReportStats(first.getProjectStats(), 1);
            assertReportStats(second.getProjectStats(), 2);
        }
    }

    private static void assertReportStats(ProjectStats stats, int expectedWarnings) {
        PackageStats pkg = stats.getPackageStats().iterator().next();
        PackageStats.ClassStats cls = pkg.getClassStatsOrNull("example.Sample");
        assertThat(stats.getNumClasses(), is(1));
        assertThat(stats.getTotalBugs(), is(expectedWarnings));
        assertThat(pkg.getTotalBugs(), is(expectedWarnings));
        Assertions.assertNotNull(cls);
        assertThat(cls.getTotalBugs(), is(expectedWarnings));
        assertThat(cls.size(), is(10));
    }

    @Test
    void exceptionsAreSuppressed() {
        BugReportDispatcher dispatcher = new BugReportDispatcher(Arrays.asList(new BrokenBugReporter(), new BrokenBugReporter()));
        try {
            dispatcher.logError("try to throw an error");
            fail();
        } catch (BrokenBugReporterException e) {
            assertThat(e.getSuppressed().length, is(1));
            assertThat(e.getSuppressed()[0], is(instanceOf(BrokenBugReporterException.class)));
        }
    }

    static final class BrokenBugReporterException extends RuntimeException {
    }
    static final class BrokenBugReporter extends PrintingBugReporter {
        @Override
        public void logError(String message) {
            throw new BrokenBugReporterException();
        }
    }
}
