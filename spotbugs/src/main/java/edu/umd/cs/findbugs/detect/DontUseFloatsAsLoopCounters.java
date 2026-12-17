package edu.umd.cs.findbugs.detect;

import org.apache.bcel.Const;
import org.apache.bcel.classfile.Code;
import org.apache.bcel.generic.InstructionHandle;
import org.apache.bcel.generic.StoreInstruction;

import edu.umd.cs.findbugs.BugInstance;
import edu.umd.cs.findbugs.BugReporter;
import edu.umd.cs.findbugs.OpcodeStack;
import edu.umd.cs.findbugs.StatelessDetector;
import edu.umd.cs.findbugs.ba.AnalysisContext;
import edu.umd.cs.findbugs.ba.BasicBlock;
import edu.umd.cs.findbugs.ba.CFG;
import edu.umd.cs.findbugs.ba.CFGBuilderException;
import edu.umd.cs.findbugs.bcel.OpcodeStackDetector;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * The custom user value of a stack item is the set of registers of the local variables from which the item was loaded,
 * or whose values were increased or decreased to compute the item.
 */
@OpcodeStack.CustomUserValue
public class DontUseFloatsAsLoopCounters extends OpcodeStackDetector implements StatelessDetector {

    private final BugReporter bugReporter;
    /** PCs of the stores that increase or decrease the previous value of their variable */
    private final Set<Integer> counterUpdates = new HashSet<>();
    private Set<Integer> sourceRegisters = Set.of();

    private static final Map<Integer, Integer> FLOAT_LOADERS = Map.of(
            (int) Const.FLOAD, 2,
            (int) Const.FLOAD_0, 1,
            (int) Const.FLOAD_1, 1,
            (int) Const.FLOAD_2, 1,
            (int) Const.FLOAD_3, 1,
            (int) Const.DLOAD, 2,
            (int) Const.DLOAD_0, 1,
            (int) Const.DLOAD_1, 1,
            (int) Const.DLOAD_2, 1,
            (int) Const.DLOAD_3, 1);

    private static final Map<Integer, Integer> FLOAT_CONSTANT_PUSHERS = Map.of(
            (int) Const.FCONST_0, 1,
            (int) Const.FCONST_1, 1,
            (int) Const.FCONST_2, 1,
            (int) Const.DCONST_0, 1,
            (int) Const.DCONST_1, 1,
            (int) Const.LDC, 2,
            (int) Const.LDC_W, 3,
            (int) Const.LDC2_W, 3);

    private static final Set<Integer> FLOAT_COMPARERS = Set.of(
            (int) Const.FCMPG,
            (int) Const.FCMPL,
            (int) Const.DCMPG,
            (int) Const.DCMPL);

    private static final Set<Integer> FLOAT_STORERS = Set.of(
            (int) Const.FSTORE,
            (int) Const.FSTORE_0,
            (int) Const.FSTORE_1,
            (int) Const.FSTORE_2,
            (int) Const.FSTORE_3,
            (int) Const.DSTORE,
            (int) Const.DSTORE_0,
            (int) Const.DSTORE_1,
            (int) Const.DSTORE_2,
            (int) Const.DSTORE_3);

    private static final Set<Integer> FLOAT_ADDITIVE_OPS = Set.of(
            (int) Const.FADD,
            (int) Const.FSUB,
            (int) Const.DADD,
            (int) Const.DSUB);

    public DontUseFloatsAsLoopCounters(BugReporter bugReporter) {
        this.bugReporter = bugReporter;
    }

    @Override
    public void visit(Code obj) {
        counterUpdates.clear();
        sourceRegisters = Set.of();
        super.visit(obj);
    }

    @Override
    public void sawOpcode(int seen) {
        sourceRegisters = Set.of();
        if (FLOAT_LOADERS.containsKey(seen)) {
            // The register number of the stack item may be the one of the variable the value was copied from.
            sourceRegisters = Set.of(getRegisterOperand());
        } else if (FLOAT_ADDITIVE_OPS.contains(seen)) {
            sourceRegisters = getUpdatedRegisters(seen);
        }

        if (FLOAT_STORERS.contains(seen)) {
            OpcodeStack.Item value = stack.getStackItem(0);
            // A value loaded from a local variable may have been computed outside of the loop.
            if (value.getRegisterNumber() < 0 && getSourceRegisters(value).contains(getRegisterOperand())) {
                counterUpdates.add(getPC());
            }
        } else if ((seen == Const.GOTO || seen == Const.GOTO_W) && getBranchTarget() < getPC()) {
            int loopStart = getBranchTarget();
            int counterRegister = getLoopCounterRegister(loopStart);
            if (counterRegister >= 0 && isUpdatedInLoop(counterRegister, loopStart)) {
                bugReporter.reportBug(new BugInstance(this, "FL_FLOATS_AS_LOOP_COUNTERS", NORMAL_PRIORITY)
                        .addClassAndMethod(this).addSourceLine(this, loopStart));
            }
        }
    }

