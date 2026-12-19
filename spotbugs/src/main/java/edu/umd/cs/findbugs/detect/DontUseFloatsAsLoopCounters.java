package edu.umd.cs.findbugs.detect;

import org.apache.bcel.Const;
import org.apache.bcel.classfile.Code;

import edu.umd.cs.findbugs.BugInstance;
import edu.umd.cs.findbugs.BugReporter;
import edu.umd.cs.findbugs.StatelessDetector;
import edu.umd.cs.findbugs.bcel.OpcodeStackDetector;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public class DontUseFloatsAsLoopCounters extends OpcodeStackDetector implements StatelessDetector {

    private final BugReporter bugReporter;
    private final Map<Integer, Integer> lastAdditiveStore = new HashMap<>();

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
        lastAdditiveStore.clear();
        super.visit(obj);
    }

    @Override
    public void sawOpcode(int seen) {
        if (FLOAT_STORERS.contains(seen)) {
            int register = getRegisterOperand();
            if (FLOAT_ADDITIVE_OPS.contains(getPrevOpcode(1))) {
                lastAdditiveStore.put(register, getPC());
            } else {
                lastAdditiveStore.remove(register);
            }
        } else if ((seen == Const.GOTO || seen == Const.GOTO_W) && getBranchTarget() < getPC()) {
            int loopStart = getBranchTarget();
            int counterRegister = getLoopCounterRegister(loopStart);
            // The counter may be updated anywhere in the loop body before the backward branch.
            if (counterRegister >= 0 && lastAdditiveStore.getOrDefault(counterRegister, -1) > loopStart) {
                bugReporter.reportBug(new BugInstance(this, "FL_FLOATS_AS_LOOP_COUNTERS", NORMAL_PRIORITY)
                        .addClassAndMethod(this).addSourceLine(this, loopStart));
            }
        }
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
