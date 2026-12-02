package edu.umd.cs.findbugs.detect;

import edu.umd.cs.findbugs.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

/**
 * @see <a href="https://github.com/spotbugs/spotbugs/issues/4427">GitHub issue #4427</a>
 */
class Issue4427Test extends AbstractIntegrationTest {

    /** Line of {@code b0.append(sink);} in the samples. */
    private static final int DEREFERENCE_LINE = 14;

    @Test
    void testLoopWithoutCopy() {
        performAnalysis("ghIssues/issue4427/Seed.class");

        assertBugInMethodAtLine("NP_NULL_ON_SOME_PATH", "ghIssues.issue4427.Seed", "main", DEREFERENCE_LINE);
    }

    @Test
    void testCopyInsideLoopBody() {
        performAnalysis("ghIssues/issue4427/Variant.class");

        assertBugInMethodAtLine("NP_NULL_ON_SOME_PATH", "ghIssues.issue4427.Variant", "main", DEREFERENCE_LINE);
    }

    @Test
    void testCopyInsideLoopBodyWithoutDereferenceOfNull() {
        performAnalysis("ghIssues/issue4427/Guarded.class");

        assertNoBugType("NP_NULL_ON_SOME_PATH");
        assertNoBugType("NP_ALWAYS_NULL");
        assertNoBugType("NP_LOAD_OF_KNOWN_NULL_VALUE");
    }
}
