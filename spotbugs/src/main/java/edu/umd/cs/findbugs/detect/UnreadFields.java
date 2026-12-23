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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import org.apache.bcel.Const;
import org.apache.bcel.Repository;
import org.apache.bcel.classfile.AnnotationEntry;
import org.apache.bcel.classfile.Attribute;
import org.apache.bcel.classfile.Code;
import org.apache.bcel.classfile.ConstantValue;
import org.apache.bcel.classfile.ElementValue;
import org.apache.bcel.classfile.Field;
import org.apache.bcel.classfile.JavaClass;
import org.apache.bcel.classfile.Method;
import org.apache.bcel.classfile.Signature;
import org.apache.bcel.generic.ObjectType;
import org.apache.bcel.generic.ReferenceType;
import org.apache.bcel.generic.Type;

import edu.umd.cs.findbugs.BugAccumulator;
import edu.umd.cs.findbugs.BugAnnotation;
import edu.umd.cs.findbugs.BugInstance;
import edu.umd.cs.findbugs.BugReporter;
import edu.umd.cs.findbugs.ClassAnnotation;
import edu.umd.cs.findbugs.DeepSubtypeAnalysis;
import edu.umd.cs.findbugs.FieldAnnotation;
import edu.umd.cs.findbugs.LocalVariableAnnotation;
import edu.umd.cs.findbugs.MethodAnnotation;
import edu.umd.cs.findbugs.OpcodeStack;
import edu.umd.cs.findbugs.OpcodeStack.Item;
import edu.umd.cs.findbugs.Priorities;
import edu.umd.cs.findbugs.ProgramPoint;
import edu.umd.cs.findbugs.SourceLineAnnotation;
import edu.umd.cs.findbugs.SystemProperties;
import edu.umd.cs.findbugs.ba.AccessibleEntity;
import edu.umd.cs.findbugs.ba.AnalysisContext;
import edu.umd.cs.findbugs.ba.DataflowAnalysisException;
import edu.umd.cs.findbugs.ba.Location;
import edu.umd.cs.findbugs.ba.XClass;
import edu.umd.cs.findbugs.ba.XFactory;
import edu.umd.cs.findbugs.ba.XField;
import edu.umd.cs.findbugs.ba.XMethod;
import edu.umd.cs.findbugs.ba.ch.Subtypes2;
import edu.umd.cs.findbugs.ba.generic.GenericObjectType;
import edu.umd.cs.findbugs.ba.generic.GenericUtilities;
import edu.umd.cs.findbugs.ba.npe.IsNullValue;
import edu.umd.cs.findbugs.ba.npe.IsNullValueDataflow;
import edu.umd.cs.findbugs.ba.npe.IsNullValueFrame;
import edu.umd.cs.findbugs.ba.vna.AvailableLoad;
import edu.umd.cs.findbugs.ba.vna.ValueNumber;
import edu.umd.cs.findbugs.ba.vna.ValueNumberDataflow;
import edu.umd.cs.findbugs.ba.vna.ValueNumberFrame;
import edu.umd.cs.findbugs.bcel.BCELUtil;
import edu.umd.cs.findbugs.bcel.OpcodeStackDetector;
import edu.umd.cs.findbugs.classfile.analysis.AnnotationValue;
import edu.umd.cs.findbugs.classfile.CheckedAnalysisException;
import edu.umd.cs.findbugs.classfile.ClassDescriptor;
import edu.umd.cs.findbugs.classfile.DescriptorFactory;
import edu.umd.cs.findbugs.classfile.FieldDescriptor;
import edu.umd.cs.findbugs.classfile.Global;
import edu.umd.cs.findbugs.detect.ReflectiveAccessTracker.AccessType;
import edu.umd.cs.findbugs.detect.ReflectiveInvocation.Kind;
import edu.umd.cs.findbugs.internalAnnotations.DottedClassName;
import edu.umd.cs.findbugs.util.MultiMap;
import edu.umd.cs.findbugs.util.NestedAccessUtil;
import edu.umd.cs.findbugs.util.Bag;
import edu.umd.cs.findbugs.util.ClassName;
import edu.umd.cs.findbugs.util.Util;
import edu.umd.cs.findbugs.util.Values;
import edu.umd.cs.findbugs.visitclass.PreorderVisitor;

import org.jspecify.annotations.Nullable;

public class UnreadFields extends OpcodeStackDetector {
    private static final boolean DEBUG = SystemProperties.getBoolean("unreadfields.debug");

    private static final List<String> INITIALIZER_ANNOTATIONS = List.of(
            "Ljakarta/annotation/PostConstruct;",
            "Ljavax/annotation/PostConstruct;",
            "Lorg/testng/annotations/BeforeClass;",
            "Lorg/junit/jupiter/api/BeforeAll;",
            "Lorg/junit/jupiter/api/BeforeEach;",
            "Lorg/junit/Before;",
            "Lorg/junit/BeforeClass;");

    /**
     * A list of annotations for fields that might be read by frameworks, even though they are private
     */
    private static final List<ClassDescriptor> READ_BY_FRAMEWORK_ANNOTATIONS = List.of(
            DescriptorFactory.createClassDescriptor("com/google/gson/annotations/SerializedName"),
            DescriptorFactory.createClassDescriptor("javax/xml/bind/annotation/XmlElement"),
            DescriptorFactory.createClassDescriptor("javax/xml/bind/annotation/XmlAttribute"),
            DescriptorFactory.createClassDescriptor("javax/xml/bind/annotation/XmlValue"),
            DescriptorFactory.createClassDescriptor("jakarta/xml/bind/annotation/XmlElement"),
            DescriptorFactory.createClassDescriptor("jakarta/xml/bind/annotation/XmlAttribute"),
            DescriptorFactory.createClassDescriptor("jakarta/xml/bind/annotation/XmlValue"),
            DescriptorFactory.createClassDescriptor("org/junit/jupiter/api/extension/RegisterExtension"));

    boolean hasNativeMethods;

    /** Lazily computed per class, see {@link #isWrittenBeforeLambdaCreation(XField, Item)}. */
    private @Nullable FieldsWrittenBeforeLambda fieldsWrittenBeforeLambda;

    /** Set when {@link #fieldsWrittenBeforeLambda} could not be computed for the current class; not retried. */
    private boolean fieldsWrittenBeforeLambdaFailed;

    /** Locations of the current method indexed by pc, built on demand by {@link #getTopValueAtPC}; reset per method. */
    private @Nullable Map<Integer, List<Location>> locationsByPC;

    boolean isSerializable;

    boolean sawSelfCallInConstructor;

    private final BugReporter bugReporter;

    private final BugAccumulator bugAccumulator;

    boolean publicOrProtectedConstructor;

    private final Map<String, List<BugAnnotation>> anonymousClassAnnotation = new HashMap<>();

    private final ClassDescriptor junitNestedAnnotation = DescriptorFactory.createClassDescriptor("org/junit/jupiter/api/Nested");

    static final int DO_NOT_CONSIDER = Const.ACC_PUBLIC | Const.ACC_PROTECTED;

    final ClassDescriptor externalizable = DescriptorFactory.createClassDescriptor(java.io.Externalizable.class);

    final ClassDescriptor serializable = DescriptorFactory.createClassDescriptor(java.io.Serializable.class);

    final ClassDescriptor remote = DescriptorFactory.createClassDescriptor(java.rmi.Remote.class);

    public UnreadFields(BugReporter bugReporter) {
        this.bugReporter = bugReporter;
        this.bugAccumulator = new BugAccumulator(bugReporter);
        AnalysisContext context = AnalysisContext.currentAnalysisContext();
        data.reflectiveFields.add(XFactory.createXField("java.lang.System", "in", "Ljava/io/InputStream;", true));
        data.reflectiveFields.add(XFactory.createXField("java.lang.System", "out", "Ljava/io/PrintStream;", true));
        data.reflectiveFields.add(XFactory.createXField("java.lang.System", "err", "Ljava/io/PrintStream;", true));
        data = context.getUnreadFieldsData();
        context.setUnreadFields(this);
    }

    @Override
    public void visit(JavaClass obj) {
        data.calledFromConstructors.clear();
        fieldsWrittenBeforeLambda = null;
        fieldsWrittenBeforeLambdaFailed = false;
        hasNativeMethods = false;
        sawSelfCallInConstructor = false;
        publicOrProtectedConstructor = false;
        isSerializable = false;
        if (obj.isAbstract()) {
            data.abstractClasses.add(getDottedClassName());
        } else {
            String superClass = obj.getSuperclassName();
            if (superClass != null) {
                data.hasNonAbstractSubClass.add(superClass);
            }
        }
        data.classesScanned.add(getDottedClassName());
        recordNestMates(obj);
        boolean superClassIsObject = Values.DOTTED_JAVA_LANG_OBJECT.equals(obj.getSuperclassName());
        if (getSuperclassName().indexOf('$') >= 0 || getSuperclassName().indexOf('+') >= 0
                || withinAnonymousClass.matcher(getDottedClassName()).find()) {
            // System.out.println("hicfsc: " + betterClassName);
            data.innerClassCannotBeStatic.add(getDottedClassName());
            // System.out.println("hicfsc: " + betterSuperclassName);
            data.innerClassCannotBeStatic.add(getDottedSuperclassName());
        }
        if (getXClass().getAnnotation(junitNestedAnnotation) != null) {
            // This class is a JUnit nested test, it can't be static
            data.innerClassCannotBeStatic.add(getDottedClassName());
        }
        // Does this class directly implement Serializable?
        String[] interface_names = obj.getInterfaceNames();
        for (String interface_name : interface_names) {
            if ("java.io.Externalizable".equals(interface_name)) {
                isSerializable = true;
            } else if ("java.io.Serializable".equals(interface_name)) {
                isSerializable = true;
                break;
            }
        }

        // Does this class indirectly implement Serializable?
        if ((!superClassIsObject || interface_names.length > 0) && !isSerializable) {
            try {
                Subtypes2 subtypes2 = AnalysisContext.currentAnalysisContext().getSubtypes2();
                ClassDescriptor desc = DescriptorFactory.createClassDescriptor(obj);
                if (subtypes2.getSubtypes(serializable).contains(desc) || subtypes2.getSubtypes(externalizable).contains(desc)
                        || subtypes2.getSubtypes(remote).contains(desc)) {
                    isSerializable = true;
                }
            } catch (ClassNotFoundException e) {
                bugReporter.reportMissingClass(e);
            }
        }

        // System.out.println(getDottedClassName() + " is serializable: " +
        // isSerializable);
        super.visit(obj);
    }

