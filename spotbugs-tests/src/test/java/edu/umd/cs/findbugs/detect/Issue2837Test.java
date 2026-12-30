package edu.umd.cs.findbugs.detect;

import edu.umd.cs.findbugs.AbstractIntegrationTest;
import edu.umd.cs.findbugs.annotations.Confidence;
import org.apache.bcel.Const;
import org.junit.jupiter.api.Test;

class Issue2837Test extends AbstractIntegrationTest {

    @Test
    void testIssue() {
        performAnalysis("ghIssues/Issue2837.class",
                "ghIssues/Issue2837$InvokedNegation.class",
                "ghIssues/Issue2837$EagerFactory.class",
                "ghIssues/Issue2837$OverriddenNegation.class",
                "ghIssues/Issue2837$OverriddenNegation$EagerPredicate.class",
                "ghIssues/Issue2837$DeferredCombinators.class",
                "ghIssues/Issue2837$DeferredCombinators$InheritedPredicate.class",
                "ghIssues/Issue2837$StoredThenInvoked.class",
                "ghIssues/Issue2837$UnknownReceiver.class");

        String bug = "MC_OVERRIDABLE_METHOD_CALL_IN_CONSTRUCTOR";
        assertBugTypeCount(bug, 9);
        assertBugInMethodAtLineWithConfidence(bug, "Issue2837",
                Const.CONSTRUCTOR_NAME, 22, Confidence.LOW);
        assertBugInMethodAtLineWithConfidence(bug, "Issue2837$InvokedNegation",
                Const.CONSTRUCTOR_NAME, 34, Confidence.LOW);
        assertBugInMethodAtLineWithConfidence(bug, "Issue2837$EagerFactory",
                Const.CONSTRUCTOR_NAME, 47, Confidence.LOW);
        assertBugInMethodAtLineWithConfidence(bug, "Issue2837$OverriddenNegation",
                Const.CONSTRUCTOR_NAME, 63, Confidence.LOW);
        assertNoBugInClass(bug, "Issue2837$DeferredCombinators");
        assertBugInMethodAtLineWithConfidence(bug, "Issue2837$StoredThenInvoked", Const.CONSTRUCTOR_NAME, 99, Confidence.LOW);
        assertBugInMethodAtLineWithConfidence(bug, "Issue2837$StoredThenInvoked", Const.CONSTRUCTOR_NAME, 100, Confidence.LOW);
        assertBugInMethodAtLineWithConfidence(bug, "Issue2837$StoredThenInvoked", Const.CONSTRUCTOR_NAME, 101, Confidence.LOW);
        assertBugInMethodAtLineWithConfidence(bug, "Issue2837$StoredThenInvoked", Const.CONSTRUCTOR_NAME, 102, Confidence.LOW);
        assertBugInMethodAtLineWithConfidence(bug, "Issue2837$UnknownReceiver", Const.CONSTRUCTOR_NAME, 131, Confidence.LOW);
    }

    @Test
    void distinguishesFieldStorageFromConstructorTimeUse() {
        performAnalysis("ghIssues/Issue2837$Replaced.class",
                "ghIssues/Issue2837$Copied.class",
                "ghIssues/Issue2837$Published.class");

        String bug = "MC_OVERRIDABLE_METHOD_CALL_IN_CONSTRUCTOR";
        assertNoBugInClass(bug, "Issue2837$Replaced");
        assertNoBugInClass(bug, "Issue2837$Copied");
        assertBugTypeCount(bug, 1);
        assertBugInMethodAtLineWithConfidence(bug, "Issue2837$Published",
                Const.CONSTRUCTOR_NAME, 167, Confidence.LOW);
    }

