package edu.umd.cs.findbugs.detect;

import org.junit.jupiter.api.Test;

import edu.umd.cs.findbugs.AbstractIntegrationTest;

class Issue3668Test extends AbstractIntegrationTest {

    @Test
    void testNullGuards() {
        performAnalysis("ghIssues/Issue3668.class");

        assertBugInMethodCount("NN_NAKED_NOTIFY", "ghIssues.Issue3668", "guardedNotify", 1);
        assertBugInMethodCount("NN_NAKED_NOTIFY", "ghIssues.Issue3668", "guardedNotifyAll", 1);
        assertBugInMethodCount("NN_NAKED_NOTIFY", "ghIssues.Issue3668", "guardedUpdate", 0);
    }
}
