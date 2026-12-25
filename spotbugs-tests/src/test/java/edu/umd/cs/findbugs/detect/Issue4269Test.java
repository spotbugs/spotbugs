package edu.umd.cs.findbugs.detect;

import edu.umd.cs.findbugs.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

class Issue4269Test extends AbstractIntegrationTest {

    @Test
    void contradictoryInstanceofDoesNotReportNpAlwaysNull() {
        performAnalysis("ghIssues/Issue4269.class");

        assertNoBugInMethod("NP_ALWAYS_NULL", "ghIssues.Issue4269", "contradictoryInstanceof");
        assertNoBugInMethod("NP_ALWAYS_NULL", "ghIssues.Issue4269", "contradictoryInstanceofAfterNarrowing");
    }
}
