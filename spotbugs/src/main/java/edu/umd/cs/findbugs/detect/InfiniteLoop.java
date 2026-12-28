/*
 * FindBugs - Find bugs in Java programs
 * Copyright (C) 2006 University of Maryland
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

package edu.umd.cs.findbugs.detect;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;

import org.apache.bcel.Const;
import org.apache.bcel.classfile.Code;
import org.jspecify.annotations.NonNull;

import edu.umd.cs.findbugs.BugInstance;
import edu.umd.cs.findbugs.BugReporter;
import edu.umd.cs.findbugs.LocalVariableAnnotation;
import edu.umd.cs.findbugs.OpcodeStack;
import edu.umd.cs.findbugs.OpcodeStack.Item;
import edu.umd.cs.findbugs.SourceLineAnnotation;
import edu.umd.cs.findbugs.bcel.OpcodeStackDetector;
import edu.umd.cs.findbugs.visitclass.Util;

public class InfiniteLoop extends OpcodeStackDetector {

    //    private static final boolean active = true;

    List<BitSet> regModifiedAt = new ArrayList<>();

    @NonNull
    BitSet getModifiedBitSet(int reg) {
        while (regModifiedAt.size() <= reg) {
            regModifiedAt.add(new BitSet());
        }
        return regModifiedAt.get(reg);
    }

    private void regModifiedAt(int reg, int pc) {
        BitSet b = getModifiedBitSet(reg);
        b.set(pc);
    }

    private void clearRegModified() {
        for (BitSet b : regModifiedAt) {
            b.clear();
        }
    }

    private boolean isRegModified(int reg, int firstPC, int lastPC) {
        if (reg < 0) {
            return false;
        }
        BitSet b = getModifiedBitSet(reg);
        int modified = b.nextSetBit(firstPC);
        return (modified >= firstPC && modified <= lastPC);
    }

    static class Jump {
        final int from;
        final int to;

        Jump(int from, int to) {
            this.from = from;
            this.to = to;
        }

        @Override
        public String toString() {
            return from + " -> " + to;
        }

        @Override
        public int hashCode() {
            return from * 37 + to;
        }

        @Override
        public boolean equals(Object o) {
            if (o == null) {
                return false;
            }
            if (this.getClass() != o.getClass()) {
                return false;
            }
            Jump that = (Jump) o;
            return this.from == that.from && this.to == that.to;
        }
    }

    static class BackwardsBranch extends Jump {
        final List<Integer> invariantRegisters = new LinkedList<>();

        final int numLastUpdates;

        BackwardsBranch(OpcodeStack stack, int from, int to) {
            super(from, to);
            numLastUpdates = stack.getNumLastUpdates();
            for (int i = 0; i < numLastUpdates; i++) {
                if (stack.getLastUpdate(i) < to) {
                    invariantRegisters.add(i);
                }
            }
        }

        @Override
        public int hashCode() {
            return 37 * super.hashCode() + 17 * invariantRegisters.hashCode() + numLastUpdates;
        }

        @Override
        public boolean equals(Object o) {
            if (!super.equals(o)) {
                return false;
            }
            BackwardsBranch that = (BackwardsBranch) o;
            return this.invariantRegisters.equals(that.invariantRegisters) && this.numLastUpdates == that.numLastUpdates;
        }
    }

    static class ForwardConditionalBranch extends Jump {
        final OpcodeStack.Item item0;
        final OpcodeStack.Item item1;

        ForwardConditionalBranch(OpcodeStack.Item item0, OpcodeStack.Item item1, int from, int to) {
            super(from, to);
            this.item0 = item0;
            this.item1 = item1;
        }

        @Override
        public int hashCode() {
            return 37 * super.hashCode() + 17 * item0.hashCode() + item1.hashCode();
        }

        @Override
        public boolean equals(Object o) {
            if (!super.equals(o)) {
                return false;
            }
            ForwardConditionalBranch that = (ForwardConditionalBranch) o;
            return this.item0.sameValue(that.item0) && this.item1.sameValue(that.item1);
        }

    }

    BugReporter bugReporter;

    HashSet<Jump> backwardReach = new HashSet<>();

    HashSet<BackwardsBranch> backwardBranches = new HashSet<>();

    HashSet<ForwardConditionalBranch> forwardConditionalBranches = new HashSet<>();

    LinkedList<Jump> forwardJumps = new LinkedList<>();

    private OpcodeStack.Item pendingComparisonItem0;
    private OpcodeStack.Item pendingComparisonItem1;
    private boolean pendingComparison;

    /**
     * Whether the previous instruction was a forward two-operand integer comparison whose operands were
     * both constants.
     *
     * <p>
     * {@code OpcodeStack} proves such a comparison always takes or never takes the jump and marks the
     * impossible direction unreachable ({@code TOP}), so the base class stops visiting it. When the
     * values are reversed ({@code 0 == x}), the forward jump is the one taken and the backward
     * {@code goto} ending the loop body is in the dead fall-through. That single dead backward branch is
     * still visited so the loop is reported, while other unreachable instructions - such as a dead
     * {@code return} or the body of a loop whose null check always jumps out - stay skipped.
     * </p>
     */
    private boolean afterConstantComparison;

    void addForwardJump(int from, int to) {
        if (from >= to) {
            return;
        }
        forwardJumps.add(new Jump(from, to));
    }

    int getFurthestJump(int from) {
        int result = Integer.MIN_VALUE;
        int from2 = getBackwardsReach(from);
        assert from2 <= from;
        from = from2;
        for (Jump f : forwardJumps) {
            if (f.from >= from && f.to > result) {
                result = f.to;
            }
        }
        return result;
    }

    public InfiniteLoop(BugReporter bugReporter) {
        this.bugReporter = bugReporter;
    }

    @Override
    public void visit(Code obj) {
        if (DEBUG) {
            System.out.println(getFullyQualifiedMethodName());
        }
        clearRegModified();
        backwardBranches.clear();
        forwardConditionalBranches.clear();
        forwardJumps.clear();
        backwardReach.clear();
        pendingComparisonItem0 = null;
        pendingComparisonItem1 = null;
        pendingComparison = false;
        afterConstantComparison = false;
        super.visit(obj);
        backwardBranchLoop: for (BackwardsBranch bb : backwardBranches) {
            LinkedList<ForwardConditionalBranch> myForwardBranches = new LinkedList<>();
            int myBackwardsReach = getBackwardsReach(bb.to);

            for (ForwardConditionalBranch fcb : forwardConditionalBranches) {
                if (myBackwardsReach < fcb.from && fcb.from < bb.from && bb.from < fcb.to) {
                    myForwardBranches.add(fcb);
                }
            }

            if (myForwardBranches.size() != 1) {
                continue;
            }
            ForwardConditionalBranch fcb = myForwardBranches.get(0);
            for (Jump fj : forwardJumps) {
                if (fcb.from != fj.from && myBackwardsReach < fj.from && fj.from < bb.from && bb.from < fj.to) {
                    continue backwardBranchLoop;
                }
            }

            if (isConstant(fcb.item0, bb) && isConstant(fcb.item1, bb)) {
                SourceLineAnnotation loopBottom = SourceLineAnnotation.fromVisitedInstruction(getClassContext(), this, bb.from);
                int loopBottomLine = loopBottom.getStartLine();
                SourceLineAnnotation loopTop = SourceLineAnnotation.fromVisitedInstruction(getClassContext(), this, bb.to);
                int loopTopLine = loopTop.getStartLine();
                BugInstance bug = new BugInstance(this, "IL_INFINITE_LOOP", HIGH_PRIORITY).addClassAndMethod(this)
                        .addSourceLine(this, fcb.from).addSourceLine(loopBottom)
                        .describe(SourceLineAnnotation.DESCRIPTION_LOOP_BOTTOM);
                int reg0 = fcb.item0.getRegisterNumber();
                boolean reg0Invariant = true;
                if (reg0 >= 0 && fcb.item0.getConstant() == null) {
                    reg0Invariant = !isRegModified(reg0, myBackwardsReach, bb.from);
                    SourceLineAnnotation lastChange = SourceLineAnnotation.fromVisitedInstruction(getClassContext(), this,
                            constantSince(fcb.item0));
                    int lastChangeLine = lastChange.getEndLine();
                    if (loopBottomLine != -1 && lastChangeLine != -1 && loopTopLine != -1 && loopTopLine <= lastChangeLine
                            && lastChangeLine < loopBottomLine) {
                        continue backwardBranchLoop;
                    }
                    bug.add(LocalVariableAnnotation.getLocalVariableAnnotation(getMethod(), reg0, fcb.from, bb.from))
                            .addSourceLine(lastChange).describe(SourceLineAnnotation.DESCRIPTION_LAST_CHANGE);
                }
                int reg1 = fcb.item1.getRegisterNumber();
                if (reg1 >= 0 && reg1 != reg0 && fcb.item1.getConstant() == null) {
                    SourceLineAnnotation lastChange = SourceLineAnnotation.fromVisitedInstruction(getClassContext(), this,
                            constantSince(fcb.item1));
                    int lastChangeLine = lastChange.getEndLine();
                    if (loopBottomLine != -1 && lastChangeLine != -1 && loopTopLine != -1 && loopTopLine <= lastChangeLine
                            && lastChangeLine < loopBottomLine) {
                        continue backwardBranchLoop;
                    }
                    bug.add(LocalVariableAnnotation.getLocalVariableAnnotation(getMethod(), reg1, fcb.from, bb.from))
                            .addSourceLine(lastChange).describe(SourceLineAnnotation.DESCRIPTION_LAST_CHANGE);
                }
                boolean reg1Invariant = true;
                if (reg1 >= 0) {
                    reg1Invariant = !isRegModified(reg1, myBackwardsReach, bb.from);
                }
                if (reg0Invariant && reg1Invariant) {
                    bugReporter.reportBug(bug);
                }
            }

        }
        if (DEBUG) {
            System.out.println();
        }

    }

    private boolean isConstant(Item item0, BackwardsBranch bb) {

        int reg = item0.getRegisterNumber();
        if (reg >= 0) {
            return bb.invariantRegisters.contains(reg) || reg >= bb.numLastUpdates;
        }
        return item0.getConstant() != null;
    }

    @Override
    public void sawBranchTo(int target) {
        addForwardJump(getPC(), target);
    }

    /**
     * Visit the dead backward {@code goto} left by a constant comparison, and keep the base class
     * reachability filter for everything else.
     *
     * <p>
     * Bailing out on a {@code TOP} stack drops the unconditional backward branch of a loop whose
     * condition compares two constants with the operands reversed: javac compiles {@code 0 == x} into
     * {@code iconst_0}, the read of {@code x}, a forward {@code if_icmpne} and finally a backward
     * {@code goto}. The opcode stack can prove the forward comparison exits the loop and marks the
     * {@code goto} unreachable, losing the whole loop, so the same loop is reported or not depending only
     * on how the comparison was spelled. Only that backward {@code goto} right after the comparison is
     * visited while {@code TOP}; other unreachable instructions keep being skipped.
     * </p>
     */
    @Override
    public boolean beforeOpcode(int seen) {
        boolean reachable = super.beforeOpcode(seen);
        boolean deadLoopBackEdge = afterConstantComparison && !reachable && seen == Const.GOTO && getBranchOffset() < 0;
        afterConstantComparison = false;
        return reachable || deadLoopBackEdge;
    }

    /**
     * @return the operand at {@code stackOffset} of the current stack, or {@code null} when the stack
     *         state is unknown or holds fewer operands than that
     */
    private Item stackItem(int stackOffset) {
        if (stack.isTop() || stack.getStackDepth() <= stackOffset) {
            return null;
        }
        return stack.getStackItem(stackOffset);
    }

    /**
     * @return the comparison operand pair of the current opcode, or {@code null} when either operand is
     *         not available
     */
    private Item[] comparisonOperands(int operands) {
        Item[] items = new Item[operands];
        for (int i = 0; i < operands; i++) {
            items[i] = stackItem(i);
            if (items[i] == null) {
                return null;
            }
        }
        return items;
    }

    static final boolean DEBUG = false;

    @Override
    public void sawOpcode(int seen) {
        if (DEBUG) {
            System.out.printf("%3d %-15s %s%n", getPC(), Const.getOpcodeName(seen), stack);
        }
        if (isRegisterStore()) {
            regModifiedAt(getRegisterOperand(), getPC());
        }
        switch (seen) {
        case Const.FCMPG:
        case Const.FCMPL:
        case Const.DCMPG:
        case Const.DCMPL: {
            Item[] cmp = comparisonOperands(2);
            if (cmp == null) {
                break;
            }
            pendingComparisonItem0 = cmp[0];
            pendingComparisonItem1 = cmp[1];
            pendingComparison = true;
            break;
        }

        case Const.GOTO:
            if (getBranchOffset() < 0) {
                BackwardsBranch bb = new BackwardsBranch(stack, getPC(), getBranchTarget());
                if (!bb.invariantRegisters.isEmpty()) {
                    backwardBranches.add(bb);
                }
                addBackwardsReach();
                /*
                if (false) {
                    int target = getBranchTarget();
                    if (getFurthestJump(target) > getPC())
                        break;
                    if (getMethodName().equals("run") || getMethodName().equals("main"))
                        break;
                    BugInstance bug = new BugInstance(this, "IL_INFINITE_LOOP", LOW_PRIORITY).addClassAndMethod(this)
                            .addSourceLine(this, getPC());
                    reportPossibleBug(bug);
                }
                 */
            }

            break;
        case Const.ARETURN:
        case Const.IRETURN:
        case Const.RETURN:
        case Const.DRETURN:
        case Const.FRETURN:
        case Const.LRETURN:
        case Const.ATHROW:
            addForwardJump(getPC(), Integer.MAX_VALUE);
            break;

        case Const.LOOKUPSWITCH:
        case Const.TABLESWITCH: {
            OpcodeStack.Item item0 = stackItem(0);
            if (item0 == null) {
                break;
            }
            if (getDefaultSwitchOffset() > 0) {
                forwardConditionalBranches.add(new ForwardConditionalBranch(item0, item0, getPC(), getPC()
                        + getDefaultSwitchOffset()));
            }
            for (int offset : getSwitchOffsets()) {
                if (offset > 0) {
                    forwardConditionalBranches.add(new ForwardConditionalBranch(item0, item0, getPC(), getPC() + offset));
                }
            }
            break;
        }
        case Const.IFNE:
        case Const.IFEQ:
        case Const.IFLE:
        case Const.IFLT:
        case Const.IFGE:
        case Const.IFGT:
        case Const.IFNONNULL:
        case Const.IFNULL: {
            addBackwardsReach();

            OpcodeStack.Item item0 = stackItem(0);
            if (item0 == null) {
                break;
            }
            OpcodeStack.Item item1 = item0;

            if (pendingComparison) {
                item0 = pendingComparisonItem0;
                item1 = pendingComparisonItem1;
            }

            int target = getBranchTarget();
            if (getBranchOffset() > 0) {
                forwardConditionalBranches.add(new ForwardConditionalBranch(item0, item1, getPC(), target));
                break;
            }
            if (getFurthestJump(target) > getPC()) {
                break;
            }

            // Both operands of a floating-point comparison must remain unchanged
            // for the backward branch to indicate an infinite loop.
            if (constantSince(item0, target) && constantSince(item1, target)) {
                int since0 = constantSince(item0);
                BugInstance bug = new BugInstance(this, "IL_INFINITE_LOOP", HIGH_PRIORITY).addClassAndMethod(this).addSourceLine(
                        this, getPC());
                int reg0 = item0.getRegisterNumber();
                if (reg0 >= 0) {
                    bug.add(LocalVariableAnnotation.getLocalVariableAnnotation(getMethod(), reg0, getPC(), target))
                            .addSourceLine(this, since0);
                }
                if (reg0 < 0 || !isRegModified(reg0, target, getPC())) {
                    reportPossibleBug(bug);
                }

            }
        }
            break;
        case Const.IF_ACMPEQ:
        case Const.IF_ACMPNE:
        case Const.IF_ICMPNE:
        case Const.IF_ICMPEQ:
        case Const.IF_ICMPGT:
        case Const.IF_ICMPLE:
        case Const.IF_ICMPLT:
        case Const.IF_ICMPGE: {
            addBackwardsReach();
            OpcodeStack.Item item0 = stackItem(0);
            OpcodeStack.Item item1 = stackItem(1);
            if (item0 == null || item1 == null) {
                break;
            }
            int target = getBranchTarget();
            if (getBranchOffset() > 0) {
                forwardConditionalBranches.add(new ForwardConditionalBranch(item0, item1, getPC(), target));
                afterConstantComparison = item0.getConstant() instanceof Integer && item1.getConstant() instanceof Integer;
                break;
            }
            if (getFurthestJump(target) > getPC()) {
                break;
            }

            if (constantSince(item0, target) && constantSince(item1, target)) {
                // When both operands have known constant integer values, evaluate the actual
                // comparison. If the backward-branch condition is always false the loop exits
                // after its first (and only) iteration - it is not an infinite loop.
                // item0 is the top-of-stack operand (value2) and item1 is below it (value1);
                // the branch is taken when: value1 <op> value2, i.e., item1 <op> item0.
                Object rawConst0 = item0.getConstant();
                Object rawConst1 = item1.getConstant();
                if (rawConst0 instanceof Integer && rawConst1 instanceof Integer) {
                    int v0 = (Integer) rawConst0;
                    int v1 = (Integer) rawConst1;
                    boolean branchTaken;
                    switch (seen) {
                    case Const.IF_ICMPLT:
                        branchTaken = v1 < v0;
                        break;
                    case Const.IF_ICMPLE:
                        branchTaken = v1 <= v0;
                        break;
                    case Const.IF_ICMPGT:
                        branchTaken = v1 > v0;
                        break;
                    case Const.IF_ICMPGE:
                        branchTaken = v1 >= v0;
                        break;
                    case Const.IF_ICMPEQ:
                        branchTaken = v1 == v0;
                        break;
                    case Const.IF_ICMPNE:
                        branchTaken = v1 != v0;
                        break;
                    default:
                        branchTaken = true;
                        break;
                    }
                    if (!branchTaken) {
                        // Backward branch never taken: loop exits immediately - not infinite.
                        break;
                    }
                }
                BugInstance bug = new BugInstance(this, "IL_INFINITE_LOOP", HIGH_PRIORITY).addClassAndMethod(this).addSourceLine(
                        this, getPC());
                int reg0 = item0.getRegisterNumber();
                if (reg0 >= 0) {
                    bug.add(LocalVariableAnnotation.getLocalVariableAnnotation(getMethod(), reg0, getPC(), target));
                }
                int reg1 = item1.getRegisterNumber();
                if (reg1 >= 0) {
                    bug.add(LocalVariableAnnotation.getLocalVariableAnnotation(getMethod(), reg1, getPC(), target));
                }

                reportPossibleBug(bug);
            }

        }
            break;
        default:
            break;
        }

        if (seen != Const.FCMPG
                && seen != Const.FCMPL
                && seen != Const.DCMPG
                && seen != Const.DCMPL) {
            pendingComparisonItem0 = null;
            pendingComparisonItem1 = null;
            pendingComparison = false;
        }
    }

    /**
     *
     */
    private void addBackwardsReach() {
        if (getBranchOffset() >= 0) {
            return;
        }
        int target = getBranchTarget();
        for (Jump j : backwardReach) {
            if (j.to < target && target <= j.from) {
                target = j.to;
            }
        }
        assert target <= getBranchTarget();
        assert target < getPC();
        for (Iterator<Jump> i = backwardReach.iterator(); i.hasNext();) {
            Jump j = i.next();
            if (target <= j.to && getPC() >= j.from) {
                i.remove();
            }
        }
        backwardReach.add(new Jump(getPC(), target));
    }

    private int getBackwardsReach(int target) {
        int originalTarget = target;
        for (Jump j : backwardReach) {
            if (j.to < target && target <= j.from) {
                target = j.to;
            }
        }
        assert target <= originalTarget;
        return target;
    }

    private boolean constantSince(Item item1, int branchTarget) {
        int reg = item1.getRegisterNumber();
        if (reg >= 0) {
            return stack.getLastUpdate(reg) < getBackwardsReach(branchTarget);
        }
        return item1.getConstant() != null;
    }

    private int constantSince(Item item1) {
        int reg = item1.getRegisterNumber();
        if (reg >= 0) {
            return stack.getLastUpdate(reg);
        }
        return Integer.MAX_VALUE;

    }

    void reportPossibleBug(BugInstance bug) {
        int catchSize = Util.getSizeOfSurroundingTryBlock(getConstantPool(), getCode(), "java/io/EOFException", getPC());
        if (catchSize < Integer.MAX_VALUE) {
            bug.lowerPriorityALot();
        } else {
            catchSize = Util.getSizeOfSurroundingTryBlock(getConstantPool(), getCode(), "java/lang/NoSuchElementException",
                    getPC());
            if (catchSize < Integer.MAX_VALUE) {
                bug.lowerPriorityALot();
            } else {
                LocalVariableAnnotation lv = bug.getPrimaryLocalVariableAnnotation();
                if (lv == null && "run".equals(getMethodName())) {
                    bug.lowerPriority();
                }
            }
        }
        bugReporter.reportBug(bug);
    }
}
