package edu.umd.cs.findbugs.detect;

import org.junit.jupiter.api.Test;

import edu.umd.cs.findbugs.AbstractIntegrationTest;

class DontUseFloatsAsLoopCountersTest extends AbstractIntegrationTest {

    @Test
    void testChecks() {
        performAnalysis("DontUseFloatsAsLoopCounters.class");
        assertBugTypeCount("FL_FLOATS_AS_LOOP_COUNTERS", 3);

        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "DontUseFloatsAsLoopCounters", "test1", 8);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "DontUseFloatsAsLoopCounters", "test2", 15);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "DontUseFloatsAsLoopCounters", "test3", 21);
    }

    @Test
    void testFloatMath() {
        performAnalysis("FloatMath.class");

        assertBugTypeCount("FL_FLOATS_AS_LOOP_COUNTERS", 1);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "FloatMath", "main", 5);
    }

    @Test
    void testIssue2241() {
        performAnalysis("ghIssues/Issue2241.class");

        assertBugTypeCount("FL_FLOATS_AS_LOOP_COUNTERS", 4);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "decrementFloat", 6);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "incrementBeforePrint", 14);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "decrementDoubleBeforePrint", 22);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "incrementInHigherLocalSlot", 30);
        assertNoBugInMethod("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "unrelatedFloatUpdate");
    }
}
