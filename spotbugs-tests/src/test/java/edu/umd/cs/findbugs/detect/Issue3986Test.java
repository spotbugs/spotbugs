package edu.umd.cs.findbugs.detect;

import org.junit.jupiter.api.Test;

import edu.umd.cs.findbugs.AbstractIntegrationTest;

class Issue3986Test extends AbstractIntegrationTest {

    @Test
    void testDirectFieldDereferenceInSynchronizedMethod() {
        performAnalysis("ghIssues/Issue3986.class");

        assertBugTypeCount("IS2_INCONSISTENT_SYNC", 1);
        assertBugAtField("IS2_INCONSISTENT_SYNC", "Issue3986", "data");
    }

    @Test
    void testFieldDereferenceWithNullCheck() {
        performAnalysis("ghIssues/Issue3986WithNullCheck.class");

        assertBugTypeCount("IS2_INCONSISTENT_SYNC", 1);
    }

    @Test
    void testUnlockedDereferenceDoesNotSuppressWarning() {
        performAnalysis("ghIssues/Issue3986UnlockedDereference.class");

        assertBugTypeCount("IS2_INCONSISTENT_SYNC", 1);
        assertBugAtField("IS2_INCONSISTENT_SYNC", "Issue3986UnlockedDereference", "data");
    }
}
