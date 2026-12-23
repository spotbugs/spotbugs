package edu.umd.cs.findbugs.detect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import edu.umd.cs.findbugs.AbstractIntegrationTest;
import edu.umd.cs.findbugs.BugInstance;
import edu.umd.cs.findbugs.MethodAnnotation;
import org.junit.jupiter.api.Test;

class Issue949Test extends AbstractIntegrationTest {
    private static final String BUG_TYPE = "UWF_FIELD_NOT_INITIALIZED_IN_CONSTRUCTOR";

    /** The bug types reported by UnreadFields, from the {@code reports} attribute of the detector in findbugs.xml. */
    private static final List<String> UNREAD_FIELDS_BUG_TYPES = List.of(
            "ST_WRITE_TO_STATIC_FROM_INSTANCE_METHOD",
            "NP_UNWRITTEN_PUBLIC_OR_PROTECTED_FIELD",
            "NP_UNWRITTEN_FIELD",
            "UWF_FIELD_NOT_INITIALIZED_IN_CONSTRUCTOR",
            "UWF_NULL_FIELD",
            "UWF_UNWRITTEN_FIELD",
            "SS_SHOULD_BE_STATIC",
            "UUF_UNUSED_FIELD",
            "URF_UNREAD_FIELD",
            "SIC_INNER_SHOULD_BE_STATIC",
            "SIC_INNER_SHOULD_BE_STATIC_ANON",
            "SIC_INNER_SHOULD_BE_STATIC_NEEDS_THIS",
            "SIC_THREADLOCAL_DEADLY_EMBRACE",
            "UWF_UNWRITTEN_PUBLIC_OR_PROTECTED_FIELD",
            "UUF_UNUSED_PUBLIC_OR_PROTECTED_FIELD",
            "URF_UNREAD_PUBLIC_OR_PROTECTED_FIELD");

    /**
     * Asserts the exact number of bugs of every type reported by UnreadFields: the given count for the given types, 0 for
     * all the others.
     */
    private void assertUnreadFieldsBugCounts(Map<String, Integer> expectedCounts) {
        assertTrue(UNREAD_FIELDS_BUG_TYPES.containsAll(expectedCounts.keySet()), "Not reported by UnreadFields: " + expectedCounts);
        for (String bugType : UNREAD_FIELDS_BUG_TYPES) {
            assertBugTypeCount(bugType, expectedCounts.getOrDefault(bugType, 0));
        }
    }

    /**
     * Like {@link #assertBugInMethodAtLine(String, String, String, int)}, for bugs whose method is not declared in the
     * primary class: for UWF the primary class is the class of the field, while the method reading it may belong to
     * another class. Also asserts that the only bug of this type in a method with this name is in {@code methodClass}.
     */
    private void assertBugInMethodOfClassAtLine(String bugType, String fieldClass, String methodClass, String method,
            int line) {
        assertBugInMethodAtLine(bugType, fieldClass, method, line);
        List<String> methodClasses = new ArrayList<>();
        for (BugInstance bug : getBugCollection()) {
            MethodAnnotation primaryMethod = bug.getPrimaryMethod();
            if (bugType.equals(bug.getType()) && primaryMethod != null && method.equals(primaryMethod.getMethodName())) {
                methodClasses.add(primaryMethod.getClassName());
            }
        }
        assertEquals(List.of("ghIssues.issue949." + methodClass), methodClasses);
    }

    @Test
    void testIssue() {
        performAnalysis("ghIssues/issue949/Issue949.class");
        assertUnreadFieldsBugCounts(Map.of());
    }

    @Test
    void testFieldInitializedBeforeNestedLambdaCreation() {
        performAnalysis("ghIssues/issue949/Issue949NestedLambdaOk.class");
        assertUnreadFieldsBugCounts(Map.of());
    }

    @Test
    void testFieldInitializedInBothBranches() {
        performAnalysis("ghIssues/issue949/Issue949BothBranchesOk.class");
        assertUnreadFieldsBugCounts(Map.of());
    }

