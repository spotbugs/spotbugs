package edu.umd.cs.findbugs.detect;

import edu.umd.cs.findbugs.AbstractIntegrationTest;
import edu.umd.cs.findbugs.ClassScreener;
import org.junit.jupiter.api.Test;

class Issue2700Test extends AbstractIntegrationTest {
    private static final String BUG = "NP_UNWRITTEN_PUBLIC_OR_PROTECTED_FIELD";
    private static final String CHILD = "ghIssues.Issue2700$Child";
    private static final String[] INPUTS = { "ghIssues/Issue2700.class", "ghIssues/Issue2700$Child.class" };

    @Test
    void fullAnalysis() {
        performAnalysis(INPUTS);
        assertNoMissingClasses();
        assertBugAtField("UWF_NULL_FIELD", "ghIssues.Issue2700", "alwaysNull");
        assertNoBugInMethod(BUG, CHILD, "readInitialized");
        assertBugInMethodAtField(BUG, CHILD, "readNull", "alwaysNull");
    }

    @Test
    void onlyAnalyzeChild() {
        ClassScreener screener = new ClassScreener();
        screener.addAllowedClass(CHILD);
        performAnalysis(engine -> engine.setClassScreener(screener), INPUTS);
        assertNoMissingClasses();
        assertNoBugType("UWF_NULL_FIELD");
        assertNoBugInMethod(BUG, CHILD, "readInitialized");
        assertBugInMethodAtField(BUG, CHILD, "readNull", "alwaysNull");
        assertBugInMethodAtField(BUG, CHILD, "readArgument", "argument");
    }
}
