package edu.umd.cs.findbugs.detect;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;

import edu.umd.cs.findbugs.AbstractIntegrationTest;
import edu.umd.cs.findbugs.BugInstance;
import edu.umd.cs.findbugs.test.matcher.BugInstanceMatcher;
import edu.umd.cs.findbugs.test.matcher.BugInstanceMatcherBuilder;
import org.junit.jupiter.api.Test;

/**
 * @see <a href="https://github.com/spotbugs/spotbugs/issues/4426">GitHub issue #4426</a>
 */
class Issue4426Test extends AbstractIntegrationTest {

    /** Line of {@code sink += n0.v;} in the branch and loop samples. */
    private static final int DEREFERENCE_LINE = 12;

    @Test
    void testNullAssignedUnderBranch() {
        performAnalysis("ghIssues/issue4426/seed/Exit.class",
                "ghIssues/issue4426/seed/Exit$Node.class");

        assertBugInMethodAtLine("NP_NULL_ON_SOME_PATH", "ghIssues.issue4426.seed.Exit", "main", DEREFERENCE_LINE);
    }

    @Test
    void testNullAssignedInsideLoopBody() {
        performAnalysis("ghIssues/issue4426/variant/Exit.class",
                "ghIssues/issue4426/variant/Exit$Node.class");

        assertThat(getBugCollection(), anyOf(
                hasItem(npAtDereference("NP_NULL_ON_SOME_PATH", "ghIssues.issue4426.variant.Exit")),
                hasItem(npAtDereference("NP_ALWAYS_NULL", "ghIssues.issue4426.variant.Exit"))));
    }

    @Test
    void testNullAssignedInsideLoopWithArrayLengthCondition() {
        performAnalysis("ghIssues/issue4426/ArrayLengthLoop.class",
                "ghIssues/issue4426/ArrayLengthLoop$Node.class");
        assertThat(getBugCollection(), anyOf(
                hasItem(npAtDereference("NP_NULL_ON_SOME_PATH", "ghIssues.issue4426.ArrayLengthLoop")),
                hasItem(npAtDereference("NP_ALWAYS_NULL", "ghIssues.issue4426.ArrayLengthLoop"))));
    }

    @Test
    void testNullAssignedInsideLoopWithStaticCondition() {
        performAnalysis("ghIssues/issue4426/StaticConditionLoop.class",
                "ghIssues/issue4426/StaticConditionLoop$Node.class");

        assertBugInMethodAtLine("NP_NULL_ON_SOME_PATH", "ghIssues.issue4426.StaticConditionLoop", "f", 19);
    }

    @Test
    void testLoopUntilNonNullIsSafe() {
        performAnalysis("ghIssues/issue4426/LoopUntilNonNull.class",
                "ghIssues/issue4426/LoopUntilNonNull$Node.class");

        for (String bugType : new String[] { "NP_NULL_ON_SOME_PATH", "NP_ALWAYS_NULL",
            "NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE" }) {
            assertNoBugInMethod(bugType, "ghIssues.issue4426.LoopUntilNonNull", "main");
        }
    }

    @Test
    void testNonNullExitWithLiteralNullBackEdgeIsSafe() {
        performAnalysis("ghIssues/issue4426/LiteralNullBackEdge.class");

        assertNoNullnessWarnings();
    }

    @Test
    void testNonNullExitWithPhiOfConstantsIsSafe() {
        performAnalysis("ghIssues/issue4426/PhiWithConstantInputs.class");

        assertNoNullnessWarnings();
    }

    @Test
    void testNullOverwrittenInsideLoopBodyIsSafe() {
        performAnalysis("ghIssues/issue4426/OverwrittenInLoop.class",
                "ghIssues/issue4426/OverwrittenInLoop$Node.class");

        for (String bugType : new String[] { "NP_NULL_ON_SOME_PATH", "NP_ALWAYS_NULL", "NP_GUARANTEED_DEREF" }) {
            assertNoBugInMethod(bugType, "ghIssues.issue4426.OverwrittenInLoop", "main");
        }
    }

    private void assertNoNullnessWarnings() {
        assertThat(getBugCollection().getCollection().stream()
                .map(BugInstance::getType)
                .filter(type -> type.startsWith("NP_"))
                .toList(), empty());
    }

    private static BugInstanceMatcher npAtDereference(String bugType, String className) {
        return new BugInstanceMatcherBuilder()
                .bugType(bugType)
                .inClass(className)
                .inMethod("main")
                .atLine(DEREFERENCE_LINE)
                .build();
    }
}
