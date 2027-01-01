package edu.umd.cs.findbugs.filter;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;

import org.apache.tools.ant.filters.StringInputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import edu.umd.cs.findbugs.BugInstance;
import edu.umd.cs.findbugs.ba.AnalysisContext;

class PackageFilterTest {
    @AfterEach
    void tearDown() {
        AnalysisContext.removeCurrentAnalysisContext();
    }

    @ParameterizedTest
    @ValueSource(strings = { "~com\\.api|com\\.web", "~com\\.web|com\\.api", "~(com\\.api|com\\.web)" })
    void matchesEachAlternative(String pattern) throws IOException {
        Filter filter = packageFilter(pattern);

        assertTrue(filter.match(bugIn("com.api.Order")));
        assertTrue(filter.match(bugIn("com.web.Order")));
        assertFalse(filter.match(bugIn("com.api.sub.Order")));
        assertFalse(filter.match(bugIn("com.other.Order")));
    }

    @Test
    void matchesOnlyTheNamedPackage() throws IOException {
        Filter filter = packageFilter("com.api");

        assertTrue(filter.match(bugIn("com.api.Order")));
        assertFalse(filter.match(bugIn("com.api.sub.Order")));
        assertFalse(filter.match(bugIn("comXapi.Order")));
    }

    @Test
    void matchesSubpackagesWithAnExplicitWildcard() throws IOException {
        Filter filter = packageFilter("~com\\.foo.*");

        assertTrue(filter.match(bugIn("com.foo.Order")));
        assertTrue(filter.match(bugIn("com.foo.sub.Order")));
        assertFalse(filter.match(bugIn("com.other.Order")));
    }

    private static Filter packageFilter(String name) throws IOException {
        String xml = "<FindBugsFilter><Match><Package name=\"" + name + "\"/></Match></FindBugsFilter>";
        return new Filter(new StringInputStream(xml));
    }

    private static BugInstance bugIn(String className) {
        return new BugInstance("UUF_UNUSED_FIELD", 0).addClass(className, "Order.java");
    }
}
