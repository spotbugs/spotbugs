/*
 * FindBugs - Find bugs in Java programs
 * Copyright (C) 2003,2004 University of Maryland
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

import edu.umd.cs.findbugs.BugAccumulator;
import edu.umd.cs.findbugs.BugInstance;
import edu.umd.cs.findbugs.BugReporter;
import edu.umd.cs.findbugs.LocalVariableAnnotation;
import edu.umd.cs.findbugs.OpcodeStack;
import edu.umd.cs.findbugs.ba.AnalysisContext;
import edu.umd.cs.findbugs.ba.BasicBlock;
import edu.umd.cs.findbugs.ba.CFG;
import edu.umd.cs.findbugs.ba.CFGBuilderException;
import edu.umd.cs.findbugs.ba.Hierarchy2;
import edu.umd.cs.findbugs.ba.Location;
import edu.umd.cs.findbugs.ba.OpcodeStackScanner;
import edu.umd.cs.findbugs.ba.XFactory;
import edu.umd.cs.findbugs.ba.XField;
import edu.umd.cs.findbugs.ba.XMethod;
import edu.umd.cs.findbugs.ba.type.TypeFrameModelingVisitor;
import edu.umd.cs.findbugs.bcel.OpcodeStackDetector;
import edu.umd.cs.findbugs.classfile.CheckedAnalysisException;
import edu.umd.cs.findbugs.classfile.ClassDescriptor;
import edu.umd.cs.findbugs.classfile.MethodDescriptor;
import edu.umd.cs.findbugs.util.ClassName;
import edu.umd.cs.findbugs.util.MutableClasses;
import edu.umd.cs.findbugs.util.NestedAccessUtil;
import org.apache.bcel.Const;
import org.apache.bcel.classfile.JavaClass;
import org.apache.bcel.classfile.Method;
import org.apache.bcel.generic.ConstantPoolGen;
import org.apache.bcel.generic.FieldInstruction;
import org.apache.bcel.generic.Instruction;
import org.apache.bcel.generic.InstructionHandle;
import org.apache.bcel.generic.PUTFIELD;
import org.apache.bcel.generic.PUTSTATIC;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public class FindReturnRef extends OpcodeStackDetector {
    private boolean check = false;

    private boolean staticMethod = false;

    private int parameterCount;

    private XField fieldUnderClone = null;
    private OpcodeStack.Item paramUnderClone = null;
    private XField fieldCloneUnderCast = null;
    private OpcodeStack.Item paramCloneUnderCast = null;
    private XField bufferFieldUnderDuplication = null;
    private OpcodeStack.Item bufferParamUnderDuplication = null;
    private XField bufferFieldUnderArrayAccess = null;
    private OpcodeStack.Item bufferParamUnderArrayAccess = null;
    private XField fieldUnderWrapToBuffer = null;
    private OpcodeStack.Item paramUnderWrapToBuffer = null;

    private final Map<OpcodeStack.Item, XField> bufferFieldDuplicates = new HashMap<>();
    private final Map<OpcodeStack.Item, OpcodeStack.Item> bufferParamDuplicates = new HashMap<>();
    private final Map<OpcodeStack.Item, XField> bufferFieldArrays = new HashMap<>();
    private final Map<OpcodeStack.Item, OpcodeStack.Item> bufferParamArrays = new HashMap<>();
    private final Map<OpcodeStack.Item, XField> arrayFieldsWrappedToBuffers = new HashMap<>();
    private final Map<OpcodeStack.Item, OpcodeStack.Item> arrayParamsWrappedToBuffers = new HashMap<>();
    private final Map<OpcodeStack.Item, XField> arrayFieldClones = new HashMap<>();
    private final Map<OpcodeStack.Item, OpcodeStack.Item> arrayParamClones = new HashMap<>();
    private final Map<XField, List<OpcodeStack.Item>> fieldValues = new HashMap<>();

    // Lists created by Collections.singletonList(x) or List.of(x), where x is a field of this class or a parameter
    private final Map<OpcodeStack.Item, XField> fieldsWrappedToLists = new HashMap<>();
    private final Map<OpcodeStack.Item, OpcodeStack.Item> paramsWrappedToLists = new HashMap<>();
    private boolean underWrapToList = false;
    private XField fieldUnderWrapToList = null;
    private OpcodeStack.Item paramUnderWrapToList = null;
    // The value on top of the stack at listElementPC is the only element of such a list, read back with List.get()
    private XField listElementField = null;
    private OpcodeStack.Item listElementParam = null;
    private int listElementPC = -1;

    private final BugAccumulator bugAccumulator;

    private static final Pattern BUFFER_CLASS_PATTERN = Pattern.compile("Ljava/nio/[A-Za-z]+Buffer;");
    private static final Pattern DUPLICATE_METHODS_SIGNATURE_PATTERN =
            Pattern.compile("\\(\\)Ljava/nio/[A-Za-z]+Buffer;");
    private static final Pattern ARRAY_METHOD_SIGNATURE_PATTERN =
            Pattern.compile("\\(\\)\\[.");
    private static final Pattern WRAP_METHOD_SIGNATURE_PATTERN =
            Pattern.compile("\\(\\[.\\)Ljava/nio/[A-Za-z]+Buffer;");

    private enum CaptureKind {
        NONE, REP, ARRAY_CLONE, BUF
    }

    public FindReturnRef(BugReporter bugReporter) {
        this.bugAccumulator = new BugAccumulator(bugReporter);
    }

    @Override
    public void visitAfter(JavaClass obj) {
        bugAccumulator.reportAccumulatedBugs();
    }

    @Override
    public void visit(JavaClass obj) {
        for (Method m : obj.getMethods()) {
            collectData(obj, m);
        }
    }

    private void collectData(JavaClass javaClass, Method m) {
        try {
            CFG cfg = getClassContext().getCFG(m);
            ConstantPoolGen cpg = getClassContext().getConstantPoolGen();
            for (Iterator<Location> loci = cfg.locationIterator(); loci.hasNext();) {
                Location loc = loci.next();
                InstructionHandle ih = loc.getHandle();
                Instruction ins = ih.getInstruction();
                if (ins instanceof PUTFIELD || ins instanceof PUTSTATIC) {
                    int pc = ih.getPosition();
                    OpcodeStack currentStack = OpcodeStackScanner.getStackAt(javaClass, m, pc);
                    XField field = XFactory.createXField((FieldInstruction) ins, cpg);
                    fieldValues.computeIfAbsent(field, k -> new ArrayList<>());

                    if (!currentStack.isTop()) {
                        // We might be at an instruction eliminated by OpcodeStackScanner, for instance because it is after if(1 != 1)
                        fieldValues.get(field).add(currentStack.getStackItem(0));
                    }

                    if (currentStack.hasIncomingBranches(pc)) {
                        for (Iterator<BasicBlock> bi = cfg.predecessorIterator(loc.getBasicBlock()); bi.hasNext();) {
                            BasicBlock previousBlock = bi.next();
                            InstructionHandle lastInstruction = previousBlock.getLastInstruction();

                            // The CFG might have been optimized in BetterCFGBuilder2.optimize() :
                            // The instruction targeters might be removed and some instructions are replaced by noop
                            if (ih.hasTargeters() && lastInstruction != null) {
                                OpcodeStack prevStack = OpcodeStackScanner.getStackAt(javaClass, m, lastInstruction.getPosition());
                                if (prevStack.getStackDepth() > 1) {
                                    fieldValues.get(field).add(prevStack.getStackItem(0));
                                }
                            }
                        }
                    }
                }
            }
        } catch (CFGBuilderException e) {
            AnalysisContext.logError(String.format("Error happened while analyzing %s", javaClass.getClassName()), e);
        }
    }

    @Override
    public void visit(Method obj) {
        check = obj.isPublic() && (getThisClass().isPublic() || overridesMethodFromPublicSupertype(obj));
        if (!check) {
            return;
        }
        staticMethod = obj.isStatic();
        parameterCount = getNumberMethodArguments();

        if (!staticMethod) {
            parameterCount++;
        }

        fieldsWrappedToLists.clear();
        paramsWrappedToLists.clear();
        listElementPC = -1;

        super.visit(obj);
    }

    @Override
    public void sawOpcode(int seen) {
        if (!check) {
            return;
        }

        fieldUnderClone = null;
        paramUnderClone = null;
        fieldCloneUnderCast = null;
        paramCloneUnderCast = null;
        fieldUnderWrapToBuffer = null;
        paramUnderWrapToBuffer = null;
        bufferFieldUnderDuplication = null;
        bufferParamUnderDuplication = null;
        bufferFieldUnderArrayAccess = null;
        bufferParamUnderArrayAccess = null;
        underWrapToList = false;
        fieldUnderWrapToList = null;
        paramUnderWrapToList = null;

        boolean listElementOnTop = getPC() == listElementPC;
        XField elementField = listElementOnTop ? listElementField : null;
        OpcodeStack.Item elementParam = listElementOnTop ? listElementParam : null;
        listElementPC = -1;

        if (staticMethod && seen == Const.PUTSTATIC && nonPublicFieldOperand()
                && MutableClasses.mutableSignature(getSigConstantOperand())) {
            OpcodeStack.Item top = stack.getStackItem(0);
            CaptureKind capture = getPotentialCapture(top, elementParam);
            if (capture != CaptureKind.NONE) {
                bugAccumulator.accumulateBug(
                        new BugInstance(this, "EI_EXPOSE_STATIC_" + (capture == CaptureKind.BUF ? "BUF2" : "REP2"),
                                capture == CaptureKind.REP ? NORMAL_PRIORITY : LOW_PRIORITY)
                                .addClassAndMethod(this)
                                .addReferencedField(this)
                                .add(LocalVariableAnnotation.getLocalVariableAnnotation(getMethod(),
                                        top.getRegisterNumber(),
                                        getPC(), getPC() - 1)), this);
            }
        }
        if (!staticMethod && seen == Const.PUTFIELD && nonPublicFieldOperand()
                && MutableClasses.mutableSignature(getSigConstantOperand())) {
            OpcodeStack.Item top = stack.getStackItem(0);
            OpcodeStack.Item target = stack.getStackItem(1);
            CaptureKind capture = getPotentialCapture(top, elementParam);
            if (capture != CaptureKind.NONE && (target.getRegisterNumber() == 0 || isNestedField(target.getXField()))) {
                bugAccumulator.accumulateBug(
                        new BugInstance(this, "EI_EXPOSE_" + (capture == CaptureKind.BUF ? "BUF2" : "REP2"),
                                capture == CaptureKind.REP ? NORMAL_PRIORITY : LOW_PRIORITY)
                                .addClassAndMethod(this)
                                .addReferencedField(this)
                                .add(LocalVariableAnnotation.getLocalVariableAnnotation(getMethod(),
                                        top.getRegisterNumber(),
                                        getPC(), getPC() - 1)), this);
            }
        }

        if (seen == Const.ARETURN) {
            OpcodeStack.Item item = stack.getStackItem(0);
            XField field = item.getXField();
            boolean isBuf = false;
            boolean isArrayClone = false;
            if (field == null) {
                field = elementField;
            }
            if (field == null) {
                field = arrayFieldClones.get(item);
                if (field != null) {
                    isArrayClone = true;
                }
            }
            if (field == null) {
                field = bufferFieldDuplicates.get(item);
                if (field != null) {
                    isBuf = true;
                }
            }
            if (field == null) {
                field = bufferFieldArrays.get(item);
                if (field != null) {
                    isBuf = true;
                }
            }
            if (field == null) {
                field = arrayFieldsWrappedToBuffers.get(item);
                if (field != null) {
                    isBuf = true;
                }
            }
            if (field == null
                    || !isFieldOf(field, getClassDescriptor())
                    || field.isPublic()
                    || AnalysisContext.currentXFactory().isEmptyArrayField(field)
                    || field.getName().contains("EMPTY")
                    || !MutableClasses.mutableSignature(TypeFrameModelingVisitor.getType(field).getSignature())) {
                return;
            }
            if (fieldValues.containsKey(field) && fieldValues.get(field).stream()
                    .noneMatch(it -> MutableClasses.mutableSignature(it.getSignature()))) {
                return;
            }

            bugAccumulator.accumulateBug(
                    new BugInstance(this, (staticMethod ? "MS" : "EI") + "_EXPOSE_" + (isBuf ? "BUF" : "REP"),
                            (isBuf || isArrayClone) ? LOW_PRIORITY : NORMAL_PRIORITY)
                            .addClassAndMethod(this)
                            .addField(field.getClassName(), field.getName(), field.getSignature(), field.isStatic()), this);

        }

        if (seen == Const.INVOKEINTERFACE || seen == Const.INVOKEVIRTUAL) {
            MethodDescriptor method = getMethodDescriptorOperand();
            OpcodeStack.Item item = stack.getStackItem(0);
            XField field = item.getXField();
            if (method == null) {
                return;
            }

            if ("clone".equals(method.getName()) && item.isArray()
                    && MutableClasses.mutableSignature(item.getSignature().substring(1))) {
                if (field != null && !field.isPublic() && isFieldOf(field, getClassDescriptor())) {
                    fieldUnderClone = field;
                } else if (item.isInitialParameter()) {
                    paramUnderClone = item;
                }
            }

            if (seen == Const.INVOKEVIRTUAL && "duplicate".equals(method.getName())
                    && DUPLICATE_METHODS_SIGNATURE_PATTERN.matcher(method.getSignature()).matches()
                    && BUFFER_CLASS_PATTERN.matcher(method.getClassDescriptor().getSignature()).matches()) {
                if (field != null && !field.isPublic() && isFieldOf(field, getClassDescriptor())) {
                    bufferFieldUnderDuplication = field;
                } else if (item.isInitialParameter()) {
                    bufferParamUnderDuplication = item;
                }
            }

            if (seen == Const.INVOKEVIRTUAL && "array".equals(method.getName())
                    && ARRAY_METHOD_SIGNATURE_PATTERN.matcher(method.getSignature()).matches()
                    && BUFFER_CLASS_PATTERN.matcher(method.getClassDescriptor().getSignature()).matches()) {
                if (field != null && !field.isPublic() && isFieldOf(field, getClassDescriptor())) {
                    bufferFieldUnderArrayAccess = field;
                } else if (item.isInitialParameter()) {
                    bufferParamUnderArrayAccess = item;
                }
            }

            if (seen == Const.INVOKEINTERFACE && "get".equals(method.getName())
                    && "(I)Ljava/lang/Object;".equals(method.getSignature())
                    && "java/util/List".equals(method.getSlashedClassName())
                    && stack.getStackDepth() > 1) {
                OpcodeStack.Item list = stack.getStackItem(1);
                listElementField = fieldsWrappedToLists.get(list);
                listElementParam = paramsWrappedToLists.get(list);
                if (listElementField != null || listElementParam != null) {
                    listElementPC = getNextPC();
                }
            }
        }

        if (seen == Const.INVOKESTATIC) {
            MethodDescriptor method = getMethodDescriptorOperand();
            if (method == null) {
                return;
            }
            if (isSingleElementListFactory(method)) {
                underWrapToList = true;
                OpcodeStack.Item arg = stack.getStackItem(0);
                XField fieldArg = arg.getXField();
                if (fieldArg != null && !fieldArg.isPublic() && isFieldOf(fieldArg, getClassDescriptor())) {
                    fieldUnderWrapToList = fieldArg;
                } else if (arg.isInitialParameter()) {
                    paramUnderWrapToList = arg;
                }
                return;
            }
            if (!"wrap".equals(method.getName())
                    || !WRAP_METHOD_SIGNATURE_PATTERN.matcher(method.getSignature()).matches()
                    || !BUFFER_CLASS_PATTERN.matcher(method.getClassDescriptor().getSignature()).matches()) {
                return;
            }
            OpcodeStack.Item arg = stack.getStackItem(0);
            XField fieldArg = arg.getXField();
            if (fieldArg != null && !fieldArg.isPublic() && isFieldOf(fieldArg, getClassDescriptor())) {
                fieldUnderWrapToBuffer = fieldArg;
            } else if (arg.isInitialParameter()) {
                paramUnderWrapToBuffer = arg;
            }
        }

        if (seen == Const.CHECKCAST) {
            if (listElementOnTop) {
                // List.get() returns Object, so the element is cast back before it is returned or stored
                listElementPC = getNextPC();
            }
            OpcodeStack.Item item = stack.getStackItem(0);
            XField field = arrayFieldClones.get(item);
            if (field != null) {
                fieldCloneUnderCast = field;
            }
            OpcodeStack.Item param = arrayParamClones.get(item);
            if (param != null) {
                paramCloneUnderCast = param;
            }
        }
    }

    private boolean overridesMethodFromPublicSupertype(Method method) {
        if (method.isStatic()) {
            return false;
        }
        XMethod xMethod = XFactory.createXMethod(getThisClass(), method);
        for (XMethod superMethod : Hierarchy2.findSuperMethods(xMethod)) {
            try {
                if (superMethod.getClassDescriptor().getXClass().isPublic()) {
                    return true;
                }
            } catch (CheckedAnalysisException e) {
                AnalysisContext.logError("Error checking visibility of " + superMethod.getClassDescriptor(), e);
            }
        }
        return false;
    }

    private boolean isNestedField(XField field) {
        if (field != null && getThisClass().isNested() && field.getName().startsWith("this$")) {
            try {
                List<JavaClass> hostClasses = NestedAccessUtil.getHostClasses(getThisClass());
                String fieldType = ClassName.fromFieldSignatureToDottedClassName(field.getSignature());
                return hostClasses.stream().anyMatch(t -> t.getClassName().equals(fieldType));
            } catch (ClassNotFoundException e) {
                AnalysisContext.logError("Error looking for class", e);
            }
        }
        return false;
    }

    @Override
    public void afterOpcode(int seen) {
        super.afterOpcode(seen);
        if (seen == Const.INVOKEINTERFACE || seen == Const.INVOKEVIRTUAL) {
            if (fieldUnderClone != null) {
                arrayFieldClones.put(stack.getStackItem(0), fieldUnderClone);
            }
            if (paramUnderClone != null) {
                arrayParamClones.put(stack.getStackItem(0), paramUnderClone);
            }
            if (seen == Const.INVOKEVIRTUAL) {
                if (bufferFieldUnderDuplication != null) {
                    bufferFieldDuplicates.put(stack.getStackItem(0), bufferFieldUnderDuplication);
                }
                if (bufferParamUnderDuplication != null) {
                    bufferParamDuplicates.put(stack.getStackItem(0), bufferParamUnderDuplication);
                }
                if (bufferFieldUnderArrayAccess != null) {
                    bufferFieldArrays.put(stack.getStackItem(0), bufferFieldUnderArrayAccess);
                }
                if (bufferParamUnderArrayAccess != null) {
                    bufferParamArrays.put(stack.getStackItem(0), bufferParamUnderArrayAccess);
                }
            }
        }

        if (seen == Const.INVOKESTATIC) {
            if (underWrapToList) {
                // Items are compared by value, so forget what an earlier list created by the same method contained
                OpcodeStack.Item list = stack.getStackItem(0);
                fieldsWrappedToLists.remove(list);
                paramsWrappedToLists.remove(list);
                if (fieldUnderWrapToList != null) {
                    fieldsWrappedToLists.put(list, fieldUnderWrapToList);
                } else if (paramUnderWrapToList != null) {
                    paramsWrappedToLists.put(list, paramUnderWrapToList);
                }
            }
            if (fieldUnderWrapToBuffer != null) {
                arrayFieldsWrappedToBuffers.put(stack.getStackItem(0), fieldUnderWrapToBuffer);
            }
            if (paramUnderWrapToBuffer != null) {
                arrayParamsWrappedToBuffers.put(stack.getStackItem(0), paramUnderWrapToBuffer);
            }
        }

        if (seen == Const.CHECKCAST && !stack.isTop()) {
            OpcodeStack.Item item = stack.getStackItem(0);
            if (fieldCloneUnderCast != null) {
                arrayFieldClones.put(item, fieldCloneUnderCast);
            }
            if (paramCloneUnderCast != null) {
                arrayParamClones.put(item, paramCloneUnderCast);
            }
        }
    }

    private boolean nonPublicFieldOperand() {
        XField xField = getXFieldOperand();
        return xField == null || !xField.isPublic();
    }

    private static boolean isSingleElementListFactory(MethodDescriptor method) {
        if (!"(Ljava/lang/Object;)Ljava/util/List;".equals(method.getSignature())) {
            return false;
        }
        String className = method.getSlashedClassName();
        return "java/util/Collections".equals(className) && "singletonList".equals(method.getName())
                || "java/util/List".equals(className) && "of".equals(method.getName());
    }

    /**
     * @param top the value which is stored into the field
     * @param elementParam the parameter which <code>top</code> is known to be, because it was wrapped to a single-element
     *        list and read back from it, or <code>null</code>
     */
    private CaptureKind getPotentialCapture(OpcodeStack.Item top, OpcodeStack.Item elementParam) {
        CaptureKind kind = CaptureKind.REP;
        if (elementParam != null) {
            top = elementParam;
        } else if (!top.isInitialParameter()) {
            OpcodeStack.Item newTop = arrayParamClones.get(top);
            if (newTop == null) {
                // array() returns the backing array, so it is an array (REP) result like clone(), not a buffer.
                newTop = bufferParamArrays.get(top);
            }
            if (newTop != null) {
                kind = CaptureKind.ARRAY_CLONE;
            } else {
                newTop = arrayParamsWrappedToBuffers.get(top);
                if (newTop == null) {
                    newTop = bufferParamDuplicates.get(top);
                    if (newTop == null) {
                        return CaptureKind.NONE;
                    }
                }
                kind = CaptureKind.BUF;
            }
            top = newTop;
        }

        if (!getMethod().isVarArgs()) {
            return kind;
        }
        // var-arg parameter
        return (top.getRegisterNumber() != parameterCount - 1) ? kind : CaptureKind.NONE;

    }

    private boolean isFieldOf(XField field, ClassDescriptor clazz) {
        do {
            ClassDescriptor clazz2 = clazz;
            do {
                if (field.getClassDescriptor().equals(clazz2)) {
                    return true;
                }
                try {
                    clazz2 = clazz2.getXClass().getSuperclassDescriptor();
                } catch (CheckedAnalysisException e) {
                    AnalysisContext.logError("Error checking for class " + clazz2, e);
                    return false;
                }
            } while (clazz2 != null);
            try {
                clazz = clazz.getXClass().getImmediateEnclosingClass();
                if (clazz != null && !clazz.getXClass().isPublic()) {
                    return false;
                }
            } catch (CheckedAnalysisException e) {
                AnalysisContext.logError("Error checking for class " + clazz, e);
                return false;
            }
        } while (clazz != null);
        return false;
    }
}