    /** Records the nestmates of {@code obj}, used by {@link #isStableField(XField)}. */
    private void recordNestMates(JavaClass obj) {
        if (!NestedAccessUtil.hasNest(obj)) {
            return;
        }
        try {
            Set<String> mates = new HashSet<>();
            for (String name : NestedAccessUtil.getNestMateClassNames(obj, AnalysisContext.currentAnalysisContext())) {
                mates.add(ClassName.toDottedClassName(name));
            }
            data.nestMates.put(getDottedClassName(), mates);
        } catch (ClassNotFoundException e) {
            data.classesWithUnknownNestMates.add(getDottedClassName());
        }
    }

    public static boolean classHasParameter(JavaClass obj) {
        for (Attribute a : obj.getAttributes()) {
            if (a instanceof Signature) {
                String sig = ((Signature) a).getSignature();
                return sig.charAt(0) == '<';
            }
        }
        return false;
    }

    @Override
    public void visitAfter(JavaClass obj) {
        if (hasNativeMethods) {
            data.fieldsOfSerializableOrNativeClassed.addAll(data.myFields);
            data.fieldsOfNativeClasses.addAll(data.myFields);
        }
        if (isSerializable && !obj.isEnum()) {
            // Enums are serializable, but only their name is serialized, not instance fields.
            data.fieldsOfSerializableOrNativeClassed.addAll(data.myFields);
        }
        if (sawSelfCallInConstructor) {
            data.myFields.removeAll(data.writtenInConstructorFields);
            data.writtenInInitializationFields.addAll(data.myFields);
        }
        data.myFields.clear();
        data.allMyFields.clear();
        data.calledFromConstructors.clear();
        fieldsWrittenBeforeLambda = null;
        fieldsWrittenBeforeLambdaFailed = false;
    }

    @Override
    public void visit(Field obj) {
        super.visit(obj);
        XField f = XFactory.createXField(this);
        data.allMyFields.add(f);
        String signature = obj.getSignature();
        if (!"serialVersionUID".equals(getFieldName())) {

            data.myFields.add(f);
            if ("_jspx_dependants".equals(obj.getName())) {
                data.containerFields.add(f);
            }
        }
        if (isSeleniumWebElement(signature)) {
            data.containerFields.add(f);
        }
    }

    public static boolean isSeleniumWebElement(String signature) {
        return "Lorg/openqa/selenium/RenderedWebElement;".equals(signature)
                || "Lorg/openqa/selenium/WebElement;".equals(signature);
    }

    @Override
    public void visitAnnotation(String annotationClass, Map<String, ElementValue> map, boolean runtimeVisible) {
        if (!visitingField()) {
            return;
        }
        if (isInjectionAttribute(annotationClass)) {
            data.containerFields.add(XFactory.createXField(this));
        }
        if (!annotationClass.startsWith("edu.umd.cs.findbugs")
                && !annotationClass.startsWith("javax.lang")
                && !NoteSuppressedWarnings.isSuppressWarnings(annotationClass)) {
            data.unknownAnnotation.add(XFactory.createXField(this), annotationClass);
        }

    }

    public static boolean isInjectionAttribute(@DottedClassName String annotationClass) {
        if (annotationClass.startsWith("javax.annotation.")
                || annotationClass.startsWith("jakarta.annotation.")
                || annotationClass.startsWith("javax.ejb")
                || annotationClass.startsWith("jakarta.ejb")
                || "org.apache.tapestry5.annotations.Persist".equals(annotationClass)
                || "org.jboss.seam.annotations.In".equals(annotationClass)
                || annotationClass.startsWith("javax.persistence")
                || annotationClass.startsWith("jakarta.persistence")
                || annotationClass.endsWith("SpringBean")
                || "com.google.inject.Inject".equals(annotationClass)
                || annotationClass.startsWith("com.google.") && annotationClass.endsWith(".Bind")
                        && annotationClass.hashCode() == -243168318
                || annotationClass.startsWith("org.nuxeo.common.xmap.annotation")
                || annotationClass.startsWith("com.google.gwt.uibinder.client")
                || annotationClass.startsWith("org.springframework.beans.factory.annotation")
                || "javax.ws.rs.core.Context".equals(annotationClass)
                || "jakarta.ws.rs.core.Context".equals(annotationClass)
                || "javafx.fxml.FXML".equals(annotationClass)) {
            return true;
        }
        int lastDot = annotationClass.lastIndexOf('.');
        String lastPart = annotationClass.substring(lastDot + 1);
        return lastPart.startsWith("Inject");
    }

    @Override
    public void visit(ConstantValue obj) {
        // ConstantValue is an attribute of a field, so the instance variables
        // set during visitation of the Field are still valid here
        XField f = XFactory.createXField(this);
        data.constantFields.add(f);
        data.writtenFields.add(f);
    }

    int count_aload_1;

    private int previousOpcode;

    private int previousPreviousOpcode;

    private final ReflectiveAccessTracker reflectiveAccessTracker = new ReflectiveAccessTracker();

    /** A reflective accessor under construction. */
    private ReflectiveFieldAccessor inFlightRFAccessor;

    @Override
    public void visit(Code obj) {
        inFlightRFAccessor = null;
        count_aload_1 = 0;
        previousOpcode = -1;
        previousPreviousOpcode = -1;
        data.nullTested.clear();
        seenInvokeStatic = false;
        seenMonitorEnter = getMethod().isSynchronized();
        data.staticFieldsReadInThisMethod.clear();
        super.visit(obj);
        if (Const.CONSTRUCTOR_NAME.equals(getMethodName()) && count_aload_1 > 1
                && (getClassName().indexOf('$') >= 0 || getClassName().indexOf('+') >= 0)) {
            data.needsOuterObjectInConstructor.add(getDottedClassName());
            // System.out.println(betterClassName +
            // " needs outer object in constructor");
        }
        bugAccumulator.reportAccumulatedBugs();
    }

    @Override
    public void visit(Method obj) {
        if (DEBUG) {
            System.out.println("Checking " + getClassName() + "." + obj.getName());
        }
        if (Const.CONSTRUCTOR_NAME.equals(getMethodName()) && (obj.isPublic() || obj.isProtected())) {
            publicOrProtectedConstructor = true;
        }
        inFlightRFAccessor = null;
        pendingGetField = null;
        locationsByPC = null;
        saState = 0;
        super.visit(obj);
        int flags = obj.getAccessFlags();
        if ((flags & Const.ACC_NATIVE) != 0) {
            hasNativeMethods = true;
        }
    }

    boolean seenInvokeStatic;

    boolean seenMonitorEnter;

    XField pendingGetField;

    UnreadFieldsData data = new UnreadFieldsData();
    int saState;

