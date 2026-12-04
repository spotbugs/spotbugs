/*
 * SpotBugs - Find bugs in Java programs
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.bcel.Const;
import org.apache.bcel.classfile.Attribute;
import org.apache.bcel.classfile.BootstrapMethod;
import org.apache.bcel.classfile.BootstrapMethods;
import org.apache.bcel.classfile.Constant;
import org.apache.bcel.classfile.ConstantCP;
import org.apache.bcel.classfile.ConstantInvokeDynamic;
import org.apache.bcel.classfile.ConstantMethodHandle;
import org.apache.bcel.classfile.ConstantPool;
import org.apache.bcel.classfile.JavaClass;
import org.apache.bcel.classfile.Method;
import org.apache.bcel.generic.ConstantPoolGen;
import org.apache.bcel.generic.INVOKEDYNAMIC;
import org.apache.bcel.generic.Instruction;
import org.apache.bcel.generic.InstructionHandle;
import org.apache.bcel.generic.PUTFIELD;

import edu.umd.cs.findbugs.ba.BasicBlock;
import edu.umd.cs.findbugs.ba.CFG;
import edu.umd.cs.findbugs.ba.CFGBuilderException;
import edu.umd.cs.findbugs.ba.ClassContext;
import edu.umd.cs.findbugs.ba.Dataflow;
import edu.umd.cs.findbugs.ba.DataflowAnalysisException;
import edu.umd.cs.findbugs.ba.Edge;
import edu.umd.cs.findbugs.ba.ForwardDataflowAnalysis;
import edu.umd.cs.findbugs.ba.Location;
import edu.umd.cs.findbugs.ba.XFactory;
import edu.umd.cs.findbugs.ba.XField;
import edu.umd.cs.findbugs.ba.npe.IsNullValue;
import edu.umd.cs.findbugs.ba.npe.IsNullValueDataflow;
import edu.umd.cs.findbugs.ba.npe.IsNullValueFrame;
import edu.umd.cs.findbugs.ba.vna.ValueNumber;
import edu.umd.cs.findbugs.ba.vna.ValueNumberDataflow;
import edu.umd.cs.findbugs.ba.vna.ValueNumberFrame;
import edu.umd.cs.findbugs.classfile.FieldDescriptor;
import edu.umd.cs.findbugs.classfile.MethodDescriptor;
import edu.umd.cs.findbugs.util.BootstrapMethodsUtil;

/**
 * Computes which instance fields of {@code this} are definitely initialized before a lambda of the class is created.
 * <p>
 * javac and ECJ compile a lambda body into a separate synthetic method ({@code lambda$...}) that is created by an
 * {@code invokedynamic} instruction of the enclosing method. {@link UnreadFields} uses this class to decide whether a
 * read of {@code this.f} in a lambda body may be excluded from {@code UWF_FIELD_NOT_INITIALIZED_IN_CONSTRUCTOR}. The
 * read is excluded only if both conditions hold:
 * <ol>
 * <li>(a) on every path to every {@code invokedynamic} creating the lambda, {@code f} of the captured {@code this} has
 * been written with a value that is not {@linkplain #isPossiblyNull(IsNullValue) possibly null}. This class computes
 * (a);</li>
 * <li>(b) {@code f} is stable, which {@link UnreadFields} checks when reporting, once all classes have been visited:
 * <ul>
 * <li>it is private and not transient;</li>
 * <li>its declaring class and all of its nestmates (Java 11+) have been analyzed, since a nestmate writes a private
 * field directly;</li>
 * <li>no write in the analyzed code stores a possibly null value. A write is possibly null if the value is null or
 * possibly null for the null-value analysis, if it is loaded from the same field (e.g. {@code this.f = other.f}), or
 * if it is performed by a synthetic method other than a lambda body (e.g. an {@code access$NNN} accessor);</li>
 * <li>no accessor able to write it is created: {@code findVarHandle}, {@code findSetter},
 * {@code findStaticVarHandle}, {@code findStaticSetter} or a field updater's {@code newUpdater}, wherever the
 * accessor is stored. If the field name is not a constant, every field of the class is affected; if the class is not
 * a constant, every field with that name in any class; if neither is a constant, every field. Writes through
 * accessors held in static fields are also tracked by {@link ReflectiveAccessTracker}.</li>
 * </ul>
 * </li>
 * </ol>
 * The lambda body runs when the lambda is invoked, which may be much later than its creation. Because of (b), once
 * {@code f} has been initialized no code can make it null again, so it is still non-null whenever the body runs. For the
 * same reason the analysis is gen-only: nothing executed between the write and the creation can invalidate the field.
 */
