package edu.umd.cs.findbugs.detect;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledForJreRange;
import org.junit.jupiter.api.condition.JRE;
import org.junit.jupiter.api.extension.ExtendWith;

import edu.umd.cs.findbugs.BugCollection;
import edu.umd.cs.findbugs.test.SpotBugsExtension;
import edu.umd.cs.findbugs.test.SpotBugsRunner;

@ExtendWith(SpotBugsExtension.class)
class SleepWithLockDurationTest {

    @Test
    @EnabledForJreRange(min = JRE.JAVA_21)
    void testSleepWithDurationWithLock(SpotBugsRunner spotbugs) {
        BugCollection bugCollection = spotbugs.performAnalysis(
                Path.of("../spotbugsTestCases/build/classes/java/java21/SleepWithLockDuration.class"));

        assertEquals(1, bugCollection.getCollection().stream()
                .filter(bug -> "SWL_SLEEP_WITH_LOCK_HELD".equals(bug.getType()))
                .count());
    }
}