    @Override
    public void sawOpcode(int seen) {
        if (DEBUG) {
            System.out.println(getPC() + ": " + Const.getOpcodeName(seen) + " " + saState);
        }
        if (seen == Const.MONITORENTER) {
            seenMonitorEnter = true;
        }
        switch (saState) {
        case 0:
            if (seen == Const.ALOAD_0) {
                saState = 1;
            }
            break;
        case 1:
            if (seen == Const.ALOAD_0) {
                saState = 2;
            } else {
                saState = 0;
            }
            break;
        case 2:
            if (seen == Const.GETFIELD) {
                saState = 3;
            } else {
                saState = 0;
            }
            break;
        case 3:
            if (seen == Const.PUTFIELD) {
                saState = 4;
            } else {
                saState = 0;
            }
            break;
        default:
            break;
        }
        boolean selfAssignment = false;
        if (pendingGetField != null) {
            if (seen != Const.PUTFIELD && seen != Const.PUTSTATIC) {
                data.readFields.add(pendingGetField);
            } else if (XFactory.createReferencedXField(this).equals(pendingGetField) && (saState == 4 || seen == Const.PUTSTATIC)) {
                selfAssignment = true;
            } else {
                data.readFields.add(pendingGetField);
            }
            pendingGetField = null;
        }
        if (saState == 4) {
            saState = 0;
        }

        // Check whether this static field assignment occurs immediately after the instantiation of a reflective accessor.
        // If so, register this accessor with the Tracker so that all accesses performed through it can be monitored.
        // Only accessors kept in a static field are tracked; handles stored into an instance field or held in a local
        // variable are out of scope.
        if (seen == Const.PUTSTATIC && inFlightRFAccessor != null
                && inFlightRFAccessor.expectedAssignmentPC() == getPC()) {
            inFlightRFAccessor.setAccessorField(XFactory.createReferencedXField(this));
            reflectiveAccessTracker.newAccessorDeclared(inFlightRFAccessor);
            inFlightRFAccessor = null;
        }

        recordWritingAccessorCreation(seen);

        // ---- Mark instantiations of new reflective accessors ----

        if (seen == Const.INVOKESTATIC && "java/util/concurrent/atomic/AtomicReferenceFieldUpdater".equals(getClassConstantOperand())
                && "newUpdater".equals(getNameConstantOperand())) {
            String fieldName = (String) stack.getStackItem(0).getConstant();
            String fieldSignature = (String) stack.getStackItem(1).getConstant();
            String fieldClass = (String) stack.getStackItem(2).getConstant();
            if (fieldName != null && fieldSignature != null && fieldClass != null) {
                XField f = XFactory.createXField(ClassName.toDottedClassName(fieldClass), fieldName, ClassName.toSignature(fieldSignature), false);
                inFlightRFAccessor = new ReflectiveFieldAccessor(f, AccessType.BOTH,
                        SourceLineAnnotation.fromVisitedInstruction(this), getNextPC());
            }
        }
        if (seen == Const.INVOKESTATIC && "java/util/concurrent/atomic/AtomicIntegerFieldUpdater".equals(getClassConstantOperand())
                && "newUpdater".equals(getNameConstantOperand())) {
            String fieldName = (String) stack.getStackItem(0).getConstant();
            String fieldClass = (String) stack.getStackItem(1).getConstant();
            if (fieldName != null && fieldClass != null) {
                XField f = XFactory.createXField(ClassName.toDottedClassName(fieldClass), fieldName, "I", false);
                inFlightRFAccessor = new ReflectiveFieldAccessor(f, AccessType.BOTH,
                        SourceLineAnnotation.fromVisitedInstruction(this), getNextPC());
            }

        }
        if (seen == Const.INVOKESTATIC && "java/util/concurrent/atomic/AtomicLongFieldUpdater".equals(getClassConstantOperand())
                && "newUpdater".equals(getNameConstantOperand())) {
            String fieldName = (String) stack.getStackItem(0).getConstant();
            String fieldClass = (String) stack.getStackItem(1).getConstant();
            if (fieldName != null && fieldClass != null) {
                XField f = XFactory.createXField(ClassName.toDottedClassName(fieldClass), fieldName, "J", false);
                inFlightRFAccessor = new ReflectiveFieldAccessor(f, AccessType.BOTH,
                        SourceLineAnnotation.fromVisitedInstruction(this), getNextPC());
            }
        }

        if (seen == Const.INVOKEVIRTUAL && "java/lang/invoke/MethodHandles$Lookup".equals(getClassConstantOperand())) {
            String methodName = getNameConstantOperand();
            AccessType accessType = lookupAccessType(methodName, getSigConstantOperand());
            if (accessType != null) {
                boolean isStatic = methodName.startsWith("findStatic");
                String fieldSignature = resolveFieldSignature(stack.getStackItem(0));
                String fieldName = (String) stack.getStackItem(1).getConstant();
                String fieldClass = (String) stack.getStackItem(2).getConstant();
                if (fieldName != null && fieldSignature != null && fieldClass != null) {
                    XField f = XFactory.createXField(ClassName.toDottedClassName(fieldClass), fieldName, fieldSignature, isStatic);
                    inFlightRFAccessor = new ReflectiveFieldAccessor(f, accessType,
                            SourceLineAnnotation.fromVisitedInstruction(this), getNextPC());
                }
            }
        }

        // ---- Register invocations of reflective accessors ----

        if (seen == Const.INVOKEVIRTUAL
                && ("java/util/concurrent/atomic/AtomicReferenceFieldUpdater".equals(getClassConstantOperand())
                        || "java/util/concurrent/atomic/AtomicLongFieldUpdater".equals(getClassConstantOperand())
                        || "java/util/concurrent/atomic/AtomicIntegerFieldUpdater".equals(getClassConstantOperand()))) {
            registerReflectiveInvocation(Kind.ATOMIC_UPDATER);
        }

        if (seen == Const.INVOKEVIRTUAL && "java/lang/invoke/MethodHandle".equals(getClassConstantOperand())) {
            registerReflectiveInvocation(Kind.METHOD_HANDLE);
        }

        if (seen == Const.INVOKEVIRTUAL && "java/lang/invoke/VarHandle".equals(getClassConstantOperand())) {
            registerReflectiveInvocation(Kind.VAR_HANDLE);
        }

        if (seen == Const.GETSTATIC) {
            XField f = XFactory.createReferencedXField(this);
            data.staticFieldsReadInThisMethod.add(f);
        } else if (seen == Const.INVOKESTATIC) {
            seenInvokeStatic = true;
        } else if (seen == Const.PUTSTATIC && !getMethod().isStatic()) {
            XField f = XFactory.createReferencedXField(this);
            OpcodeStack.Item valuePut = getStack().getStackItem(0);

            checkWriteToStaticFromInstanceMethod: if (f.getName().indexOf("class$") != 0) {
                int priority = LOW_PRIORITY;
                if (f.isReferenceType()) {
                    try {
                        ValueNumberDataflow vnaDataflow = getClassContext().getValueNumberDataflow(getMethod());
                        IsNullValueDataflow invDataflow = getClassContext().getIsNullValueDataflow(getMethod());
                        ValueNumberFrame vFrame = vnaDataflow.getAnalysis().getFactAtPC(vnaDataflow.getCFG(), getPC());
                        IsNullValueFrame iFrame = invDataflow.getAnalysis().getFactAtPC(invDataflow.getCFG(), getPC());
                        AvailableLoad l = new AvailableLoad(f);
                        ValueNumber[] availableLoads = vFrame.getAvailableLoad(l);
                        if (availableLoads != null && iFrame.isTrackValueNumbers()) {
                            for (ValueNumber v : availableLoads) {
                                IsNullValue knownValue = iFrame.getKnownValue(v);
                                if (knownValue == null) {
                                    continue;
                                }
                                if (knownValue.isDefinitelyNotNull()) {
                                    if (valuePut.isNull()) {
                                        priority++;
                                    } else {
                                        priority--;
                                    }
                                    break;
                                } else if (knownValue.isDefinitelyNull()) {
                                    break checkWriteToStaticFromInstanceMethod;
                                }
                            }
                        }

                    } catch (CheckedAnalysisException e) {
                        AnalysisContext.logError("foo", e);
                    }
                }

                if (!publicOrProtectedConstructor) {
                    priority--;
                }
                if (seenMonitorEnter) {
                    priority++;
                }
                if (!seenInvokeStatic && data.staticFieldsReadInThisMethod.isEmpty()) {
                    priority--;
                }
                if (getThisClass().isPublic() && getMethod().isPublic()) {
                    priority--;
                }
                if (getThisClass().isPrivate() || getMethod().isPrivate()) {
                    priority++;
                }
                if (getClassName().indexOf('$') != -1 || BCELUtil.isSynthetic(getMethod()) || f.isSynthetic()
                        || f.getName().indexOf('$') >= 0) {
                    priority++;
                }

                // Decrease priority for boolean fields used to control
                // debug/test settings
                if (f.getName().indexOf("DEBUG") >= 0 || f.getName().indexOf("VERBOSE") >= 0 && "Z".equals(f.getSignature())) {
                    priority++;
                    priority++;
                }
                // Eclipse bundles which implements start/stop *very* often
                // assigns static instances there
                if (("start".equals(getMethodName()) || "stop".equals(getMethodName()))
                        && "(Lorg/osgi/framework/BundleContext;)V".equals(getMethodSig())) {
                    try {
                        JavaClass bundleClass = Repository.lookupClass("org.osgi.framework.BundleActivator");
                        if (getThisClass().instanceOf(bundleClass)) {
                            priority++;
                        }
                        if (f.isReferenceType()) {
                            FieldDescriptor fieldInfo = f.getFieldDescriptor();
                            String dottedClass = DeepSubtypeAnalysis.getComponentClass(fieldInfo.getSignature());
                            JavaClass fieldClass = Repository.lookupClass(dottedClass);
                            if (fieldClass != null && fieldClass.instanceOf(bundleClass)) {
                                // the code "plugin = this;" unfortunately
                                // exists in the
                                // template for new Eclipse plugin classes, so
                                // nearly every one
                                // plugin has this pattern => decrease to very
                                // low prio
                                priority = Priorities.IGNORE_PRIORITY;
                            }
                        }
                    } catch (ClassNotFoundException e) {
                        bugReporter.reportMissingClass(e);
                    }
                }
                bugAccumulator.accumulateBug(new BugInstance(this, "ST_WRITE_TO_STATIC_FROM_INSTANCE_METHOD", priority)
                        .addClassAndMethod(this).addField(f), this);

            }
        }

        // Store annotation for the anonymous class creation
        if (seen == Const.INVOKESPECIAL && getMethodDescriptorOperand().getName().equals(Const.CONSTRUCTOR_NAME) && ClassName.isAnonymous(
                getClassConstantOperand())) {
            List<BugAnnotation> annotation = new ArrayList<>();
            annotation.add(ClassAnnotation.fromClassDescriptor(getClassDescriptor()));
            annotation.add(MethodAnnotation.fromVisitedMethod(this));
            annotation.add(SourceLineAnnotation.fromVisitedInstruction(this));
            anonymousClassAnnotation.put(getClassDescriptorOperand().getDottedClassName(), annotation);
        }

        if (seen == Const.PUTFIELD || seen == Const.ASTORE || seen == Const.ASTORE_0 || seen == Const.ASTORE_1 || seen == Const.ASTORE_2
                || seen == Const.ASTORE_3) {
            Item item = stack.getStackItem(0);
            XMethod xMethod = item.getReturnValueOf();
            if (xMethod != null && xMethod.getName().equals(Const.CONSTRUCTOR_NAME) && ClassName.isAnonymous(xMethod.getClassName())) {
                List<BugAnnotation> annotations = anonymousClassAnnotation.get(xMethod.getClassName());
                if (annotations == null) {
                    annotations = new ArrayList<>();
                }
                if (seen == Const.PUTFIELD) {
                    annotations.add(FieldAnnotation.fromReferencedField(this));
                } else {
                    annotations.add(LocalVariableAnnotation.getLocalVariableAnnotation(getMethod(), getRegisterOperand(), getPC(), getNextPC()));
                }
                anonymousClassAnnotation.put(xMethod.getClassName(), annotations);
            }
        }

        if (seen == Const.INVOKEVIRTUAL || seen == Const.INVOKEINTERFACE || seen == Const.INVOKESPECIAL || seen == Const.INVOKESTATIC) {

            String sig = getSigConstantOperand();
            String invokedClassName = getClassConstantOperand();
            if (invokedClassName.equals(getClassName())
                    && (Const.CONSTRUCTOR_NAME.equals(getMethodName()) || Const.STATIC_INITIALIZER_NAME.equals(getMethodName()))) {

                data.calledFromConstructors.add(getNameConstantOperand() + ":" + sig);
            }
            int pos = PreorderVisitor.getNumberArguments(sig);
            if (stack.getStackDepth() > pos) {
                OpcodeStack.Item item = stack.getStackItem(pos);
                boolean superCall = seen == Const.INVOKESPECIAL && !invokedClassName.equals(getClassName());

                if (DEBUG) {
                    System.out.println("In " + getFullyQualifiedMethodName() + " saw call on " + item);
                }

                boolean selfCall = item.getRegisterNumber() == 0 && !superCall;
                if (selfCall && Const.CONSTRUCTOR_NAME.equals(getMethodName())) {
                    sawSelfCallInConstructor = true;
                    if (DEBUG) {
                        System.out.println("Saw self call in " + getFullyQualifiedMethodName() + " to " + invokedClassName + "."
                                + getNameConstantOperand());
                    }
                }
            }
        }

        if ((seen == Const.IFNULL || seen == Const.IFNONNULL) && stack.getStackDepth() > 0) {
            OpcodeStack.Item item = stack.getStackItem(0);
            XField f = item.getXField();
            if (f != null) {
                data.nullTested.add(f);
                if (DEBUG) {
                    System.out.println(f + " null checked in " + getFullyQualifiedMethodName());
                }
            }
        }

        if ((seen == Const.IF_ACMPEQ || seen == Const.IF_ACMPNE) && stack.getStackDepth() >= 2) {
            OpcodeStack.Item item0 = stack.getStackItem(0);
            OpcodeStack.Item item1 = stack.getStackItem(1);
            XField field1 = item1.getXField();
            if (item0.isNull() && field1 != null) {
                data.nullTested.add(field1);
            } else {
                XField field0 = item0.getXField();
                if (item1.isNull() && field0 != null) {
                    data.nullTested.add(field0);
                }
            }
        }

        computePlacesAssumedNonnull: if (seen == Const.GETFIELD || seen == Const.INVOKEVIRTUAL || seen == Const.INVOKEINTERFACE
                || seen == Const.INVOKESPECIAL || seen == Const.PUTFIELD || seen == Const.IALOAD || seen == Const.AALOAD || seen == Const.BALOAD
                || seen == Const.CALOAD || seen == Const.SALOAD || seen == Const.IASTORE || seen == Const.AASTORE || seen == Const.BASTORE
                || seen == Const.CASTORE
                || seen == Const.SASTORE || seen == Const.ARRAYLENGTH) {
            int pos = 0;
            switch (seen) {
            case Const.ARRAYLENGTH:
            case Const.GETFIELD:
                pos = 0;
                break;
            case Const.INVOKEVIRTUAL:
            case Const.INVOKEINTERFACE:
            case Const.INVOKESPECIAL:
                String sig = getSigConstantOperand();
                pos = PreorderVisitor.getNumberArguments(sig);
                break;
            case Const.PUTFIELD:
            case Const.IALOAD:
            case Const.AALOAD:
            case Const.BALOAD:
            case Const.CALOAD:
            case Const.SALOAD:
                pos = 1;
                break;
            case Const.IASTORE:
            case Const.AASTORE:
            case Const.BASTORE:
            case Const.CASTORE:
            case Const.SASTORE:
                pos = 2;
                break;
            default:
                throw new RuntimeException("Impossible");
            }
            if (stack.getStackDepth() >= pos) {
                OpcodeStack.Item item = stack.getStackItem(pos);
                XField f = item.getXField();
                if (f != null
                        && !f.isStatic()
                        && !data.nullTested.contains(f)
                        && !((data.writtenInConstructorFields.contains(f) || data.writtenInInitializationFields.contains(f))
                                && data.writtenNonNullFields
                                        .contains(f))) {
                    try {
                        IsNullValueDataflow invDataflow = getClassContext().getIsNullValueDataflow(getMethod());
                        IsNullValueFrame iFrame = invDataflow.getAnalysis().getFactBeforeExceptionCheck(invDataflow.getCFG(),
                                getPC());
                        if (!iFrame.isValid() || iFrame.getStackValue(pos).isDefinitelyNotNull()) {
                            break computePlacesAssumedNonnull;
                        }

                    } catch (CheckedAnalysisException e) {
                        AnalysisContext.logError("INV dataflow error when analyzing " + getMethodDescriptor(), e);
                    }
                    if (DEBUG) {
                        System.out.println("RRR: " + f + " " + data.nullTested.contains(f) + " "
                                + data.writtenInConstructorFields.contains(f) + " " + data.writtenNonNullFields.contains(f));
                    }

                    // Condition (a) for a read in a lambda body; report() moves the point back unless the field is stable
                    Map<XField, Set<ProgramPoint>> places = isWrittenBeforeLambdaCreation(f, item)
                            ? data.lambdaReadsPendingStability
                            : data.assumedNonNull;
                    addProgramPoint(places, f, new ProgramPoint(this));
                    if (DEBUG) {
                        System.out.println(f + " assumed non-null in " + getFullyQualifiedMethodName());
                    }
                }
            }
        }

        if (seen == Const.ALOAD_1) {
            count_aload_1++;
        } else if (seen == Const.GETFIELD || seen == Const.GETSTATIC) {
            XField f = XFactory.createReferencedXField(this);
            pendingGetField = f;
            if ("readResolve".equals(getMethodName()) && seen == Const.GETFIELD) {
                data.writtenFields.add(f);
                data.writtenNonNullFields.add(f);
            }
            if (DEBUG) {
                System.out.println("get: " + f);
            }
            if (!data.fieldAccess.containsKey(f)) {
                data.fieldAccess.put(f, SourceLineAnnotation.fromVisitedInstruction(this));
            }
        } else if ((seen == Const.PUTFIELD || seen == Const.PUTSTATIC) && !selfAssignment) {
            XField f = XFactory.createReferencedXField(this);
            OpcodeStack.Item item = null;
            if (stack.getStackDepth() > 0) {
                item = stack.getStackItem(0);
                if (!item.isNull()) {
                    data.nullTested.add(f);
                }
            }
            data.writtenFields.add(f);
            if (seen == Const.PUTFIELD && f.isReferenceType() && !isNeverStable(f) && isPossiblyNullWrite(item)) {
                data.possiblyNullWrittenFields.add(f);
            }

            boolean definitelyNullValue = item != null && item.isNull();
            boolean writingNull = previousOpcode == Const.ACONST_NULL
                    || (previousOpcode == Const.CHECKCAST && previousPreviousOpcode == Const.ACONST_NULL && definitelyNullValue);
            boolean writingNonNull = !writingNull || previousPreviousOpcode == Const.GOTO;
            if (writingNonNull) {
                data.writtenNonNullFields.add(f);
                if (DEBUG) {
                    System.out.println("put nn: " + f);
                }
            } else if (DEBUG) {
                System.out.println("put: " + f);
            }
            if (writingNonNull && data.readFields.contains(f)) {
                data.fieldAccess.remove(f);
            } else if (!data.fieldAccess.containsKey(f)) {
                data.fieldAccess.put(f, SourceLineAnnotation.fromVisitedInstruction(this));
            }

            boolean isConstructor = Const.CONSTRUCTOR_NAME.equals(getMethodName()) || Const.STATIC_INITIALIZER_NAME.equals(getMethodName());
            if (getMethod().isStatic() == f.isStatic()
                    && (isConstructor || data.calledFromConstructors.contains(getMethodName() + ":" + getMethodSig())
                            || isInitializerMethod()
                            || getMethod().isPrivate())) {

                if (isConstructor) {
                    data.writtenInConstructorFields.add(f);
                    if ("Ljava/lang/ThreadLocal;".equals(f.getSignature()) && item != null && item.isNewlyAllocated()) {
                        data.threadLocalAssignedInConstructor.put(f, new ProgramPoint(this));
                    }
                } else {
                    data.writtenInInitializationFields.add(f);
                }
                if (writingNonNull) {
                    data.assumedNonNull.remove(f);
                    data.lambdaReadsPendingStability.remove(f);
                }
            } else {
                data.writtenOutsideOfInitializationFields.add(f);
            }

        }
        previousPreviousOpcode = previousOpcode;
        previousOpcode = seen;
    }