    @Test
    void testFieldWrittenConditionally() {
        performAnalysis("ghIssues/issue949/Issue949ConditionalWriteBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949ConditionalWriteBug", "lambda$set$0", 76);
    }

    @Test
    void testFieldWrittenOnOtherReceiver() {
        performAnalysis("ghIssues/issue949/Issue949OtherReceiverBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949OtherReceiverBug", "lambda$set$0", 89);
    }

    @Test
    void testCallBetweenWriteAndLambdaCreation() {
        performAnalysis("ghIssues/issue949/Issue949CallBetweenBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949CallBetweenBug", "lambda$set$0", 107);
    }

    @Test
    void testReturnedLambda() {
        performAnalysis("ghIssues/issue949/Issue949ReturnedLambdaOk.class");
        assertUnreadFieldsBugCounts(Map.of());
    }

    @Test
    void testStoredLambda() {
        performAnalysis("ghIssues/issue949/Issue949StoredLambdaOk.class");
        assertUnreadFieldsBugCounts(Map.of());
    }

    /**
     * Known limitation: creation, then write, then invocation. The lambda only runs after the write, but only the
     * state at creation is analyzed, so the warning is kept (a false positive, never a false negative).
     */
    @Test
    void testLambdaCreatedBeforeWriteStillWarns() {
        performAnalysis("ghIssues/issue949/Issue949LambdaBeforeWriteBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949LambdaBeforeWriteBug", "lambda$set$0", 59);
    }

    @Test
    void testFieldResetToNullAfterLambdaCreation() {
        performAnalysis("ghIssues/issue949/Issue949LateResetBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949LateResetBug", "lambda$run$0", 143);
    }

    @Test
    void testNullWrittenByNestmate() {
        performAnalysis("ghIssues/issue949/Issue949NestmateNullWriteBug.class",
                "ghIssues/issue949/Issue949NestmateNullWriteBug$Clearer.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949NestmateNullWriteBug", "lambda$set$0", 159);
    }

    @Test
    void testNullWrittenBySyntheticAccessor() {
        performAnalysis("../java8/Issue949Accessor.class", "../java8/Issue949Accessor$Clearer.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949Accessor", "lambda$set$0", 17);
    }

    @Test
    void testCheckForNullReturnWritten() {
        performAnalysis("ghIssues/issue949/Issue949CheckForNullWriteBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949CheckForNullWriteBug", "lambda$set$0", 184);
    }

    @Test
    void testNonPrivateField() {
        performAnalysis("ghIssues/issue949/Issue949NonPrivateFieldBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949NonPrivateFieldBug", "lambda$set$0", 202);
    }

    @Test
    void testTransientField() {
        performAnalysis("ghIssues/issue949/Issue949TransientFieldBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949TransientFieldBug", "lambda$set$0", 218);
    }

    @Test
    void testFieldCopiedFromOtherInstance() {
        performAnalysis("ghIssues/issue949/Issue949CopyFromBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949CopyFromBug", "lambda$set$0", 231);
    }

    /** The nestmate writing null is not analyzed (e.g. it is only on the auxiliary classpath): the warning is kept. */
    @Test
    void testNestmateNotAnalyzed() {
        performAnalysis("ghIssues/issue949/Issue949NestmateNullWriteBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949NestmateNullWriteBug", "lambda$set$0", 159);
    }

    @Test
    void testWholeNestAnalyzed() {
        performAnalysis("ghIssues/issue949/Issue949NestmateNonNullWriteOk.class",
                "ghIssues/issue949/Issue949NestmateNonNullWriteOk$Resetter.class");
        assertUnreadFieldsBugCounts(Map.of());
    }

    @Test
    void testFieldWrittenThroughLocalVarHandle() {
        performAnalysis("ghIssues/issue949/Issue949LocalVarHandleResetBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949LocalVarHandleResetBug", "lambda$set$0", 261);
    }

    @Test
    void testFieldWrittenThroughVarHandleWithUnknownName() {
        performAnalysis("ghIssues/issue949/Issue949UnknownNameVarHandleBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949UnknownNameVarHandleBug", "lambda$set$0", 276);
    }

