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

        assertBugTypeCount("FL_FLOATS_AS_LOOP_COUNTERS", 12);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "decrementFloat", 6);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "incrementBeforePrint", 14);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "decrementDoubleBeforePrint", 22);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "incrementInHigherLocalSlot", 30);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "resetBeforeBreak", 55);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "resetBeforeReturn", 68);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "incrementByTwoValues", 102);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "addFloatCounterToStep", 110);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "addDoubleCounterToStep", 118);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "floatCounterFromParameter", 150);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "doubleCounterFromParameter", 157);
        assertBugInMethodAtLine("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "incrementByConditionalValue", 172);
        assertNoBugInMethod("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "unrelatedFloatUpdate");
        assertNoBugInMethod("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "updateBeforeConditionalAndBreak");
        assertNoBugInMethod("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "valueComputedBeforeLoop");
        assertNoBugInMethod("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "freshValuePlusConstant");
        assertNoBugInMethod("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "updateBeforeBreak");
        assertNoBugInMethod("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "overwrittenAfterUpdate");
        assertNoBugInMethod("FL_FLOATS_AS_LOOP_COUNTERS", "ghIssues.Issue2241", "measurementFromCopy");
    }
}