final class LambdaFieldInitialization {

    private static final String LAMBDA_METHOD_PREFIX = "lambda$";

    private static final String LAMBDA_METAFACTORY = "java/lang/invoke/LambdaMetafactory";

    private final ClassContext classContext;

    /** Creation sites of each lambda method of this class, keyed by name + signature. */
    private final Map<String, List<CreationSite>> creationSites = new HashMap<>();

    /** Fields definitely initialized when a lambda is created, keyed by name + signature. */
    private final Map<String, Set<FieldDescriptor>> entryFacts = new HashMap<>();

    private final Set<String> inProgress = new HashSet<>();

    private final Map<Method, Dataflow<FieldWrites, Analysis>> dataflows = new HashMap<>();

    private static final class CreationSite {
        final Method creator;

        final Location location;

        CreationSite(Method creator, Location location) {
            this.creator = creator;
            this.location = location;
        }
    }

    LambdaFieldInitialization(ClassContext classContext) throws CFGBuilderException {
        this.classContext = classContext;
        JavaClass javaClass = classContext.getJavaClass();
        collectCreationSites(javaClass);
    }

    /**
     * The predicate used both for (a) and for (b). Unlike {@link IsNullValue#mightBeNull()} it also treats values that are
     * null on a complicated path (NCP2, NCP3) as possibly null: here it is used to prove that a warning may be
     * suppressed, so ignoring them would hide real problems. Unknown values ({@code NN_UNKNOWN}, e.g. parameters) are not
     * possibly null, consistently with how {@link UnreadFields} treats them elsewhere.
     */
    static boolean isPossiblyNull(IsNullValue value) {
        return value.mightBeNull() || value.isNullOnComplicatedPath23();
    }

    /**
     * @return true if {@code field} of {@code this} is definitely initialized with a value that is not possibly null on
     *         every path to every creation of lambda method {@code method} (condition (a))
     */
    boolean isInitializedAt(Method method, XField field) {
        return getEntryFact(method).contains(field.getFieldDescriptor());
    }

    private static String key(String name, String signature) {
        return name + signature;
    }

    private void collectCreationSites(JavaClass javaClass) throws CFGBuilderException {
        String slashedClassName = javaClass.getClassName().replace('.', '/');
        ConstantPool cp = javaClass.getConstantPool();
        for (Method method : javaClass.getMethods()) {
            if (method.getCode() == null) {
                continue;
            }
            CFG cfg = classContext.getCFG(method);
            for (Location location : cfg.locations()) {
                Instruction ins = location.getHandle().getInstruction();
                if (!(ins instanceof INVOKEDYNAMIC)) {
                    continue;
                }
                ConstantInvokeDynamic constDyn = cp.getConstant(((INVOKEDYNAMIC) ins).getIndex());
                int bootstrapIndex = constDyn.getBootstrapMethodAttrIndex();
                if (!isLambdaMetafactory(javaClass, bootstrapIndex)) {
                    continue;
                }
                for (MethodDescriptor target : BootstrapMethodsUtil.getInvokedMethodTargets(javaClass, bootstrapIndex, cp)) {
                    if (!target.isStatic() && slashedClassName.equals(target.getSlashedClassName())
                            && target.getName().startsWith(LAMBDA_METHOD_PREFIX)) {
                        creationSites.computeIfAbsent(key(target.getName(), target.getSignature()), k -> new ArrayList<>())
                                .add(new CreationSite(method, location));
                    }
                }
            }
        }
    }