    /**
     * Records the field written by an accessor created by the current instruction, if any. Unlike
     * {@link ReflectiveAccessTracker}, which only follows accessors stored in static fields, this does not depend on
     * where the accessor is stored: it is used by {@link #isStableField(XField)}, which must see every possible write.
     * <p>
     * A {@link java.lang.reflect.Field} is recorded where it is obtained ({@code Class.getDeclaredField},
     * {@code getField}, {@code getDeclaredFields}, {@code getFields}), not where it is used: at {@code Field.set*},
     * {@code Lookup.unreflectSetter} or {@code Lookup.unreflectVarHandle} only the {@code Field} is on the stack, without
     * its class and name. These calls need no handling of their own, since every {@code Field} they use comes from one of
     * the methods above.
     */
    private void recordWritingAccessorCreation(int seen) {
        int classIndex;
        int nameIndex; // -1 when the field name is not an argument
        if (seen == Const.INVOKEVIRTUAL && "java/lang/Class".equals(getClassConstantOperand())
                && ("getDeclaredField".equals(getNameConstantOperand()) || "getField".equals(getNameConstantOperand()))) {
            // clazz.getDeclaredField(String name)
            classIndex = 1;
            nameIndex = 0;
        } else if (seen == Const.INVOKEVIRTUAL && "java/lang/Class".equals(getClassConstantOperand())
                && ("getDeclaredFields".equals(getNameConstantOperand()) || "getFields".equals(getNameConstantOperand()))) {
            // clazz.getDeclaredFields(): any field of the class may be written
            classIndex = 0;
            nameIndex = -1;
        } else if (seen == Const.INVOKESTATIC && "newUpdater".equals(getNameConstantOperand())
                && ("java/util/concurrent/atomic/AtomicReferenceFieldUpdater".equals(getClassConstantOperand())
                        || "java/util/concurrent/atomic/AtomicIntegerFieldUpdater".equals(getClassConstantOperand())
                        || "java/util/concurrent/atomic/AtomicLongFieldUpdater".equals(getClassConstantOperand()))) {
            // newUpdater(Class tclass, [Class vclass,] String fieldName)
            classIndex = getNumberArguments(getSigConstantOperand()) - 1;
            nameIndex = 0;
        } else if (seen == Const.INVOKEVIRTUAL && "java/lang/invoke/MethodHandles$Lookup".equals(getClassConstantOperand())
                && isWritingAccessType(lookupAccessType(getNameConstantOperand(), getSigConstantOperand()))) {
            // findSetter/findVarHandle/findStaticSetter/findStaticVarHandle(Class refc, String name, Class type)
            classIndex = 2;
            nameIndex = 1;
        } else {
            return;
        }
        if (stack.getStackDepth() <= classIndex) {
            return;
        }
        Object fieldClass = stack.getStackItem(classIndex).getConstant();
        Object fieldName = nameIndex < 0 ? null : stack.getStackItem(nameIndex).getConstant();
        boolean knownClass = fieldClass instanceof String;
        boolean knownName = fieldName instanceof String;
        if (knownClass && knownName) {
            data.reflectivelyWritableFields.add(ClassName.toDottedClassName((String) fieldClass) + "." + fieldName);
        } else if (knownClass) {
            data.classesWithReflectivelyWritableFields.add(ClassName.toDottedClassName((String) fieldClass));
        } else if (knownName) {
            // e.g. findVarHandle(getClass(), "f", ...): a field with this name in any class may be written
            data.reflectivelyWritableFieldNames.add((String) fieldName);
        } else {
            data.anyFieldReflectivelyWritable = true;
        }
    }

