package edu.umd.cs.findbugs.detect;

import org.junit.jupiter.api.Test;

import edu.umd.cs.findbugs.AbstractIntegrationTest;

class Issue4437Test extends AbstractIntegrationTest {

    @Test
    void reportsReferencesPassedThroughSingleElementLists() {
        performAnalysis("ghIssues/Issue4437.class");

        assertBugTypeCount("EI_EXPOSE_REP", 2);
        assertBugInMethodAtField("EI_EXPOSE_REP", "Issue4437", "getData", "data");
        assertBugInMethodAtField("EI_EXPOSE_REP", "Issue4437", "getDataListOf", "data");

        assertBugTypeCount("MS_EXPOSE_REP", 1);
        assertBugInMethodAtField("MS_EXPOSE_REP", "Issue4437", "getStaticData", "staticData");

        assertBugTypeCount("EI_EXPOSE_REP2", 2);
        assertBugInMethodAtField("EI_EXPOSE_REP2", "Issue4437", "setData", "stored");
        assertBugInMethodAtField("EI_EXPOSE_REP2", "Issue4437", "setDataListOf", "stored");

        assertBugTypeCount("EI_EXPOSE_STATIC_REP2", 1);
        assertBugInMethodAtField("EI_EXPOSE_STATIC_REP2", "Issue4437", "setStaticData", "staticData");
    }
}
