package edu.umd.cs.findbugs.ba.deref;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Iterator;
import java.util.List;

import org.apache.bcel.Const;
import org.apache.bcel.generic.ConstantPoolGen;
import org.apache.bcel.generic.InstructionConst;
import org.apache.bcel.generic.InstructionHandle;
import org.apache.bcel.generic.InstructionList;
import org.apache.bcel.generic.MethodGen;
import org.apache.bcel.generic.Type;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import edu.umd.cs.findbugs.FindBugs2;
import edu.umd.cs.findbugs.PrintingBugReporter;
import edu.umd.cs.findbugs.Project;
import edu.umd.cs.findbugs.ba.AnalysisContext;
import edu.umd.cs.findbugs.ba.AssertionMethods;
import edu.umd.cs.findbugs.ba.BasicBlock;
import edu.umd.cs.findbugs.ba.BlockOrder;
import edu.umd.cs.findbugs.ba.CFG;
import edu.umd.cs.findbugs.ba.Dataflow;
import edu.umd.cs.findbugs.ba.DataflowAnalysisException;
import edu.umd.cs.findbugs.ba.DepthFirstSearch;
import edu.umd.cs.findbugs.ba.EdgeTypes;
import edu.umd.cs.findbugs.ba.Location;
import edu.umd.cs.findbugs.ba.ReverseDepthFirstSearch;
import edu.umd.cs.findbugs.ba.vna.ValueNumber;
import edu.umd.cs.findbugs.ba.vna.ValueNumberAnalysis;
import edu.umd.cs.findbugs.ba.vna.ValueNumberDataflow;
import edu.umd.cs.findbugs.ba.vna.ValueNumberFactory;
import edu.umd.cs.findbugs.ba.vna.ValueNumberFrame;
import edu.umd.cs.findbugs.classfile.Global;
import edu.umd.cs.findbugs.classfile.IAnalysisCache;
import edu.umd.cs.findbugs.classfile.IClassFactory;
import edu.umd.cs.findbugs.classfile.impl.ClassFactory;

class LoopHeaderDependenciesTest {
    @BeforeEach
    void setUp() {
        IClassFactory factory = ClassFactory.instance();
        IAnalysisCache cache = factory.createAnalysisCache(factory.createClassPath(), new PrintingBugReporter());
        Global.setAnalysisCacheForCurrentThread(cache);
        FindBugs2.registerBuiltInAnalysisEngines(cache);
        AnalysisContext.setCurrentAnalysisContext(new AnalysisContext(new Project()));
    }

    @AfterEach
    void tearDown() {
        AnalysisContext.removeCurrentAnalysisContext();
        Global.removeAnalysisCacheForCurrentThread();
    }