    /** The field name it records makes every "list" field unstable, so it is analyzed alone. */
    @Test
    void testFieldWrittenThroughVarHandleWithUnknownClass() {
        performAnalysis("ghIssues/issue949/Issue949UnknownClassVarHandleBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949UnknownClassVarHandleBug", "lambda$set$0", 291);
    }

    /** A write in a finally block, which javac duplicates at different pcs: each copy of the write is checked. */
    @Test
    void testNonNullWriteInFinallyBlock() {
        performAnalysis("ghIssues/issue949/Issue949FinallyWriteOk.class");
        assertUnreadFieldsBugCounts(Map.of());
    }

    /** A write in a finally block, which javac duplicates at different pcs: each copy of the write is checked. */
    @Test
    void testNullWriteInFinallyBlock() {
        performAnalysis("ghIssues/issue949/Issue949FinallyNullWriteBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949FinallyNullWriteBug", "lambda$set$0", 320);
    }

    /** A Field is considered as written where it is obtained, even when Field.set is called later. */
    @Test
    void testFieldWrittenThroughReflectedField() {
        performAnalysis("ghIssues/issue949/Issue949ReflectiveFieldSetBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949ReflectiveFieldSetBug", "lambda$set$0", 343);
    }

    @Test
    void testFieldWrittenThroughReflectedFieldInLocal() {
        performAnalysis("ghIssues/issue949/Issue949ReflectiveFieldLocalBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949ReflectiveFieldLocalBug", "lambda$set$0", 357);
    }

    @Test
    void testFieldWrittenThroughReflectedFieldWithUnknownName() {
        performAnalysis("ghIssues/issue949/Issue949ReflectiveUnknownNameBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949ReflectiveUnknownNameBug", "lambda$set$0", 374);
    }

    /** Reflection on an unrelated class is not a global flag: the lambda class keeps its stable field. */
    @Test
    void testReflectionOnOtherClass() {
        performAnalysis("ghIssues/issue949/Issue949ReflectionOnOtherClassOk.class",
                "ghIssues/issue949/Issue949ReflectionOnOtherClassTarget.class");
        // The target class only writes its field through reflection, so the field is reported as never written
        assertUnreadFieldsBugCounts(Map.of("UWF_UNWRITTEN_FIELD", 1));
        assertBugAtFieldAtLine("UWF_UNWRITTEN_FIELD", "Issue949ReflectionOnOtherClassTarget", "list", 400);
    }