    private boolean isReflectivelyWritable(XField f) {
        return data.anyFieldReflectivelyWritable
                || data.reflectivelyWritableFieldNames.contains(f.getName())
                || data.classesWithReflectivelyWritableFields.contains(f.getClassName())
                || data.reflectivelyWritableFields.contains(f.getClassName() + "." + f.getName());
    }

    private static boolean isWritingAccessType(@Nullable AccessType accessType) {
        return accessType == AccessType.SETTER || accessType == AccessType.BOTH;
    }

    /** Returns the access type granted by the given {@code MethodHandles.Lookup} method, or null if it is not a field lookup. */
    private static @Nullable AccessType lookupAccessType(final String methodName, final String signature) {
        switch (methodName) {
        case "findGetter":
        case "findStaticGetter":
            return signature.endsWith("Ljava/lang/invoke/MethodHandle;") ? AccessType.GETTER : null;
        case "findSetter":
        case "findStaticSetter":
            return signature.endsWith("Ljava/lang/invoke/MethodHandle;") ? AccessType.SETTER : null;
        case "findVarHandle":
        case "findStaticVarHandle":
            return signature.endsWith("Ljava/lang/invoke/VarHandle;") ? AccessType.BOTH : null;
        default:
            return null;
        }
    }

    private @Nullable String resolveFieldSignature(final Item fieldStackItem) {
        XField xField = fieldStackItem.getXField();
        if (xField != null) {
            // Primitive field is already resolved. Get signature from it.
            return ClassName.getPrimitiveType(xField.getFieldDescriptor().getSlashedClassName());
        }
        Object constant = fieldStackItem.getConstant();
        if (!(constant instanceof String)) {
            return null;
        }
        String classNameOrSignature = (String) constant;
        if (classNameOrSignature.isEmpty()) {
            return null;
        }
        // Class constants for primitive and array types are already encoded as JVM descriptors.
        if (classNameOrSignature.startsWith("[") || ClassName.isValidBaseTypeFieldDescriptor(classNameOrSignature)) {
            return classNameOrSignature;
        }
        // Object field
        return ClassName.toSignature(classNameOrSignature);
    }

    /**
     * Registers an invocation of the reflective accessor the invoked method is called on, if that method is a
     * recognized field-accessing call for the given accessor kind.
     */
    private void registerReflectiveInvocation(final Kind kind) {
        String invocation = getNameConstantOperand();
        int argumentCount = getNumberArguments(getSigConstantOperand());
        if (stack.getStackDepth() <= argumentCount) {
            // The modelled stack is shallower than the call requires, so nothing can be attributed reliably.
            if (DEBUG) {
                System.out.printf("Incomplete stack for invoked %s.%s%n", getClassConstantOperand(), invocation);
            }
            return;
        }
        XField accessorField = stack.getItemMethodInvokedOn(this).getXField();
        if (accessorField == null) {
            if (DEBUG) {
                System.out.printf("Could not find XField for invoked %s.%s%n", getClassConstantOperand(), invocation);
            }
            return;
        }
        ReflectiveInvocation reflectiveInvocation = ReflectiveInvocation.create(kind, accessorField, invocation);
        if (reflectiveInvocation != null) {
            reflectiveAccessTracker.registerReflectiveInvocation(reflectiveInvocation);
        } else if (DEBUG) {
            System.out.printf("Unresolved invocation of: %s.%s", getClassConstantOperand(), invocation);
        }
    }

    /**
     * A lambda body is compiled into a separate synthetic method, so a read of a field there is not preceded by the write
     * performed in the method creating the lambda. Check condition (a): the field of {@code this} is initialized with a
     * value that is not possibly null on every path to every creation of the lambda. Condition (b), the stability of the
     * field, is checked in {@link #report()}. See {@link FieldsWrittenBeforeLambda}.
     */
    private boolean isWrittenBeforeLambdaCreation(XField f, Item item) {
        Method method = getMethod();
        if (method.isStatic() || !method.getName().startsWith("lambda$") || item.getFieldLoadedFromRegister() != 0
                || fieldsWrittenBeforeLambdaFailed) {
            return false;
        }
        try {
            if (fieldsWrittenBeforeLambda == null) {
                fieldsWrittenBeforeLambda = new FieldsWrittenBeforeLambda(getClassContext());
            }
            return fieldsWrittenBeforeLambda.isWrittenBeforeCreation(method, f);
        } catch (CheckedAnalysisException | RuntimeException e) {
            fieldsWrittenBeforeLambdaFailed = true;
            fieldsWrittenBeforeLambda = null;
            AnalysisContext.logError("Error computing fields written before lambda creation for " + getDottedClassName(), e);
            return false;
        }
    }

    /**
     * @return true if the value written by the current {@code PUTFIELD} is possibly null, in the sense of
     *         {@link IsNullValue#mightBeNullIncludingComplicatedPaths()}, or if it is loaded from a field and not known to
     *         be non-null; conservatively true if unknown
     */
    private boolean isPossiblyNullWrite(OpcodeStack.@Nullable Item item) {
        if (item == null || item.isNull()) {
            return true;
        }
        Method method = getMethod();
        if (BCELUtil.isSynthetic(method) && !method.getName().startsWith("lambda$")) {
            // e.g. access$NNN accessors (bytecode for Java 10 and older) write a raw parameter on behalf of other code
            return true;
        }
        if (item.isNewlyAllocated() || item.getConstant() != null) {
            return false;
        }
        IsNullValue value;
        try {
            value = getTopValueAtPC(getClassContext().getIsNullValueDataflow(method), getPC());
        } catch (CheckedAnalysisException | RuntimeException e) {
            return true;
        }
        if (value == null) {
            // no valid frame at this pc
            return true;
        }
        if (value.isDefinitelyNotNull()) {
            // e.g. checked for null before the write: if (saved != null) { this.f = saved; }
            return false;
        }
        if (item.getXField() != null) {
            // A value loaded from a field (GETFIELD or GETSTATIC), e.g. this.f = other.f or this.f = this.backup: it is
            // NN_UNKNOWN, but the source field may itself never have been initialized, so it cannot prove anything.
            return true;
        }
        return value.mightBeNullIncludingComplicatedPaths();
    }

