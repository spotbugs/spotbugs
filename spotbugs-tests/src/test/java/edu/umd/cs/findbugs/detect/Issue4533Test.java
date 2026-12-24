package edu.umd.cs.findbugs.detect;

import org.junit.jupiter.api.Test;

import edu.umd.cs.findbugs.AbstractIntegrationTest;

class Issue4533Test extends AbstractIntegrationTest {

    @Test
    void unmodifiableCollectionFieldIsNotExposed() {
        performAnalysis("ghIssues/Issue4533.class");

        // The unmodifiableCollection-backed field must not be reported,
        // while the plain mutable collection still is.
        assertNoBugInMethod("EI_EXPOSE_REP", "Issue4533", "getNames");
        assertBugInMethodAtField("EI_EXPOSE_REP", "Issue4533", "getMutableNames", "mutableNames");
        assertBugTypeCount("EI_EXPOSE_REP", 1);
    }
}