    /** The lambda reads the field of an instance of an inner class, not of its own receiver. */
    @Test
    void testFieldOfInnerClassInstance() {
        performAnalysis("ghIssues/issue949/Issue949InnerReceiverBug.class",
                "ghIssues/issue949/Issue949InnerReceiverBug$Inner.class");
        // Inner does not use the enclosing instance
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1, "SIC_INNER_SHOULD_BE_STATIC", 1));
        assertBugInMethodOfClassAtLine(BUG_TYPE, "Issue949InnerReceiverBug$Inner", "Issue949InnerReceiverBug", "lambda$set$0", 19);
        assertBugInClassCount("SIC_INNER_SHOULD_BE_STATIC", "Issue949InnerReceiverBug$Inner", 1);
    }

    /** The lambda reads the field of an instance of a static nested class, not of its own receiver. */
    @Test
    void testFieldOfStaticNestedClassInstance() {
        performAnalysis("ghIssues/issue949/Issue949StaticNestedReceiverBug.class",
                "ghIssues/issue949/Issue949StaticNestedReceiverBug$Nested.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodOfClassAtLine(BUG_TYPE, "Issue949StaticNestedReceiverBug$Nested", "Issue949StaticNestedReceiverBug",
                "lambda$set$0", 35);
    }

    /**
     * A lambda of an inner class reads a field of the enclosing instance (Outer.this.list): its receiver is not the
     * receiver of the lambda, so the warning is kept, as on master.
     */
    @Test
    void testOuterFieldReadByLambdaOfInnerClass() {
        performAnalysis("ghIssues/issue949/Issue949OuterFieldFromInnerBug.class",
                "ghIssues/issue949/Issue949OuterFieldFromInnerBug$Inner.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodOfClassAtLine(BUG_TYPE, "Issue949OuterFieldFromInnerBug", "Issue949OuterFieldFromInnerBug$Inner",
                "lambda$run$0", 57);
    }

    @Test
    void testInnerClassInitializesOwnField() {
        performAnalysis("ghIssues/issue949/Issue949InnerOwnFieldOk.class",
                "ghIssues/issue949/Issue949InnerOwnFieldOk$Inner.class");
        // Inner does not use the enclosing instance
        assertUnreadFieldsBugCounts(Map.of("SIC_INNER_SHOULD_BE_STATIC", 1));
        assertBugInClassCount("SIC_INNER_SHOULD_BE_STATIC", "Issue949InnerOwnFieldOk$Inner", 1);
    }

    @Test
    void testStaticNestedClassInitializesOwnField() {
        performAnalysis("ghIssues/issue949/Issue949StaticNestedOwnFieldOk.class",
                "ghIssues/issue949/Issue949StaticNestedOwnFieldOk$Nested.class");
        assertUnreadFieldsBugCounts(Map.of());
    }

    /** Only lambdas are handled: an anonymous class still warns, as on master. */
    @Test
    void testAnonymousClass() {
        performAnalysis("ghIssues/issue949/Issue949AnonymousClassBug.class",
                "ghIssues/issue949/Issue949AnonymousClassBug$1.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodOfClassAtLine(BUG_TYPE, "Issue949AnonymousClassBug", "Issue949AnonymousClassBug$1", "get", 104);
    }

    /** Only lambda bodies are handled: a method referenced by this::size still warns, as on master. */
    @Test
    void testMethodReference() {
        performAnalysis("ghIssues/issue949/Issue949MethodReferenceBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949MethodReferenceBug", "size", 118);
    }

    /**
     * The field is written in the constructor before the lambda is created there: it is initialized in a constructor,
     * so UWF_FIELD_NOT_INITIALIZED_IN_CONSTRUCTOR does not apply at all (as on master).
     */
    @Test
    void testLambdaCreatedInConstructor() {
        performAnalysis("ghIssues/issue949/Issue949LambdaInConstructorOk.class");
        assertUnreadFieldsBugCounts(Map.of());
    }

    /** Two lambdas read the same field: only the one created before the write warns. */
    @Test
    void testLambdasCreatedBeforeAndAfterWrite() {
        performAnalysis("ghIssues/issue949/Issue949TwoLambdasBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949TwoLambdasBug", "lambda$set$0", 152);
        assertNoBugInMethod(BUG_TYPE, "Issue949TwoLambdasBug", "lambda$set$1");
    }

    /**
     * Known limitation: the field is null-checked before the lambda is created, but only writes make a field
     * initialized, so the warning is kept (a false positive, never a false negative).
     */
    @Test
    void testNullCheckBeforeLambdaCreation() {
        performAnalysis("ghIssues/issue949/Issue949NullCheckBeforeLambdaBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949NullCheckBeforeLambdaBug", "lambda$print$0", 172);
    }

    /**
     * The field is reset to the value of another field of unknown nullness, which may itself be uninitialized: the field
     * is not stable.
     */
    @Test
    void testFieldCopiedFromOtherField() {
        performAnalysis("ghIssues/issue949/Issue949CopyFromOtherFieldBug.class");
        assertUnreadFieldsBugCounts(Map.of(BUG_TYPE, 1));
        assertBugInMethodAtLine(BUG_TYPE, "Issue949CopyFromOtherFieldBug", "lambda$set$0", 188);
    }

    /** The copy of another field is checked for null before the write: the field is stable. */
    @Test
    void testFieldCopiedFromOtherFieldAfterNullCheck() {
        performAnalysis("ghIssues/issue949/Issue949CheckedCopyFromOtherFieldOk.class");
        assertUnreadFieldsBugCounts(Map.of());
    }
}
