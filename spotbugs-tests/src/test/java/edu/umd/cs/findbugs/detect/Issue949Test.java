package edu.umd.cs.findbugs.detect;

import edu.umd.cs.findbugs.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

class Issue949Test extends AbstractIntegrationTest {
    private static final String BUG_TYPE = "UWF_FIELD_NOT_INITIALIZED_IN_CONSTRUCTOR";

    @Test
    void testIssue() {
        performAnalysis("ghIssues/issue949/Issue949.class");
        assertNoBugType(BUG_TYPE);
    }

    @Test
    void testFieldInitializedBeforeLambdaCreation() {
        performAnalysis("ghIssues/issue949/Issue949NestedLambdaOk.class",
                "ghIssues/issue949/Issue949BothBranchesOk.class");
        assertNoBugType(BUG_TYPE);
    }

    @Test
    void testFieldNotDefinitelyInitializedBeforeLambdaCreation() {
        performAnalysis("ghIssues/issue949/Issue949ConditionalWriteBug.class",
                "ghIssues/issue949/Issue949OtherReceiverBug.class",
                "ghIssues/issue949/Issue949CallBetweenBug.class");
        assertBugInMethodCount(BUG_TYPE, "Issue949ConditionalWriteBug", "lambda$set$0", 1);
        assertBugInMethodCount(BUG_TYPE, "Issue949OtherReceiverBug", "lambda$set$0", 1);
        assertBugInMethodCount(BUG_TYPE, "Issue949CallBetweenBug", "lambda$set$0", 1);
    }

    @Test
    void testStableFieldReadByEscapingLambda() {
        performAnalysis("ghIssues/issue949/Issue949ReturnedLambdaOk.class",
                "ghIssues/issue949/Issue949StoredLambdaOk.class");
        assertNoBugType(BUG_TYPE);
    }

    /**
     * Known limitation: creation, then write, then invocation. The lambda only runs after the write, but only the
     * state at creation is analyzed, so the warning is kept (a false positive, never a false negative).
     */
    @Test
    void testLambdaCreatedBeforeWriteStillWarns() {
        performAnalysis("ghIssues/issue949/Issue949LambdaBeforeWriteBug.class");
        assertBugInMethodCount(BUG_TYPE, "Issue949LambdaBeforeWriteBug", "lambda$set$0", 1);
    }

    @Test
    void testFieldResetToNullAfterLambdaCreation() {
        performAnalysis("ghIssues/issue949/Issue949LateResetBug.class");
        assertBugInMethodCount(BUG_TYPE, "Issue949LateResetBug", "lambda$run$0", 1);
    }

    @Test
    void testNullWrittenByNestmate() {
        performAnalysis("ghIssues/issue949/Issue949NestmateNullWriteBug.class",
                "ghIssues/issue949/Issue949NestmateNullWriteBug$Clearer.class");
        assertBugInMethodCount(BUG_TYPE, "Issue949NestmateNullWriteBug", "lambda$set$0", 1);
    }

    @Test
    void testNullWrittenBySyntheticAccessor() {
        performAnalysis("../java8/Issue949Accessor.class", "../java8/Issue949Accessor$Clearer.class");
        assertBugInMethodCount(BUG_TYPE, "Issue949Accessor", "lambda$set$0", 1);
    }

    @Test
    void testCheckForNullReturnWritten() {
        performAnalysis("ghIssues/issue949/Issue949CheckForNullWriteBug.class");
        assertBugInMethodCount(BUG_TYPE, "Issue949CheckForNullWriteBug", "lambda$set$0", 1);
    }

    @Test
    void testNonPrivateField() {
        performAnalysis("ghIssues/issue949/Issue949NonPrivateFieldBug.class");
        assertBugInMethodCount(BUG_TYPE, "Issue949NonPrivateFieldBug", "lambda$set$0", 1);
    }