    private static boolean isLambdaMetafactory(JavaClass javaClass, int bootstrapIndex) {
        ConstantPool cp = javaClass.getConstantPool();
        for (Attribute attr : javaClass.getAttributes()) {
            if (attr instanceof BootstrapMethods) {
                BootstrapMethod[] bootstrapMethods = ((BootstrapMethods) attr).getBootstrapMethods();
                if (bootstrapIndex < 0 || bootstrapIndex >= bootstrapMethods.length) {
                    return false;
                }
                Constant handle = cp.getConstant(bootstrapMethods[bootstrapIndex].getBootstrapMethodRef());
                if (!(handle instanceof ConstantMethodHandle)) {
                    return false;
                }
                Constant ref = cp.getConstant(((ConstantMethodHandle) handle).getReferenceIndex());
                if (!(ref instanceof ConstantCP)) {
                    return false;
                }
                String className = cp.getConstantString(((ConstantCP) ref).getClassIndex(), Const.CONSTANT_Class);
                return LAMBDA_METAFACTORY.equals(className);
            }
        }
        return false;
    }

    /**
     * Fields definitely initialized when {@code method} starts executing: empty for ordinary methods, the intersection
     * over all creation sites for lambda methods.
     */
    private Set<FieldDescriptor> getEntryFact(Method method) {
        String key = key(method.getName(), method.getSignature());
        Set<FieldDescriptor> cached = entryFacts.get(key);
        if (cached != null) {
            return cached;
        }
        List<CreationSite> sites = creationSites.get(key);
        if (sites == null || method.isStatic() || !inProgress.add(key)) {
            // not a lambda of this class, or a (theoretical) cycle: assume nothing
            return Set.of();
        }
        Set<FieldDescriptor> result = null;
        try {
            for (CreationSite site : sites) {
                Set<FieldDescriptor> atSite = getFactAtCreationSite(site);
                if (result == null) {
                    result = new HashSet<>(atSite);
                } else {
                    result.retainAll(atSite);
                }
                if (result.isEmpty()) {
                    break;
                }
            }
        } finally {
            inProgress.remove(key);
        }
        Set<FieldDescriptor> entry = result == null ? Set.of() : result;
        entryFacts.put(key, entry);
        return entry;
    }

    private Set<FieldDescriptor> getFactAtCreationSite(CreationSite site) {
        if (site.creator.isStatic()) {
            return Set.of();
        }
        try {
            // the lambda must capture the creator's own "this" as its receiver
            ValueNumberDataflow vna = classContext.getValueNumberDataflow(site.creator);
            ValueNumberFrame vnaFrame = vna.getFactAtLocation(site.location);
            Instruction ins = site.location.getHandle().getInstruction();
            int consumed = ins.consumeStack(classContext.getConstantPoolGen());
            if (!vnaFrame.isValid() || consumed <= 0 || consumed > vnaFrame.getStackDepth()) {
                return Set.of();
            }
            ValueNumber receiver = vnaFrame.getStackValue(consumed - 1);
            if (!vna.getAnalysis().isThisValue(receiver)) {
                return Set.of();
            }
            FieldWrites fact = getDataflow(site.creator).getAnalysis().getFactAtLocation(site.location);
            return fact.isTop() ? Set.of() : fact.fields;
        } catch (CFGBuilderException | DataflowAnalysisException e) {
            return Set.of();
        }
    }

