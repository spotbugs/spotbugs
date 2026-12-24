/*
 * SpotBugs - Find bugs in Java programs
 * Copyright (C) 2026, SpotBugs authors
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

package edu.umd.cs.findbugs;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.URL;

import org.junit.jupiter.api.Test;

/**
 * Tests for {@link PluginLoader}.
 */
class PluginLoaderTest {

    /**
     * A jar without {@code findbugs.xml} is not a plugin. The class path contains the {@code findbugs.xml} of the core
     * plugin, which must be reported as a mismatch and not end with a {@link NullPointerException}.
     *
     * @see <a href="https://github.com/spotbugs/spotbugs/issues/663">GitHub issue #663</a>
     */
    @Test
    void jarWithoutPluginDescriptorIsReported() {
        // Any jar which is not a SpotBugs plugin will do. Use one from the class path and not from a @TempDir, because the
        // loader keeps the jar open when it fails, and Windows can not delete open files.
        URL jar = Test.class.getProtectionDomain().getCodeSource().getLocation();
        String jarName = jar.getPath().substring(jar.getPath().lastIndexOf('/') + 1);

        PluginDoesntContainMetadataException e = assertThrows(PluginDoesntContainMetadataException.class,
                () -> PluginLoader.getPluginLoader(jar, PluginLoader.class.getClassLoader(), false, true));

        assertThat(e.getMessage(), containsString("Plugin " + jarName + " doesn't contain findbugs.xml"));
        assertThat(e.getMessage(), containsString(jar.toString()));
    }
}
