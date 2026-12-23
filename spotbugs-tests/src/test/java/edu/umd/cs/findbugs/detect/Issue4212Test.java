package edu.umd.cs.findbugs.detect;

import org.junit.jupiter.api.Test;

import edu.umd.cs.findbugs.AbstractIntegrationTest;

/**
 * {@code FindDoubleCheck} only reported a double-checked lock when the re-read
 * inside the synchronized block was a plain field assignment followed by a null
 * check within a short opcode window. When the re-read goes through an identity
 * call, the null check falls outside that window and the detector stayed silent
 * even though the locking idiom is unchanged.
 *
 * @see <a href="https://github.com/spotbugs/spotbugs/issues/4212">#4212</a>
 */
class Issue4212Test extends AbstractIntegrationTest {

    private static final String BUG_TYPE = "DC_DOUBLECHECK";

    @Test
    void plainAssignmentIsReported() {
        performAnalysis("ghIssues/issue4212/DoubleCheckThroughIdentityCall.class");

        assertBugTypeCount(BUG_TYPE, 3);
        assertBugInMethodAtField(BUG_TYPE, "DoubleCheckThroughIdentityCall", "getDirect", "direct");
        assertBugInMethodAtField(BUG_TYPE, "DoubleCheckThroughIdentityCall", "getWrapped", "wrapped");
        assertBugInMethodAtField(BUG_TYPE, "DoubleCheckThroughIdentityCall", "getTwiceWrapped", "twiceWrapped");
    }
}