    @Test
    void recomputesBackEdgeWhenSuccessorChangesWithoutChangingHeader() throws DataflowAnalysisException {
        CFG cfg = new CFG();
        InstructionList instructions = new InstructionList();
        BasicBlock header = addBlock(cfg, instructions);
        BasicBlock body = addBlock(cfg, instructions);
        BasicBlock dereferencesConstant = addBlock(cfg, instructions);
        BasicBlock latch = addBlock(cfg, instructions);
        BasicBlock skipsDereference = addBlock(cfg, instructions);
        BasicBlock dereferencesPhi = addBlock(cfg, instructions);
        instructions.append(InstructionConst.RETURN);
        instructions.setPositions();
        MethodGen method = new MethodGen(Const.ACC_STATIC, Type.VOID, Type.NO_ARGS, null, "loop", "Example",
                instructions, new ConstantPoolGen());
        cfg.setMethodGen(method);

        cfg.createEdge(cfg.getEntry(), header, EdgeTypes.FALL_THROUGH_EDGE);
        cfg.createEdge(header, body, EdgeTypes.FALL_THROUGH_EDGE);
        cfg.createEdge(header, dereferencesPhi, EdgeTypes.IFCMP_EDGE);
        cfg.createEdge(body, dereferencesConstant, EdgeTypes.FALL_THROUGH_EDGE);
        cfg.createEdge(body, skipsDereference, EdgeTypes.IFCMP_EDGE);
        cfg.createEdge(dereferencesConstant, latch, EdgeTypes.FALL_THROUGH_EDGE);
        cfg.createEdge(dereferencesConstant, cfg.getExit(), EdgeTypes.IFCMP_EDGE);
        cfg.createEdge(latch, header, EdgeTypes.GOTO_EDGE);
        cfg.createEdge(skipsDereference, cfg.getExit(), EdgeTypes.RETURN_EDGE);
        cfg.createEdge(dereferencesPhi, cfg.getExit(), EdgeTypes.RETURN_EDGE);

        ValueNumberFactory factory = new ValueNumberFactory();
        ValueNumber constant = factory.createFreshValue(ValueNumber.CONSTANT_VALUE);
        ValueNumber phi = factory.createFreshValue(ValueNumber.PHI_NODE);
        ValueNumberFrame constantFrame = frameWithLocal(constant);
        ValueNumberFrame phiFrame = frameWithLocal(phi);
        ValueNumberAnalysis values = mock(ValueNumberAnalysis.class);
        when(values.getFactory()).thenReturn(factory);
        when(values.getNumValuesAllocated()).thenReturn(factory.getNumValuesAllocated());
        ValueNumberDataflow valueDataflow = mock(ValueNumberDataflow.class);
        when(valueDataflow.getAnalysis()).thenReturn(values);
        when(valueDataflow.getStartFact(any())).thenAnswer(call -> {
            BasicBlock block = call.getArgument(0);
            return block == header || block == body || block == dereferencesPhi ? phiFrame : constantFrame;
        });
        when(valueDataflow.getResultFact(any())).thenAnswer(call -> {
            BasicBlock block = call.getArgument(0);
            return block == header || block == dereferencesPhi ? phiFrame : constantFrame;
        });

        // Visit the path that skips the dereference after the latch. The body first has
        // a constant dereference, then loses it when that path is included in the meet.
        List<BasicBlock> order = List.of(cfg.getExit(), dereferencesPhi, dereferencesConstant, body, header,
                cfg.getEntry(), latch, skipsDereference);
        UnconditionalValueDerefAnalysis analysis = new UnconditionalValueDerefAnalysis(new ReverseDepthFirstSearch(cfg),
                new DepthFirstSearch(cfg), cfg, method.getMethod(), method, valueDataflow, mock(AssertionMethods.class)) {
            private boolean firstIteration = true;

            @Override
            public BlockOrder getBlockOrder(CFG graph) {
                return new BlockOrder() {
                    @Override
                    public Iterator<BasicBlock> blockIterator() {
                        return order.iterator();
                    }

                    @Override
                    public int compare(BasicBlock a, BasicBlock b) {
                        return Integer.compare(order.indexOf(a), order.indexOf(b));
                    }
                };
            }

            @Override
            public void transferInstruction(InstructionHandle handle, BasicBlock block, UnconditionalValueDerefSet fact) {
                if (block == dereferencesPhi) {
                    fact.addDeref(phi, new Location(handle, block));
                } else if (block == dereferencesConstant) {
                    fact.addDeref(constant, new Location(handle, block));
                }
            }

            @Override
            public void finishIteration() {
                assertTrue(getResultFact(header).isEmpty());
                if (firstIteration) {
                    assertTrue(getResultFact(latch).isUnconditionallyDereferenced(constant));
                    firstIteration = false;
                }
            }
        };

        new Dataflow<>(cfg, analysis).execute();

        assertFalse(analysis.getResultFact(body).isUnconditionallyDereferenced(constant));
        assertFalse(analysis.getResultFact(latch).isUnconditionallyDereferenced(constant));
    }

    private static BasicBlock addBlock(CFG cfg, InstructionList instructions) {
        BasicBlock block = cfg.allocate();
        block.addInstruction(instructions.append(InstructionConst.NOP));
        return block;
    }

    private static ValueNumberFrame frameWithLocal(ValueNumber value) {
        ValueNumberFrame frame = new ValueNumberFrame(1);
        frame.setValue(0, value);
        return frame;
    }
}
