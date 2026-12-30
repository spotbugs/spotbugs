package edu.umd.cs.findbugs.detect;

import edu.umd.cs.findbugs.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

class ParameterStringMergeTest extends AbstractIntegrationTest {
    @Test
    void testParameterStringMerge() {
        performAnalysis("ParameterStringMerge.class");

        assertBugTypeCount("ES_COMPARING_PARAMETER_STRING_WITH_EQ", 3);
        assertBugTypeCount("ES_COMPARING_STRINGS_WITH_EQ", 2);

        assertBugInMethod("ES_COMPARING_PARAMETER_STRING_WITH_EQ", "ParameterStringMerge", "control");
        assertBugInMethod("ES_COMPARING_STRINGS_WITH_EQ", "ParameterStringMerge", "defaultLiteral");
        assertBugInMethod("ES_COMPARING_PARAMETER_STRING_WITH_EQ", "ParameterStringMerge", "assignNull");
        assertBugInMethod("ES_COMPARING_STRINGS_WITH_EQ", "ParameterStringMerge", "trimmed");
        assertBugInMethod("ES_COMPARING_PARAMETER_STRING_WITH_EQ", "ParameterStringMerge", "ternary");
    }
}