    @Test
    void testTransientField() {
        performAnalysis("ghIssues/issue949/Issue949TransientFieldBug.class");
        assertBugInMethodCount(BUG_TYPE, "Issue949TransientFieldBug", "lambda$set$0", 1);
    }

    @Test
    void testFieldCopiedFromOtherInstance() {
        performAnalysis("ghIssues/issue949/Issue949CopyFromBug.class");
        assertBugInMethodCount(BUG_TYPE, "Issue949CopyFromBug", "lambda$set$0", 1);
    }

    /** The nestmate writing null is not analyzed (e.g. it is only on the auxiliary classpath): the warning is kept. */
    @Test
    void testNestmateNotAnalyzed() {
        performAnalysis("ghIssues/issue949/Issue949NestmateNullWriteBug.class");
        assertBugInMethodCount(BUG_TYPE, "Issue949NestmateNullWriteBug", "lambda$set$0", 1);
    }

    @Test
    void testWholeNestAnalyzed() {
        performAnalysis("ghIssues/issue949/Issue949NestmateNonNullWriteOk.class",
                "ghIssues/issue949/Issue949NestmateNonNullWriteOk$Resetter.class");
        assertNoBugType(BUG_TYPE);
    }

    @Test
    void testFieldWrittenThroughLocalVarHandle() {
        performAnalysis("ghIssues/issue949/Issue949LocalVarHandleResetBug.class",
                "ghIssues/issue949/Issue949UnknownNameVarHandleBug.class");
        assertBugInMethodCount(BUG_TYPE, "Issue949LocalVarHandleResetBug", "lambda$set$0", 1);
        assertBugInMethodCount(BUG_TYPE, "Issue949UnknownNameVarHandleBug", "lambda$set$0", 1);

        // Analyzed alone: the field name it records makes every "list" field unstable, which would hide whether the
        // classes above are handled on their own
        performAnalysis("ghIssues/issue949/Issue949UnknownClassVarHandleBug.class");
        assertBugInMethodCount(BUG_TYPE, "Issue949UnknownClassVarHandleBug", "lambda$set$0", 1);
    }

    /** Writes in finally blocks, which javac duplicates at different pcs: each copy of the write is checked. */
    @Test
    void testWriteInFinallyBlock() {
        performAnalysis("ghIssues/issue949/Issue949FinallyWriteOk.class",
                "ghIssues/issue949/Issue949FinallyNullWriteBug.class");
        assertBugInMethodCount(BUG_TYPE, "Issue949FinallyWriteOk", "lambda$set$0", 0);
        assertBugInMethodCount(BUG_TYPE, "Issue949FinallyNullWriteBug", "lambda$set$0", 1);
    }

    /** A Field is considered as written where it is obtained, even when Field.set is called later. */
    @Test
    void testFieldWrittenThroughReflectedField() {
        performAnalysis("ghIssues/issue949/Issue949ReflectiveFieldSetBug.class",
                "ghIssues/issue949/Issue949ReflectiveFieldLocalBug.class",
                "ghIssues/issue949/Issue949ReflectiveUnknownNameBug.class");
        assertBugInMethodCount(BUG_TYPE, "Issue949ReflectiveFieldSetBug", "lambda$set$0", 1);
        assertBugInMethodCount(BUG_TYPE, "Issue949ReflectiveFieldLocalBug", "lambda$set$0", 1);
        assertBugInMethodCount(BUG_TYPE, "Issue949ReflectiveUnknownNameBug", "lambda$set$0", 1);
    }

    /** Reflection on an unrelated class is not a global flag: the lambda class keeps its stable field. */
    @Test
    void testReflectionOnOtherClass() {
        performAnalysis("ghIssues/issue949/Issue949ReflectionOnOtherClassOk.class",
                "ghIssues/issue949/Issue949ReflectionOnOtherClassTarget.class");
        assertBugInMethodCount(BUG_TYPE, "Issue949ReflectionOnOtherClassOk", "lambda$set$0", 0);
    }
}
