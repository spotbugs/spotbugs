package edu.umd.cs.findbugs.detect;

import edu.umd.cs.findbugs.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

class Issue4271Test extends AbstractIntegrationTest {

    @Test
    void testFreshBoxFieldAssignedFalse() {
        performAnalysis("ghIssues/Issue4271.class", "ghIssues/Issue4271$Box.class");

        assertNoBugInMethod("NP_ALWAYS_NULL", "ghIssues.Issue4271", "freshBoxFieldAssignedFalse");
    }
}
