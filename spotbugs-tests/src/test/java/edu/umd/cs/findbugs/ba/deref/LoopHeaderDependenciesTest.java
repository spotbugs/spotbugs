package edu.umd.cs.findbugs.ba.deref;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

/**
 * Models a loop with an empty entry block, a branching header, and a body path
 * that skips a dereference. Checks back-edge invalidation when a successor fact
 * changes while the header fact stays stable, and exclusion of phis from
 * literal constant propagation.
 */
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
        verifyBackEdgeDereferences(true);
    }

    @Test
    void phiWithConstantInputsIsNotTreatedAsALoopCarriedConstant() throws DataflowAnalysisException {
        verifyBackEdgeDereferences(false);
    }

    private static void verifyBackEdgeDereferences(boolean carriesLiteral) throws DataflowAnalysisException {
        CFG cfg = new CFG();
        InstructionList instructions = new InstructionList();
        BasicBlock headerEntry = cfg.allocate();
        BasicBlock header = addBlock(cfg, instructions);
        BasicBlock body = addBlock(cfg, instructions);
        BasicBlock dereferencesCarriedValue = addBlock(cfg, instructions);
        BasicBlock latch = addBlock(cfg, instructions);
        BasicBlock skipsDereference = addBlock(cfg, instructions);
        BasicBlock dereferencesPhi = addBlock(cfg, instructions);
        instructions.append(InstructionConst.RETURN);
        instructions.setPositions();
        MethodGen method = new MethodGen(Const.ACC_STATIC, Type.VOID, Type.NO_ARGS, null, "loop", "Example",
                instructions, new ConstantPoolGen());
        cfg.setMethodGen(method);

        cfg.createEdge(cfg.getEntry(), headerEntry, EdgeTypes.FALL_THROUGH_EDGE);
        cfg.createEdge(headerEntry, header, EdgeTypes.FALL_THROUGH_EDGE);
        cfg.createEdge(header, body, EdgeTypes.FALL_THROUGH_EDGE);
        cfg.createEdge(header, dereferencesPhi, EdgeTypes.IFCMP_EDGE);
        cfg.createEdge(body, dereferencesCarriedValue, EdgeTypes.FALL_THROUGH_EDGE);
        cfg.createEdge(body, skipsDereference, EdgeTypes.IFCMP_EDGE);
        cfg.createEdge(dereferencesCarriedValue, latch, EdgeTypes.FALL_THROUGH_EDGE);
        cfg.createEdge(dereferencesCarriedValue, cfg.getExit(), EdgeTypes.IFCMP_EDGE);
        cfg.createEdge(latch, headerEntry, EdgeTypes.GOTO_EDGE);
        cfg.createEdge(skipsDereference, cfg.getExit(), EdgeTypes.RETURN_EDGE);
        cfg.createEdge(dereferencesPhi, cfg.getExit(), EdgeTypes.RETURN_EDGE);

        ValueNumberFactory factory = new ValueNumberFactory();
        int constantPhiFlags = ValueNumber.CONSTANT_VALUE | ValueNumber.PHI_NODE;
        ValueNumber carriedValue = factory.createFreshValue(carriesLiteral ? ValueNumber.CONSTANT_VALUE : constantPhiFlags);
        ValueNumber phi = factory.createFreshValue(ValueNumber.PHI_NODE);
        ValueNumber deadPhi = factory.createFreshValue(constantPhiFlags);
        // Keep the flagged phi live in a second slot to exercise back-edge
        // eligibility independently from restoring dead values during projection.
        ValueNumber otherLocal = carriesLiteral ? factory.createFreshValue() : carriedValue;
        ValueNumberFrame carriedValueFrame = frameWithLocals(carriedValue, otherLocal);
        ValueNumberFrame phiFrame = frameWithLocals(phi, otherLocal);
        ValueNumberAnalysis values = mock(ValueNumberAnalysis.class);
        when(values.getFactory()).thenReturn(factory);
        when(values.getNumValuesAllocated()).thenReturn(factory.getNumValuesAllocated());
        ValueNumberDataflow valueDataflow = mock(ValueNumberDataflow.class);
        when(valueDataflow.getAnalysis()).thenReturn(values);
        when(valueDataflow.getStartFact(any())).thenAnswer(call -> {
            BasicBlock block = call.getArgument(0);
            return block == headerEntry || block == header || block == body || block == dereferencesPhi ? phiFrame : carriedValueFrame;
        });
        when(valueDataflow.getResultFact(any())).thenAnswer(call -> {
            BasicBlock block = call.getArgument(0);
            return block == headerEntry || block == header || block == dereferencesPhi ? phiFrame : carriedValueFrame;
        });

        // Visit the path that skips the dereference after the latch. The body first has
        // a dereference, then loses it when that path is included in the meet.
        List<BasicBlock> order = List.of(cfg.getExit(), dereferencesPhi, dereferencesCarriedValue, body, header,
                headerEntry, cfg.getEntry(), latch, skipsDereference);
        DepthFirstSearch dfs = new DepthFirstSearch(cfg);
        dfs.search();
        UnconditionalValueDerefAnalysis analysis = new UnconditionalValueDerefAnalysis(new ReverseDepthFirstSearch(cfg),
                dfs, cfg, method.getMethod(), method, valueDataflow, mock(AssertionMethods.class)) {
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
                } else if (block == dereferencesCarriedValue) {
                    fact.addDeref(carriedValue, new Location(handle, block));
                } else if (block == body && carriesLiteral && fact.isUnconditionallyDereferenced(carriedValue)) {
                    fact.addDeref(deadPhi, new Location(handle, block));
                } else if (block == header) {
                    assertFalse(fact.isUnconditionallyDereferenced(deadPhi), "Projection restored a dead phi");
                }
            }

            @Override
            public void finishIteration() {
                assertTrue(getResultFact(headerEntry).isEmpty());
                if (firstIteration) {
                    assertEquals(carriesLiteral, getResultFact(latch).isUnconditionallyDereferenced(carriedValue),
                            "Only a literal can carry this dereference across the back edge");
                    firstIteration = false;
                }
            }
        };

        new Dataflow<>(cfg, analysis).execute();

        assertFalse(analysis.getResultFact(body).isUnconditionallyDereferenced(carriedValue));
        assertFalse(analysis.getResultFact(latch).isUnconditionallyDereferenced(carriedValue));
    }

    private static BasicBlock addBlock(CFG cfg, InstructionList instructions) {
        BasicBlock block = cfg.allocate();
        block.addInstruction(instructions.append(InstructionConst.NOP));
        return block;
    }

    private static ValueNumberFrame frameWithLocals(ValueNumber first, ValueNumber second) {
        ValueNumberFrame frame = new ValueNumberFrame(2);
        frame.setValue(0, first);
        frame.setValue(1, second);
        return frame;
    }
}