    /**
     * Equivalent to {@code dataflow.getAnalysis().getFactAtPC(dataflow.getCFG(), pc).getTopValue()}, without scanning the
     * whole CFG for every call: the locations of the current method are indexed by pc once. As in
     * {@link edu.umd.cs.findbugs.ba.FrameDataflowAnalysis#getFactAtPC}, the valid frames of all locations with this pc
     * (e.g. a JSR finally subroutine inlined more than once by the CFG builder) are merged, here only for the top of the
     * stack.
     *
     * @return the merged value, or null if the merged frame is not valid (no valid frame, or frames of different sizes)
     */
    private @Nullable IsNullValue getTopValueAtPC(IsNullValueDataflow dataflow, int pc) throws DataflowAnalysisException {
        if (locationsByPC == null) {
            Map<Integer, List<Location>> index = new HashMap<>();
            for (Location location : dataflow.getCFG().locations()) {
                index.computeIfAbsent(location.getHandle().getPosition(), k -> new ArrayList<>()).add(location);
            }
            locationsByPC = index;
        }
        IsNullValue result = null;
        int numSlots = -1;
        for (Location location : locationsByPC.getOrDefault(pc, Collections.emptyList())) {
            IsNullValueFrame frame = dataflow.getAnalysis().getFactAtLocation(location);
            if (!frame.isValid()) {
                continue;
            }
            if (result == null) {
                numSlots = frame.getNumSlots();
                result = frame.getTopValue();
            } else if (frame.getNumSlots() != numSlots) {
                // FrameDataflowAnalysis.mergeInto() makes the merge BOTTOM, which is not valid
                return null;
            } else {
                result = IsNullValue.merge(result, frame.getTopValue());
            }
        }
        return result;
    }

    /**
     * @return true if {@link #isStableField(XField)} is false for {@code f} whatever its writes, so tracking possibly null
     *         writes to it is useless. An unresolved field might turn out to be private, so it is still tracked.
     */
    private static boolean isNeverStable(XField f) {
        return f.isResolved() && (!f.isPrivate() || (f.getAccessFlags() & Const.ACC_TRANSIENT) != 0);
    }

    private static void addProgramPoint(Map<XField, Set<ProgramPoint>> places, XField f, ProgramPoint p) {
        Set<ProgramPoint> s = places.get(f);
        places.put(f, s == null ? Collections.singleton(p) : Util.addTo(s, p));
    }

    /**
     * Condition (b): once initialized, the field can never become null again. The field must be resolved, private and
     * not transient; its declaring class and all of its nestmates must have been analyzed; no analyzed write may store a
     * possibly null value (see {@link #isPossiblyNullWrite(OpcodeStack.Item)}); and no accessor able to write
     * it may be created (see {@link #recordWritingAccessorCreation(int)}) or be tracked by
     * {@link ReflectiveAccessTracker}. Must be called after all classes have been visited.
     */
    private boolean isStableField(XField f) {
        return f.isResolved() && f.isPrivate() && (f.getAccessFlags() & Const.ACC_TRANSIENT) == 0
                && areAllWritersAnalyzed(f.getClassName())
                && !data.possiblyNullWrittenFields.contains(f)
                && !isReflectivelyWritable(f)
                && !reflectiveAccessTracker.getWrittenFields().contains(f);
    }

    /**
     * @return true if every class that can write a private field of {@code className} without a synthetic accessor,
     *         i.e. the class itself and its nestmates, has been analyzed
     */
    private boolean areAllWritersAnalyzed(@DottedClassName String className) {
        if (!data.classesScanned.contains(className) || data.classesWithUnknownNestMates.contains(className)) {
            return false;
        }
        Set<String> mates = data.nestMates.get(className);
        return mates == null || data.classesScanned.containsAll(mates);
    }

    /**
     * Moves the places in lambda bodies back to {@code assumedNonNull} for fields that are not stable. Must run after
     * {@code reflectiveAccessTracker.resolve()}.
     */
    private void moveUnstableLambdaReadsToAssumedNonNull() {
        for (Map.Entry<XField, Set<ProgramPoint>> entry : data.lambdaReadsPendingStability.entrySet()) {
            XField f = entry.getKey();
            if (entry.getValue().isEmpty() || isStableField(f)) {
                continue;
            }
            for (ProgramPoint p : entry.getValue()) {
                addProgramPoint(data.assumedNonNull, f, p);
            }
        }
    }

    /**
     *
     * @return true if the method is considered to be an initializer method. Fields might be initialized outside of a constructor,
     * for instance through JUnit's BeforeEach
     */
    private boolean isInitializerMethod() {
        if ("init".equals(getMethodName()) || "initialize".equals(getMethodName())) {
            return true;
        }

        for (AnnotationEntry a : getMethod().getAnnotationEntries()) {
            String typeName = a.getAnnotationType();

            if (INITIALIZER_ANNOTATIONS.contains(typeName)) {
                return true;
            }
        }

        try {
            if ("setUp".equals(getMethodName()) && InvalidJUnitTest.isJunit3TestCase(getXClass())) {
                return true;
            }
        } catch (ClassNotFoundException e) {
            bugReporter.reportMissingClass(e);
        } catch (CheckedAnalysisException e) {
            bugReporter.reportMissingClass(getXClass().getSuperclassDescriptor(), e);
        }

        return false;
    }

    static Pattern dontComplainAbout = Pattern.compile("class[$]");

    static Pattern withinAnonymousClass = Pattern.compile("[$][0-9].*[$]");

