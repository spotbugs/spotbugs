package edu.umd.cs.findbugs.detect;

import org.junit.jupiter.api.Test;

import edu.umd.cs.findbugs.AbstractIntegrationTest;

class Issue4428Test extends AbstractIntegrationTest {

    @Test
    void reportsDeadLocalStoreInLambdaBody() {
        performAnalysis("ghIssues/Issue4428.class",
                "ghIssues/Issue4428$1.class");

        assertBugTypeCount("DLS_DEAD_LOCAL_STORE", 3);

        // Dead store in an ordinary method body is reported
        assertBugAtVar("DLS_DEAD_LOCAL_STORE", "Issue4428", "ordinaryMethod", "t", 6);

        // Dead store inside an anonymous class method body is reported
        assertBugAtVar("DLS_DEAD_LOCAL_STORE", "Issue4428$1", "run", "t", 20);

        // Dead store inside a lambda body must be reported like the two above
        assertBugInMethodAtVariable("DLS_DEAD_LOCAL_STORE", "Issue4428", "lambda$lambdaMethod$0", "t");
    }
}