    @Test
    void keepsWarningsWhenAnInvokedCallbackCouldReachTheStoredReference() {
        String fixture = "DeferredLifecycleMethodReferences";
        performAnalysis("overridableMethodCall/" + fixture + ".class");

        String cloneBug = "MC_OVERRIDABLE_METHOD_CALL_IN_CLONE";
        assertBugTypeCount(cloneBug, 2);
        assertBugInMethodAtLine(cloneBug, fixture, "clone", 17);
        assertBugInMethodAtLine(cloneBug, fixture, "clone", 19);

        String readObjectBug = "MC_OVERRIDABLE_METHOD_CALL_IN_READ_OBJECT";
        assertBugTypeCount(readObjectBug, 2);
        assertBugInMethodAtLine(readObjectBug, fixture, "readObject", 26);
        assertBugInMethodAtLine(readObjectBug, fixture, "readObject", 28);
    }

    @Test
    void reportsReferencesStoredAfterReceiverEscapes() {
        String fixture = "DeferredLifecycleMethodReferences$EscapedReceiver";
        performAnalysis("overridableMethodCall/" + fixture + ".class",
                "overridableMethodCall/" + fixture + "$Access.class");

        String cloneBug = "MC_OVERRIDABLE_METHOD_CALL_IN_CLONE";
        assertBugTypeCount(cloneBug, 1);
        assertBugInMethodAtLine(cloneBug, fixture, "clone", 52);

        String readObjectBug = "MC_OVERRIDABLE_METHOD_CALL_IN_READ_OBJECT";
        assertBugTypeCount(readObjectBug, 1);
        assertBugInMethodAtLine(readObjectBug, fixture, "readObject", 60);
    }

    @Test
    void reportsReferencesStoredAfterReceiverIsPublishedByAnInstanceCall() {
        reportsReferencesAfterPublication("ReceiverCall", 98, 106);
    }

    @Test
    void reportsReferencesStoredAfterReceiverIsPublishedInAClosure() {
        reportsReferencesAfterPublication("CapturedReceiver", 132, 140);
    }

    @Test
    void reportsReferencesAfterInvokingClosuresThatUseTheReceiver() {
        String fixture = "DeferredLifecycleMethodReferences$InvokedClosure";
        performAnalysis("overridableMethodCall/" + fixture + ".class",
                "overridableMethodCall/" + fixture + "$Access.class");
        assertLifecycleWarnings(fixture, 158, 166);
    }

    @Test
    void acceptsReferencesStoredOnlyForLater() {
        performAnalysis("overridableMethodCall/DeferredLifecycleMethodReferences$StoreOnly.class");

        assertNoBugType("MC_OVERRIDABLE_METHOD_CALL_IN_CLONE");
        assertNoBugType("MC_OVERRIDABLE_METHOD_CALL_IN_READ_OBJECT");
    }

    @Test
    void keepsWarningsWhenClassInitializationCanInvokeTheStoredReference() {
        String fixture = "DeferredLifecycleMethodReferences$ClassInitialization";
        performAnalysis("overridableMethodCall/" + fixture + ".class",
                "overridableMethodCall/" + fixture + "$CloneTrigger.class",
                "overridableMethodCall/" + fixture + "$ReadObjectTrigger.class");
        assertLifecycleWarnings(fixture, 222, 230);
    }

    private void reportsReferencesAfterPublication(String nestedClass, int cloneLine, int readObjectLine) {
        String fixture = "DeferredLifecycleMethodReferences$" + nestedClass;
        performAnalysis("overridableMethodCall/" + fixture + ".class");
        assertLifecycleWarnings(fixture, cloneLine, readObjectLine);
    }

    private void assertLifecycleWarnings(String fixture, int cloneLine, int readObjectLine) {
        String cloneBug = "MC_OVERRIDABLE_METHOD_CALL_IN_CLONE";
        assertBugTypeCount(cloneBug, 1);
        assertBugInMethodAtLine(cloneBug, fixture, "clone", cloneLine);

        String readObjectBug = "MC_OVERRIDABLE_METHOD_CALL_IN_READ_OBJECT";
        assertBugTypeCount(readObjectBug, 1);
        assertBugInMethodAtLine(readObjectBug, fixture, "readObject", readObjectLine);
    }
}