    @Override
    public void report() {
        Set<String> fieldNamesSet = new HashSet<>();
        for (XField f : data.writtenNonNullFields) {
            fieldNamesSet.add(f.getName());
        }

        if (DEBUG) {
            System.out.println("read fields:");
            for (XField f : data.readFields) {
                System.out.println("  " + f);
            }
            if (!data.containerFields.isEmpty()) {
                System.out.println("ejb3 fields:");
                for (XField f : data.containerFields) {
                    System.out.println("  " + f);
                }
            }
            if (!data.reflectiveFields.isEmpty()) {
                System.out.println("reflective fields:");
                for (XField f : data.reflectiveFields) {
                    System.out.println("  " + f);
                }
            }

            System.out.println("written fields:");
            for (XField f : data.writtenFields) {
                System.out.println("  " + f);
            }
            System.out.println("written nonnull fields:");
            for (XField f : data.writtenNonNullFields) {
                System.out.println("  " + f);
            }

            System.out.println("assumed nonnull fields:");
            for (XField f : data.assumedNonNull.keySet()) {
                System.out.println("  " + f);
            }
        }
        Set<XField> declaredFields = new HashSet<>();
        AnalysisContext currentAnalysisContext = AnalysisContext.currentAnalysisContext();
        XFactory xFactory = AnalysisContext.currentXFactory();
        for (XField f : AnalysisContext.currentXFactory().allFields()) {
            ClassDescriptor classDescriptor = f.getClassDescriptor();
            if (currentAnalysisContext.isApplicationClass(classDescriptor)
                    && !currentAnalysisContext.isTooBig(classDescriptor)) {
                declaredFields.add(f);
            }
        }

        reflectiveAccessTracker.resolve();
        moveUnstableLambdaReadsToAssumedNonNull();

        // Don't report anything about ejb3Fields
        HashSet<XField> unknownAnotationAndUnwritten = new HashSet<>(data.unknownAnnotation.keySet());
        unknownAnotationAndUnwritten.removeAll(data.writtenFields);
        // A write through an accessor is a write, so such a field is not assumed to be injected.
        unknownAnotationAndUnwritten.removeAll(reflectiveAccessTracker.getWrittenFields());
        declaredFields.removeAll(unknownAnotationAndUnwritten);
        declaredFields.removeAll(data.containerFields);
        declaredFields.removeAll(data.reflectiveFields);
        declaredFields.removeIf(f -> f.isSynthetic() && !f.getName().startsWith("this$") || f.getName()
                .startsWith("_"));

        // After the filters above, so reflective reports cover only the fields the ordinary analysis would report.
        reportReflectivelyAccessedFields(declaredFields);

        TreeSet<XField> notInitializedInConstructors = new TreeSet<>(declaredFields);
        notInitializedInConstructors.retainAll(data.readFields);
        notInitializedInConstructors.retainAll(data.writtenNonNullFields);
        notInitializedInConstructors.retainAll(data.assumedNonNull.keySet());
        notInitializedInConstructors.removeAll(data.writtenInConstructorFields);
        notInitializedInConstructors.removeAll(data.writtenInInitializationFields);

        notInitializedInConstructors.removeIf(AccessibleEntity::isStatic);

        TreeSet<XField> readOnlyFields = new TreeSet<>(declaredFields);
        readOnlyFields.removeAll(data.writtenFields);

        readOnlyFields.retainAll(data.readFields);

        TreeSet<XField> nullOnlyFields = new TreeSet<>(declaredFields);
        nullOnlyFields.removeAll(data.writtenNonNullFields);

        nullOnlyFields.retainAll(data.readFields);

        Set<XField> writeOnlyFields = declaredFields;
        writeOnlyFields.removeAll(data.readFields);

        Map<String, Integer> count = new HashMap<>();
        Bag<String> nullOnlyFieldNames = new Bag<>();
        Bag<ClassDescriptor> classContainingNullOnlyFields = new Bag<>();

        for (XField f : nullOnlyFields) {
            nullOnlyFieldNames.add(f.getName());
            classContainingNullOnlyFields.add(f.getClassDescriptor());
            int increment = 3;
            Collection<ProgramPoint> assumedNonNullAt = data.assumedNonNull.get(f);
            if (assumedNonNullAt != null) {
                increment += assumedNonNullAt.size();
            }
            for (String s : data.unknownAnnotation.get(f)) {
                Integer value = count.get(s);
                if (value == null) {
                    count.put(s, increment);
                } else {
                    count.put(s, value + increment);
                }
            }
        }
        Map<XField, Integer> maxCount = new HashMap<>();

        LinkedList<XField> assumeReflective = new LinkedList<>();
        for (XField f : nullOnlyFields) {
            int myMaxCount = 0;
            for (String s : data.unknownAnnotation.get(f)) {
                Integer value = count.get(s);
                if (value != null && myMaxCount < value) {
                    myMaxCount = value;
                }
            }
            if (myMaxCount > 0) {
                maxCount.put(f, myMaxCount);
            }
            if (myMaxCount > 15 || nullOnlyFieldNames.getCount(f.getName()) > 8
                    || classContainingNullOnlyFields.getCount(f.getClassDescriptor()) > 4
                    || (classContainingNullOnlyFields.getCount(f.getClassDescriptor()) > 2 && f.getName().length() == 1)) {
                assumeReflective.add(f);
            }
        }

        readOnlyFields.removeAll(assumeReflective);
        nullOnlyFields.removeAll(assumeReflective);
        notInitializedInConstructors.removeAll(assumeReflective);

        Bag<String> notInitializedUses = new Bag<>();
        for (XField f : notInitializedInConstructors) {
            String className = f.getClassName();
            Set<ProgramPoint> assumedNonnullAt = data.assumedNonNull.get(f);
            notInitializedUses.add(className, assumedNonnullAt.size());
        }
        for (XField f : notInitializedInConstructors) {
            String className = f.getClassName();
            if (notInitializedUses.getCount(className) >= 8) {
                continue;
            }
            String fieldSignature = f.getSignature();
            if (f.isResolved() && !data.fieldsOfNativeClasses.contains(f)
                    && (fieldSignature.charAt(0) == 'L' || fieldSignature.charAt(0) == '[')) {
                int priority = LOW_PRIORITY;

                Set<ProgramPoint> assumedNonnullAt = data.assumedNonNull.get(f);
                if (assumedNonnullAt.size() < 4) {
                    for (ProgramPoint p : assumedNonnullAt) {
                        BugInstance bug = new BugInstance(this, "UWF_FIELD_NOT_INITIALIZED_IN_CONSTRUCTOR", priority)
                                .addClass(className).addField(f).addMethod(p.getMethodAnnotation());
                        bugAccumulator.accumulateBug(bug, p.getSourceLineAnnotation());
                    }
                }

            }
        }

        for (XField f : readOnlyFields) {
            //            String fieldName = f.getName();
            //            String className = f.getClassName();
            String fieldSignature = f.getSignature();
            if (f.isResolved() && !data.fieldsOfNativeClasses.contains(f)) {
                int priority = NORMAL_PRIORITY;
                if (xFactory.isReflectiveClass(f.getClassDescriptor())) {
                    priority++;
                }
                if (!(fieldSignature.charAt(0) == 'L' || fieldSignature.charAt(0) == '[')) {
                    priority++;
                }
                if (maxCount.containsKey(f)) {
                    priority++;
                }
                String pattern = "UWF_UNWRITTEN_FIELD";
                if (f.isProtected() || f.isPublic()) {
                    pattern = "UWF_UNWRITTEN_PUBLIC_OR_PROTECTED_FIELD";
                }
                bugReporter.reportBug(addClassFieldAndAccess(new BugInstance(this, pattern, priority), f));
            }

        }
        for (XField f : nullOnlyFields) {
            //            String fieldName = f.getName();
            //            String className = f.getClassName();
            //            String fieldSignature = f.getSignature();
            if (DEBUG) {
                System.out.println("Null only: " + f);
                System.out.println("   : " + data.assumedNonNull.containsKey(f));
                System.out.println("   : " + data.fieldsOfSerializableOrNativeClassed.contains(f));
                System.out.println("   : " + fieldNamesSet.contains(f.getName()));
                System.out.println("   : " + data.abstractClasses.contains(f.getClassName()));
                System.out.println("   : " + data.hasNonAbstractSubClass.contains(f.getClassName()));
                System.out.println("   : " + f.isResolved());
            }
            if (!f.isResolved()) {
                continue;
            }
            if (data.fieldsOfNativeClasses.contains(f)) {
                continue;
            }
            if (DEBUG) {
                System.out.println("Ready to report");
            }
            int priority = NORMAL_PRIORITY;
            if (maxCount.containsKey(f)) {
                priority++;
            }
            if (data.abstractClasses.contains(f.getClassName())) {
                priority++;
                if (!data.hasNonAbstractSubClass.contains(f.getClassName())) {
                    priority++;
                }
            }
            // if (fieldNamesSet.contains(f.getName())) priority++;
            if (data.assumedNonNull.containsKey(f)) {
                int npPriority = priority;

                Set<ProgramPoint> assumedNonNullAt = data.assumedNonNull.get(f);
                if (assumedNonNullAt.size() > 14) {
                    npPriority += 2;
                } else if (assumedNonNullAt.size() > 6) {
                    npPriority++;
                } else {
                    priority--;
                }
                if (xFactory.isReflectiveClass(f.getClassDescriptor())) {
                    priority++;
                }
                String pattern = (f.isPublic() || f.isProtected()) ? "NP_UNWRITTEN_PUBLIC_OR_PROTECTED_FIELD"
                        : "NP_UNWRITTEN_FIELD";
                for (ProgramPoint p : assumedNonNullAt) {
                    bugAccumulator.accumulateBug(
                            new BugInstance(this, pattern, npPriority).addClassAndMethod(p.method).addField(f),
                            p.getSourceLineAnnotation());
                }

            } else {
                if (xFactory.isReflectiveClass(f.getClassDescriptor())) {
                    priority++;
                }
                if (f.isStatic()) {
                    priority++;
                }
                if (f.isFinal()) {
                    priority++;
                }
                if (data.fieldsOfSerializableOrNativeClassed.contains(f)) {
                    priority++;
                }
            }
            if (!readOnlyFields.contains(f)) {
                bugReporter.reportBug(addClassFieldAndAccess(new BugInstance(this, "UWF_NULL_FIELD", priority), f)
                        .lowerPriorityIfDeprecated());
            }
        }

        writeOnlyFields: for (XField f : writeOnlyFields) {
            String fieldName = f.getName();
            String className = f.getClassName();
            int lastDollar = Math.max(className.lastIndexOf('$'), className.lastIndexOf('+'));
            boolean isAnonymousInnerClass = (lastDollar > 0) && (lastDollar < className.length() - 1)
                    && Character.isDigit(className.charAt(lastDollar + 1));

            if (DEBUG) {
                System.out.println("Checking write only field " + className + "." + fieldName + "\t" + data.constantFields.contains(f)
                        + "\t" + f.isStatic());
            }
            if (!f.isResolved()) {
                continue;
            }
            if (dontComplainAbout.matcher(fieldName).find()) {
                continue;
            }

            if (lastDollar >= 0 && (fieldName.startsWith("this$") || fieldName.startsWith("this+"))) {
                String outerClassName = className.substring(0, lastDollar);

                try {
                    XClass thisClass = Global.getAnalysisCache().getClassAnalysis(XClass.class, f.getClassDescriptor());

                    if (isAnonymousInnerClass) {
                        for (XField f2 : thisClass.getXFields()) {
                            if (f2 != f && f2.isPrivate() && f2.isSynthetic() && !f2.getName().startsWith("this$")
                                    && f2.getName().contains("$")) {
                                continue writeOnlyFields;
                            }
                        }
                    }
                    JavaClass outerClass = Repository.lookupClass(outerClassName);
                    if (classHasParameter(outerClass)) {
                        continue;
                    }

                    ClassDescriptor cDesc = DescriptorFactory.createClassDescriptorFromDottedClassName(outerClassName);

                    XClass outerXClass = Global.getAnalysisCache().getClassAnalysis(XClass.class, cDesc);

                    AnalysisContext analysisContext = AnalysisContext.currentAnalysisContext();

                    Subtypes2 subtypes2 = analysisContext.getSubtypes2();

                    for (XField of : outerXClass.getXFields()) {
                        if (!of.isStatic()) {
                            String sourceSignature = of.getSourceSignature();
                            if (sourceSignature != null && "Ljava/lang/ThreadLocal;".equals(of.getSignature())) {
                                Type ofType = GenericUtilities.getType(sourceSignature);
                                if (ofType instanceof GenericObjectType) {
                                    GenericObjectType gType = (GenericObjectType) ofType;

                                    for (ReferenceType r : gType.getParameters()) {
                                        if (r instanceof ObjectType) {
                                            ClassDescriptor c = DescriptorFactory.getClassDescriptor((ObjectType) r);
                                            if (subtypes2.isSubtype(f.getClassDescriptor(), c)) {
                                                ProgramPoint p = data.threadLocalAssignedInConstructor.get(of);
                                                int priority = p == null ? NORMAL_PRIORITY : HIGH_PRIORITY;
                                                BugInstance bug = new BugInstance(this, "SIC_THREADLOCAL_DEADLY_EMBRACE",
                                                        priority).addClass(className).addField(of);
                                                if (p != null) {
                                                    bug.addMethod(p.method).add(p.getSourceLineAnnotation());
                                                }
                                                bugReporter.reportBug(bug);
                                            }
                                        }
                                    }
                                }
                            }

                        }
                    }

                    boolean outerClassIsInnerClass = false;
                    for (Field field : outerClass.getFields()) {
                        if ("this$0".equals(field.getName())) {
                            outerClassIsInnerClass = true;
                        }
                    }
                    if (outerClassIsInnerClass) {
                        continue;
                    }
                } catch (ClassNotFoundException e) {
                    bugReporter.reportMissingClass(e);
                } catch (CheckedAnalysisException e) {
                    bugReporter.logError("Error getting outer XClass for " + outerClassName, e);
                }
                if (!data.innerClassCannotBeStatic.contains(className)) {
                    boolean easyChange = !data.needsOuterObjectInConstructor.contains(className);
                    if (easyChange || !isAnonymousInnerClass) {

                        // easyChange isAnonymousInnerClass
                        // true false medium, SIC
                        // true true low, SIC_ANON
                        // false true not reported
                        // false false low, SIC_THIS
                        int priority = LOW_PRIORITY;
                        if (easyChange && !isAnonymousInnerClass) {
                            priority = NORMAL_PRIORITY;
                        }

                        BugInstance bugInstance;
                        if (isAnonymousInnerClass) {
                            bugInstance = new BugInstance(this, "SIC_INNER_SHOULD_BE_STATIC_ANON", priority);
                            List<BugAnnotation> annotations = anonymousClassAnnotation.remove(f.getClassDescriptor().getDottedClassName());
                            if (annotations != null) {
                                bugInstance.addClass(className).describe(ClassAnnotation.ANONYMOUS_ROLE);
                                bugInstance.addAnnotations(annotations);
                            } else {
                                bugInstance.addClass(className);
                            }
                        } else if (!easyChange) {
                            bugInstance = new BugInstance(this, "SIC_INNER_SHOULD_BE_STATIC_NEEDS_THIS", priority).addClass(className);
                        } else {
                            bugInstance = new BugInstance(this, "SIC_INNER_SHOULD_BE_STATIC", priority).addClass(className);
                        }

                        bugReporter.reportBug(bugInstance);

                    }
                }
            } else if (f.isResolved()) {
                if (data.constantFields.contains(f)) {
                    if (!f.isStatic()) {
                        bugReporter.reportBug(addClassFieldAndAccess(
                                new BugInstance(this, "SS_SHOULD_BE_STATIC", NORMAL_PRIORITY), f));
                    }
                } else if (data.fieldsOfSerializableOrNativeClassed.contains(f)) {
                    // ignore it
                } else if (!data.writtenFields.contains(f)) {
                    int priority = NORMAL_PRIORITY;
                    if (xFactory.isReflectiveClass(f.getClassDescriptor())) {
                        priority++;
                    }
                    bugReporter.reportBug(new BugInstance(this,
                            (f.isPublic() || f.isProtected()) ? "UUF_UNUSED_PUBLIC_OR_PROTECTED_FIELD" : "UUF_UNUSED_FIELD",
                            priority).addClass(className).addField(f).lowerPriorityIfDeprecated());
                } else if (containsSpecialAnnotation(f.getAnnotations())) {
                    continue;
                } else if (f.getName().toLowerCase().indexOf("guardian") < 0) {
                    int priority = NORMAL_PRIORITY;
                    if (xFactory.isReflectiveClass(f.getClassDescriptor())) {
                        priority++;
                    }
                    if (f.isStatic()) {
                        priority++;
                    }
                    if (f.isFinal()) {
                        priority++;
                    }
                    bugReporter.reportBug(addClassFieldAndAccess(new BugInstance(this,
                            (f.isPublic() || f.isProtected()) ? "URF_UNREAD_PUBLIC_OR_PROTECTED_FIELD" : "URF_UNREAD_FIELD",
                            priority), f));
                }
            }
        }
        bugAccumulator.reportAccumulatedBugs();
        data.fieldAccess.clear();
    }