    @Override
    public void afterOpcode(int seen) {
        super.afterOpcode(seen);
        if (!sourceRegisters.isEmpty() && stack.getStackDepth() > 0) {
            stack.getStackItem(0).setUserValue(sourceRegisters);
        }
    }

    /**
     * Get the registers of the local variables that are increased or decreased by an additive operation.
     */
    private Set<Integer> getUpdatedRegisters(int seen) {
        Set<Integer> registers = new HashSet<>(getSourceRegisters(stack.getStackItem(1)));
        if (seen == Const.FADD || seen == Const.DADD) {
            registers.addAll(getSourceRegisters(stack.getStackItem(0)));
        }
        return registers;
    }

    @SuppressWarnings("unchecked")
    private static Set<Integer> getSourceRegisters(OpcodeStack.Item item) {
        Set<Integer> registers = (Set<Integer>) item.getUserValue();
        if (registers != null) {
            return registers;
        }
        // The user value may be lost where branches merge.
        return item.getRegisterNumber() >= 0 ? Set.of(item.getRegisterNumber()) : Set.of();
    }

    /**
     * Check whether the stores to the register that reach the current backward branch update its previous value.
     */
    private boolean isUpdatedInLoop(int register, int loopStart) {
        if (counterUpdates.isEmpty()) {
            return false;
        }
        CFG cfg;
        try {
            cfg = getClassContext().getCFG(getMethod());
        } catch (CFGBuilderException e) {
            AnalysisContext.logError("Error building CFG for " + getFullyQualifiedMethodName(), e);
            return false;
        }

        boolean updated = false;
        Set<BasicBlock> visited = new HashSet<>();
        Deque<BasicBlock> blocks = new ArrayDeque<>(cfg.getBlocksContainingInstructionWithOffset(getPC()));
        while (!blocks.isEmpty()) {
            BasicBlock block = blocks.remove();
            if (!visited.add(block)) {
                continue;
            }
            int storePC = getLastStore(block, register);
            if (storePC >= 0) {
                if (!counterUpdates.contains(storePC)) {
                    return false;
                }
                updated = true;
            } else if (!block.containsInstructionWithOffset(loopStart)) {
                for (Iterator<BasicBlock> i = cfg.predecessorIterator(block); i.hasNext();) {
                    blocks.add(i.next());
                }
            }
        }
        return updated;
    }

    private static int getLastStore(BasicBlock block, int register) {
        for (Iterator<InstructionHandle> i = block.instructionReverseIterator(); i.hasNext();) {
            InstructionHandle handle = i.next();
            if (handle.getInstruction() instanceof StoreInstruction
                    && ((StoreInstruction) handle.getInstruction()).getIndex() == register) {
                return handle.getPosition();
            }
        }
        return -1;
    }

    private int getLoopCounterRegister(int startPC) {
        int loadOpcode = getCodeByte(startPC);
        if (!FLOAT_LOADERS.containsKey(loadOpcode)) {
            return -1;
        }

        int nextPC = startPC + FLOAT_LOADERS.get(loadOpcode);

        if (!FLOAT_CONSTANT_PUSHERS.containsKey(getCodeByte(nextPC))) {
            return -1;
        }

        nextPC += FLOAT_CONSTANT_PUSHERS.get(getCodeByte(nextPC));

        if (!FLOAT_COMPARERS.contains(getCodeByte(nextPC++)) || !isBranch(getCodeByte(nextPC))) {
            return -1;
        }

        if (loadOpcode == Const.FLOAD || loadOpcode == Const.DLOAD) {
            return getCodeByte(startPC + 1);
        }
        return loadOpcode >= Const.DLOAD_0 ? loadOpcode - Const.DLOAD_0 : loadOpcode - Const.FLOAD_0;
    }
}
