package edu.umd.cs.findbugs.classfile.impl;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;

import edu.umd.cs.findbugs.BugCollectionBugReporter;
import edu.umd.cs.findbugs.Project;
import edu.umd.cs.findbugs.ba.XClass;
import edu.umd.cs.findbugs.classfile.CheckedAnalysisException;
import edu.umd.cs.findbugs.classfile.DescriptorFactory;
import edu.umd.cs.findbugs.classfile.IClassAnalysisEngine;
import edu.umd.cs.findbugs.classfile.IClassPath;

class AnalysisCacheTest {

    /** More than the default limit of cached results */
    private static final int CLASS_COUNT = 10_001;

    /**
     * @see <a href="https://github.com/spotbugs/spotbugs/issues/4522">GitHub issue</a>
     */
    @Test
    @SuppressWarnings("unchecked")
    void xClassesAreNotEvicted() throws CheckedAnalysisException {
        IClassAnalysisEngine<XClass> engine = mock(IClassAnalysisEngine.class);
        AnalysisCache cache = new AnalysisCache(mock(IClassPath.class), new BugCollectionBugReporter(new Project()));
        cache.registerClassAnalysisEngine(XClass.class, engine);

        requestAllXClasses(cache);
        requestAllXClasses(cache);

        verify(engine, times(CLASS_COUNT)).analyze(any(), any());
    }

    private static void requestAllXClasses(AnalysisCache cache) throws CheckedAnalysisException {
        for (int i = 0; i < CLASS_COUNT; i++) {
            cache.getClassAnalysis(XClass.class, DescriptorFactory.createClassDescriptor("test/Class" + i));
        }
    }
}