    private BugInstance addClassFieldAndAccess(BugInstance instance, XField f) {
        if (data.writtenNonNullFields.contains(f) && data.readFields.contains(f)) {
            throw new IllegalArgumentException("No information for fields that are both read and written nonnull");
        }

        instance.addClass(f.getClassName()).addField(f);
        if (data.fieldAccess.containsKey(f)) {
            instance.add(data.fieldAccess.get(f));
        }
        return instance;
    }

    private void reportReflectivelyAccessedFields(final Set<XField> declaredFields) {
        reportUnusedReflectiveAccessors(declaredFields);
        reportUnwrittenReflectiveFields(declaredFields);
        reportUnreadReflectiveFields(declaredFields);
        // Remove only after reporting, so the eligibility checks above all see the same set.
        declaredFields.removeAll(reflectiveAccessTracker.getAllAccessedFields());
        declaredFields.removeAll(reflectiveAccessTracker.getUnusedAccessorDeclarationLines().keySet());
    }

    private void reportUnusedReflectiveAccessors(final Set<XField> declaredFields) {
        MultiMap<XField, SourceLineAnnotation> unusedAccessorLines =
                reflectiveAccessTracker.getUnusedAccessorDeclarationLines();
        XFactory xFactory = AnalysisContext.currentXFactory();
        for (XField actualField : unusedAccessorLines.keySet()) {
            if (!actualField.isResolved()
                    || !declaredFields.contains(actualField)
                    || data.fieldsOfSerializableOrNativeClassed.contains(actualField)
                    || dontComplainAbout.matcher(actualField.getName()).find()) {
                continue;
            }
            for (SourceLineAnnotation line : unusedAccessorLines.get(actualField)) {
                int priority = NORMAL_PRIORITY;
                if (xFactory.isReflectiveClass(actualField.getClassDescriptor())) {
                    priority++;
                }
                String bugType = (actualField.isPublic() || actualField.isProtected())
                        ? "UUF_UNUSED_PUBLIC_OR_PROTECTED_FIELD"
                        : "UUF_UNUSED_FIELD";
                BugInstance bug = new BugInstance(this, bugType, priority)
                        .addClass(actualField.getClassName()).addField(actualField);
                if (line != null) {
                    bug.addSourceLine(line);
                }
                bugReporter.reportBug(bug.lowerPriorityIfDeprecated());
            }
        }
    }

    private void reportUnwrittenReflectiveFields(final Set<XField> declaredFields) {
        XFactory xFactory = AnalysisContext.currentXFactory();
        for (Map.Entry<XField, SourceLineAnnotation> entry : reflectiveAccessTracker.getFieldsNeverWritten().entrySet()) {
            XField f = entry.getKey();
            // A field written directly, e.g. by its initializer, is not unwritten even if no setter accessor is used.
            if (!f.isResolved()
                    || !declaredFields.contains(f)
                    || data.fieldsOfNativeClasses.contains(f)
                    || data.writtenFields.contains(f)) {
                continue;
            }

            int priority = NORMAL_PRIORITY;
            if (xFactory.isReflectiveClass(f.getClassDescriptor())) {
                priority++;
            }
            String fieldSignature = f.getSignature();
            if (!(fieldSignature.charAt(0) == 'L' || fieldSignature.charAt(0) == '[')) {
                priority++;
            }
            String pattern = (f.isProtected() || f.isPublic())
                    ? "UWF_UNWRITTEN_PUBLIC_OR_PROTECTED_FIELD"
                    : "UWF_UNWRITTEN_FIELD";
            BugInstance bug = new BugInstance(this, pattern, priority)
                    .addClass(f.getClassName()).addField(f);
            SourceLineAnnotation line = entry.getValue();
            if (line != null) {
                bug.addSourceLine(line);
            }
            bugReporter.reportBug(bug);
        }
    }

    private void reportUnreadReflectiveFields(final Set<XField> declaredFields) {
        XFactory xFactory = AnalysisContext.currentXFactory();
        for (Map.Entry<XField, SourceLineAnnotation> entry : reflectiveAccessTracker.getFieldsNeverRead().entrySet()) {
            XField f = entry.getKey();
            // A field read directly is not unread even if no getter accessor is used.
            if (!f.isResolved()
                    || !declaredFields.contains(f)
                    || data.readFields.contains(f)
                    || data.fieldsOfSerializableOrNativeClassed.contains(f)
                    || dontComplainAbout.matcher(f.getName()).find()
                    || containsSpecialAnnotation(f.getAnnotations())
                    || f.getName().toLowerCase().contains("guardian")) {
                continue;
            }

            int priority = NORMAL_PRIORITY;
            if (xFactory.isReflectiveClass(f.getClassDescriptor())) {
                priority++;
            }
            if (f.isStatic()) {
                priority++;
            }
            if (f.isFinal()) {
                priority++;
            }
            String pattern = (f.isPublic() || f.isProtected())
                    ? "URF_UNREAD_PUBLIC_OR_PROTECTED_FIELD"
                    : "URF_UNREAD_FIELD";
            BugInstance bug = new BugInstance(this, pattern, priority)
                    .addClass(f.getClassName()).addField(f);
            SourceLineAnnotation line = entry.getValue();
            if (line != null) {
                bug.addSourceLine(line);
            }
            bugReporter.reportBug(bug);
        }
    }

    /**
     * Checks whether the collection of annotations associated with a given element include annotations that indicate
     * the "URF_UNREAD_FIELD" detector should be skipped.
     * @param annotationsToCheck Collections of annotations associated with given element.
     * @return If true, "URF_UNREAD_FIELD" detector should be ignored for given field.
     * @see <a href="https://github.com/spotbugs/spotbugs/issues/574">GitHub issue</a>
     */
    public static boolean containsSpecialAnnotation(Collection<AnnotationValue> annotationsToCheck) {
        for (AnnotationValue annotationValue : annotationsToCheck) {
            if (READ_BY_FRAMEWORK_ANNOTATIONS.contains(annotationValue.getAnnotationClass())) {
                return true;
            }
        }
        return false;
    }
}
