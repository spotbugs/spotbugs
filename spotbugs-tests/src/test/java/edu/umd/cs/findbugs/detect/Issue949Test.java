package edu.umd.cs.findbugs.detect;

import edu.umd.cs.findbugs.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

class Issue949Test extends AbstractIntegrationTest {
    private static final String BUG_TYPE = "UWF_FIELD_NOT_INITIALIZED_IN_CONSTRUCTOR";

    @Test
    void testIssue() {
        performAnalysis("ghIssues/issue949/Issue949.class");
        assertBugTypeCount(BUG_TYPE, 0);
    }

    @Test
    void testFieldInitializedBeforeNestedLambdaCreation() {
        performAnalysis("ghIssues/issue949/Issue949NestedLambdaOk.class");
        assertBugTypeCount(BUG_TYPE, 0);
    }

    @Test
    void testFieldInitializedInBothBranches() {
        performAnalysis("ghIssues/issue949/Issue949BothBranchesOk.class");
        assertBugTypeCount(BUG_TYPE, 0);
    }

    @Test
    void testFieldWrittenConditionally() {
        performAnalysis("ghIssues/issue949/Issue949ConditionalWriteBug.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949ConditionalWriteBug", "lambda$set$0", 76);
    }

    @Test
    void testFieldWrittenOnOtherReceiver() {
        performAnalysis("ghIssues/issue949/Issue949OtherReceiverBug.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949OtherReceiverBug", "lambda$set$0", 89);
    }

    @Test
    void testCallBetweenWriteAndLambdaCreation() {
        performAnalysis("ghIssues/issue949/Issue949CallBetweenBug.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949CallBetweenBug", "lambda$set$0", 107);
    }

    @Test
    void testReturnedLambda() {
        performAnalysis("ghIssues/issue949/Issue949ReturnedLambdaOk.class");
        assertBugTypeCount(BUG_TYPE, 0);
    }

    @Test
    void testStoredLambda() {
        performAnalysis("ghIssues/issue949/Issue949StoredLambdaOk.class");
        assertBugTypeCount(BUG_TYPE, 0);
    }

    /**
     * Known limitation: creation, then write, then invocation. The lambda only runs after the write, but only the
     * state at creation is analyzed, so the warning is kept (a false positive, never a false negative).
     */
    @Test
    void testLambdaCreatedBeforeWriteStillWarns() {
        performAnalysis("ghIssues/issue949/Issue949LambdaBeforeWriteBug.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949LambdaBeforeWriteBug", "lambda$set$0", 59);
    }

    @Test
    void testFieldResetToNullAfterLambdaCreation() {
        performAnalysis("ghIssues/issue949/Issue949LateResetBug.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949LateResetBug", "lambda$run$0", 143);
    }

    @Test
    void testNullWrittenByNestmate() {
        performAnalysis("ghIssues/issue949/Issue949NestmateNullWriteBug.class",
                "ghIssues/issue949/Issue949NestmateNullWriteBug$Clearer.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949NestmateNullWriteBug", "lambda$set$0", 159);
    }

    @Test
    void testNullWrittenBySyntheticAccessor() {
        performAnalysis("../java8/Issue949Accessor.class", "../java8/Issue949Accessor$Clearer.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949Accessor", "lambda$set$0", 17);
    }

    @Test
    void testCheckForNullReturnWritten() {
        performAnalysis("ghIssues/issue949/Issue949CheckForNullWriteBug.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949CheckForNullWriteBug", "lambda$set$0", 184);
    }

    @Test
    void testNonPrivateField() {
        performAnalysis("ghIssues/issue949/Issue949NonPrivateFieldBug.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949NonPrivateFieldBug", "lambda$set$0", 202);
    }

    @Test
    void testTransientField() {
        performAnalysis("ghIssues/issue949/Issue949TransientFieldBug.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949TransientFieldBug", "lambda$set$0", 218);
    }

    @Test
    void testFieldCopiedFromOtherInstance() {
        performAnalysis("ghIssues/issue949/Issue949CopyFromBug.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949CopyFromBug", "lambda$set$0", 231);
    }

    /** The nestmate writing null is not analyzed (e.g. it is only on the auxiliary classpath): the warning is kept. */
    @Test
    void testNestmateNotAnalyzed() {
        performAnalysis("ghIssues/issue949/Issue949NestmateNullWriteBug.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949NestmateNullWriteBug", "lambda$set$0", 159);
    }

    @Test
    void testWholeNestAnalyzed() {
        performAnalysis("ghIssues/issue949/Issue949NestmateNonNullWriteOk.class",
                "ghIssues/issue949/Issue949NestmateNonNullWriteOk$Resetter.class");
        assertBugTypeCount(BUG_TYPE, 0);
    }

    @Test
    void testFieldWrittenThroughLocalVarHandle() {
        performAnalysis("ghIssues/issue949/Issue949LocalVarHandleResetBug.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949LocalVarHandleResetBug", "lambda$set$0", 261);
    }

    @Test
    void testFieldWrittenThroughVarHandleWithUnknownName() {
        performAnalysis("ghIssues/issue949/Issue949UnknownNameVarHandleBug.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949UnknownNameVarHandleBug", "lambda$set$0", 276);
    }

    /** The field name it records makes every "list" field unstable, so it is analyzed alone. */
    @Test
    void testFieldWrittenThroughVarHandleWithUnknownClass() {
        performAnalysis("ghIssues/issue949/Issue949UnknownClassVarHandleBug.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949UnknownClassVarHandleBug", "lambda$set$0", 291);
    }

    /** A write in a finally block, which javac duplicates at different pcs: each copy of the write is checked. */
    @Test
    void testNonNullWriteInFinallyBlock() {
        performAnalysis("ghIssues/issue949/Issue949FinallyWriteOk.class");
        assertBugTypeCount(BUG_TYPE, 0);
    }

    /** A write in a finally block, which javac duplicates at different pcs: each copy of the write is checked. */
    @Test
    void testNullWriteInFinallyBlock() {
        performAnalysis("ghIssues/issue949/Issue949FinallyNullWriteBug.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949FinallyNullWriteBug", "lambda$set$0", 320);
    }

    /** A Field is considered as written where it is obtained, even when Field.set is called later. */
    @Test
    void testFieldWrittenThroughReflectedField() {
        performAnalysis("ghIssues/issue949/Issue949ReflectiveFieldSetBug.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949ReflectiveFieldSetBug", "lambda$set$0", 343);
    }

    @Test
    void testFieldWrittenThroughReflectedFieldInLocal() {
        performAnalysis("ghIssues/issue949/Issue949ReflectiveFieldLocalBug.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949ReflectiveFieldLocalBug", "lambda$set$0", 357);
    }

    @Test
    void testFieldWrittenThroughReflectedFieldWithUnknownName() {
        performAnalysis("ghIssues/issue949/Issue949ReflectiveUnknownNameBug.class");
        assertBugTypeCount(BUG_TYPE, 1);
        assertBugInMethodAtLine(BUG_TYPE, "Issue949ReflectiveUnknownNameBug", "lambda$set$0", 374);
    }

    /** Reflection on an unrelated class is not a global flag: the lambda class keeps its stable field. */
    @Test
    void testReflectionOnOtherClass() {
        performAnalysis("ghIssues/issue949/Issue949ReflectionOnOtherClassOk.class",
                "ghIssues/issue949/Issue949ReflectionOnOtherClassTarget.class");
        assertBugTypeCount(BUG_TYPE, 0);
    }
}
