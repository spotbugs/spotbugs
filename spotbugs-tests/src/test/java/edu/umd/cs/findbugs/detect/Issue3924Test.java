package edu.umd.cs.findbugs.detect;

import edu.umd.cs.findbugs.AbstractIntegrationTest;
import edu.umd.cs.findbugs.annotations.Confidence;
import org.junit.jupiter.api.Test;

/**
 * @see <a href="https://github.com/spotbugs/spotbugs/issues/3924">GitHub issue #3924</a>
 */
class Issue3924Test extends AbstractIntegrationTest {

    @Test
    void testIssue() {
        // performAnalysis() fails if any analysis error is reported
        performAnalysis("ghIssues/Issue3924.class");

        assertBugTypeCount("RCN_REDUNDANT_NULLCHECK_OF_NONNULL_VALUE", 3);
        assertBugInMethodAtLine("RCN_REDUNDANT_NULLCHECK_OF_NONNULL_VALUE", "Issue3924", "checkNonNull", 10);
        assertBugInMethodAtLine("RCN_REDUNDANT_NULLCHECK_OF_NONNULL_VALUE", "Issue3924", "checkNonNullInReachableCode", 41);
        assertBugInMethodAtLineWithConfidence("RCN_REDUNDANT_NULLCHECK_OF_NONNULL_VALUE", "Issue3924", "checkNonNullInsideExpression", 49,
                Confidence.MEDIUM);
        assertBugTypeCount("RCN_REDUNDANT_COMPARISON_OF_NULL_AND_NONNULL_VALUE", 1);
        assertBugInMethodAtLine("RCN_REDUNDANT_COMPARISON_OF_NULL_AND_NONNULL_VALUE", "Issue3924", "compareNonNullToNull", 21);
        assertBugTypeCount("RCN_REDUNDANT_COMPARISON_TWO_NULL_VALUES", 1);
        assertBugInMethodAtLine("RCN_REDUNDANT_COMPARISON_TWO_NULL_VALUES", "Issue3924", "compareTwoNulls", 32);
    }
}
