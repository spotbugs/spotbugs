/*
 * Contributions to SpotBugs
 * Copyright (C) 2026, the SpotBugs authors
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 *
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA  02111-1307  USA
 */
package edu.umd.cs.findbugs.filter;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import edu.umd.cs.findbugs.BugInstance;

/**
 * @see <a href="https://github.com/spotbugs/spotbugs/issues/3837">GitHub issue</a>
 */
class FilterParseTest {

    private static Filter parse(String matchBody) throws IOException {
        String xml = "<FindBugsFilter><Match>" + matchBody + "</Match></FindBugsFilter>";
        return new Filter(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void orMatchesOnlyItsChildren() throws IOException {
        Filter filter = parse("<Or><Bug pattern=\"THROWS_METHOD_THROWS_RUNTIMEEXCEPTION\"/>"
                + "<Bug pattern=\"THROWS_METHOD_THROWS_CLAUSE_BASIC_EXCEPTION\"/></Or>");

        assertTrue(filter.match(new BugInstance("THROWS_METHOD_THROWS_RUNTIMEEXCEPTION", 0)));
        assertFalse(filter.match(new BugInstance("SQL_PREPARED_STATEMENT_GENERATED_FROM_NONCONSTANT_STRING", 0)));
    }

    @Test
    void unknownElementIsRejected() {
        // An unknown element used to be skipped with its children, leaving an empty <Match> that matched every bug
        IOException e = assertThrows(IOException.class, () -> parse("<or><Bug pattern=\"THROWS_METHOD_THROWS_RUNTIMEEXCEPTION\"/>"
                + "<Bug pattern=\"THROWS_METHOD_THROWS_CLAUSE_BASIC_EXCEPTION\"/></or>"));
        assertThat(e.getMessage(), containsString("<or>"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "Message", "ShortMessage", "LongMessage" })
    void resultOnlyElementIsRejected(String element) {
        IOException e = assertThrows(IOException.class, () -> parse("<" + element + "><Bug pattern=\"THROWS_METHOD_THROWS_RUNTIMEEXCEPTION\"/></"
                + element + ">"));
        assertThat(e.getMessage(), containsString("<" + element + ">"));
    }
}