    private Dataflow<FieldWrites, Analysis> getDataflow(Method method) throws CFGBuilderException, DataflowAnalysisException {
        Dataflow<FieldWrites, Analysis> dataflow = dataflows.get(method);
        if (dataflow == null) {
            Analysis analysis = new Analysis(method, classContext.getConstantPoolGen(), getEntryFact(method));
            dataflow = new Dataflow<>(classContext.getCFG(method), analysis);
            dataflow.execute();
            dataflows.put(method, dataflow);
        }
        return dataflow;
    }

    /** Set of fields of {@code this} definitely initialized; TOP means "unreachable". */
    static final class FieldWrites {
        private boolean top;

        private final Set<FieldDescriptor> fields = new HashSet<>();

        boolean isTop() {
            return top;
        }

        void copyFrom(FieldWrites other) {
            top = other.top;
            fields.clear();
            fields.addAll(other.fields);
        }
    }

    /** Forward must-analysis (meet = intersection) generating the fields of {@code this} written with a non-null value. */
    private final class Analysis extends ForwardDataflowAnalysis<FieldWrites> {
        private final Method method;

        private final ConstantPoolGen cpg;

        private final Set<FieldDescriptor> entry;

        Analysis(Method method, ConstantPoolGen cpg, Set<FieldDescriptor> entry) throws CFGBuilderException {
            super(classContext.getDepthFirstSearch(method));
            this.method = method;
            this.cpg = cpg;
            this.entry = entry;
        }

        @Override
        public FieldWrites createFact() {
            FieldWrites fact = new FieldWrites();
            fact.top = true;
            return fact;
        }

        @Override
        public void copy(FieldWrites source, FieldWrites dest) {
            dest.copyFrom(source);
        }

        @Override
        public void initEntryFact(FieldWrites fact) {
            fact.top = false;
            fact.fields.clear();
            fact.fields.addAll(entry);
        }

        @Override
        public void makeFactTop(FieldWrites fact) {
            fact.top = true;
            fact.fields.clear();
        }

        @Override
        public boolean isTop(FieldWrites fact) {
            return fact.top;
        }

        @Override
        public boolean same(FieldWrites fact1, FieldWrites fact2) {
            return fact1.top == fact2.top && fact1.fields.equals(fact2.fields);
        }

        @Override
        public boolean isFactValid(FieldWrites fact) {
            return !fact.top;
        }

        @Override
        public void meetInto(FieldWrites fact, Edge edge, FieldWrites result) {
            if (fact.top) {
                return;
            }
            if (result.top) {
                result.copyFrom(fact);
            } else {
                result.fields.retainAll(fact.fields);
            }
        }

        @Override
        public void transferInstruction(InstructionHandle handle, BasicBlock basicBlock, FieldWrites fact)
                throws DataflowAnalysisException {
            if (fact.top || method.isStatic() || !(handle.getInstruction() instanceof PUTFIELD)) {
                return;
            }
            PUTFIELD ins = (PUTFIELD) handle.getInstruction();
            FieldDescriptor field = XFactory.createXField(ins, cpg).getFieldDescriptor();
            char kind = field.getSignature().charAt(0);
            if ((kind == 'L' || kind == '[') && isNonNullWriteToThis(new Location(handle, basicBlock), ins)) {
                fact.fields.add(field);
            }
        }

        private boolean isNonNullWriteToThis(Location location, PUTFIELD ins) throws DataflowAnalysisException {
            try {
                ValueNumberDataflow vna = classContext.getValueNumberDataflow(method);
                ValueNumberFrame vnaFrame = vna.getFactAtLocation(location);
                if (!vnaFrame.isValid() || !vna.getAnalysis().isThisValue(vnaFrame.getInstance(ins, cpg))) {
                    return false;
                }
                IsNullValueDataflow inv = classContext.getIsNullValueDataflow(method);
                IsNullValueFrame invFrame = inv.getFactAtLocation(location);
                return invFrame.isValid() && !isPossiblyNull(invFrame.getTopValue());
            } catch (CFGBuilderException e) {
                return false;
            }
        }
    }
}
