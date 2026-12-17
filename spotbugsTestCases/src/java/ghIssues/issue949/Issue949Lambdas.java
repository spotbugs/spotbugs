package ghIssues.issue949;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import javax.annotation.CheckForNull;

/**
 * Lambda variants for issue 949. Classes named {@code ...Ok} must not report
 * UWF_FIELD_NOT_INITIALIZED_IN_CONSTRUCTOR, classes named {@code ...Bug} must still report it.
 */
class Issue949NestedLambdaOk {
    private List<String> list;

    void log(Supplier<Object> s) {
        System.out.println(s.get());
    }

    protected void set(List<String> l) {
        this.list = l;
        log(() -> {
            Supplier<Object> inner = () -> this.list.size();
            return inner.get();
        });
    }
}

class Issue949BothBranchesOk {
    private List<String> list;

    void log(Supplier<Object> s) {
        System.out.println(s.get());
    }

    protected void set(List<String> a, List<String> b, boolean flag) {
        if (flag) {
            this.list = a;
        } else {
            this.list = b;
        }
        log(() -> this.list.size());
    }
}

/**
 * Creation -> write -> invocation. The lambda only runs after the write, but the analysis only looks at the
 * state when the lambda is created, so the warning is kept. Known limitation (a false positive, never a false
 * negative).
 */
class Issue949LambdaBeforeWriteBug {
    private List<String> list;

    protected void set(List<String> l) {
        Supplier<Object> s = () -> this.list.size();
        this.list = l;
        System.out.println(s.get());
    }
}

class Issue949ConditionalWriteBug {
    private List<String> list;

    void log(Supplier<Object> s) {
        System.out.println(s.get());
    }

    protected void set(List<String> l, boolean flag) {
        if (flag) {
            this.list = l;
        }
        log(() -> this.list.size());
    }
}

class Issue949OtherReceiverBug {
    private List<String> list;

    void log(Supplier<Object> s) {
        System.out.println(s.get());
    }

    protected void set(Issue949OtherReceiverBug other, List<String> l) {
        other.list = l;
        log(() -> this.list.size());
    }
}

class Issue949CallBetweenBug {
    private List<String> list;

    void log(Supplier<Object> s) {
        System.out.println(s.get());
    }

    protected void reset() {
        this.list = null;
    }

    protected void set(List<String> l) {
        this.list = l;
        reset();
        log(() -> this.list.size());
    }
}

/** Lambda returned to an unknown caller: the field is stable, so it is still non-null whenever the lambda runs. */
class Issue949ReturnedLambdaOk {
    private List<String> list;

    protected Supplier<Object> make(List<String> l) {
        this.list = l;
        return () -> this.list.size();
    }
}

/** Lambda stored in a field and run later: the field is stable. */
class Issue949StoredLambdaOk {
    private List<String> list;

    private Supplier<Object> callback;

    protected void set(List<String> l) {
        this.list = l;
        this.callback = () -> this.list.size();
    }

    protected Supplier<Object> getCallback() {
        return callback;
    }
}

/** The field is reset to null after the lambda is created and before it runs. */
class Issue949LateResetBug {
    private List<String> list;

    protected int run() {
        list = new ArrayList<>();
        IntSupplier read = () -> list.size();
        list = null;
        return read.getAsInt();
    }
}

/** A nestmate (inner class) writes null into the field, so the field is not stable. */
class Issue949NestmateNullWriteBug {
    private List<String> list;

    void log(Supplier<Object> s) {
        System.out.println(s.get());
    }

    protected void set(List<String> l) {
        this.list = l;
        log(() -> this.list.size());
    }

    class Clearer {
        void clear() {
            list = null;
        }
    }
}

/** Another method writes the return value of a {@code @CheckForNull} method, so the field is not stable. */
class Issue949CheckForNullWriteBug {
    private List<String> list;

    void log(Supplier<Object> s) {
        System.out.println(s.get());
    }

    @CheckForNull
    protected List<String> find(boolean flag) {
        return flag ? new ArrayList<>() : null;
    }

    protected void set(List<String> l) {
        this.list = l;
        log(() -> this.list.size());
    }

    protected void refresh(boolean flag) {
        this.list = find(flag);
    }
}

/** A non-private field may be written by code that is not analyzed. */
class Issue949NonPrivateFieldBug {
    List<String> list;

    void log(Supplier<Object> s) {
        System.out.println(s.get());
    }

    protected void set(List<String> l) {
        this.list = l;
        log(() -> this.list.size());
    }
}

/** A transient field is null again after deserialization. */
class Issue949TransientFieldBug implements java.io.Serializable {
    private static final long serialVersionUID = 1L;

    private transient List<String> list;

    void log(Supplier<Object> s) {
        System.out.println(s.get());
    }

    protected void set(List<String> l) {
        this.list = l;
        log(() -> this.list.size());
    }
}

/**
 * The field is copied from another instance, whose field may still be null: the copy is possibly null, so the field is
 * not stable.
 */
class Issue949CopyFromBug {
    private List<String> list;

    protected Supplier<Object> set(List<String> l) {
        this.list = l;
        return () -> this.list.size();
    }

    protected void copyFrom(Issue949CopyFromBug other) {
        this.list = other.list;
    }
}

/** A nestmate only writes non-null values: when the whole nest is analyzed, the field is stable. */
class Issue949NestmateNonNullWriteOk {
    private List<String> list;

    protected Supplier<Object> set(List<String> l) {
        this.list = l;
        return () -> this.list.size();
    }

    class Resetter {
        void reset() {
            list = new ArrayList<>();
        }
    }
}

/** A VarHandle held in a local variable resets the field to null, so the field is not stable. */
class Issue949LocalVarHandleResetBug {
    private List<String> list;

    protected Supplier<Object> set(List<String> l) {
        this.list = l;
        return () -> this.list.size();
    }

    protected void reset() throws ReflectiveOperationException {
        VarHandle h = MethodHandles.lookup().findVarHandle(Issue949LocalVarHandleResetBug.class, "list", List.class);
        h.set(this, null);
    }
}

/** A VarHandle for a field whose name is not a constant may write any field of the class. */
class Issue949UnknownNameVarHandleBug {
    private List<String> list;

    protected Supplier<Object> set(List<String> l) {
        this.list = l;
        return () -> this.list.size();
    }

    protected void reset(String name) throws ReflectiveOperationException {
        VarHandle h = MethodHandles.lookup().findVarHandle(Issue949UnknownNameVarHandleBug.class, name, List.class);
        h.set(this, null);
    }
}

/** A VarHandle created for a class that is not a constant may write a field with this name in any class. */
class Issue949UnknownClassVarHandleBug {
    private List<String> list;

    protected Supplier<Object> set(List<String> l) {
        this.list = l;
        return () -> this.list.size();
    }

    protected void reset() throws ReflectiveOperationException {
        VarHandle h = MethodHandles.lookup().findVarHandle(getClass(), "list", List.class);
        h.set(this, null);
    }
}

/** The field is written in a finally block, which javac duplicates; every copy writes a non-null value. */
class Issue949FinallyWriteOk {
    private List<String> list;

    protected Supplier<Object> set(List<String> l) {
        try {
            System.out.println(l);
        } finally {
            this.list = l;
        }
        return () -> this.list.size();
    }
}

/** The field is written in a finally block, which javac duplicates; every copy writes a possibly null value. */
class Issue949FinallyNullWriteBug {
    private List<String> list;

    protected Supplier<Object> set(List<String> l) {
        this.list = l;
        return () -> this.list.size();
    }

    @CheckForNull
    protected List<String> find(boolean flag) {
        return flag ? new ArrayList<>() : null;
    }

    protected void refresh(boolean flag) {
        try {
            System.out.println(flag);
        } finally {
            this.list = find(flag);
        }
    }
}

/** A field obtained via reflection with a constant class and name may be written through the Field. */
class Issue949ReflectiveFieldSetBug {
    private List<String> list;

    protected Supplier<Object> set(List<String> l) {
        this.list = l;
        return () -> this.list.size();
    }

    protected void reset() throws ReflectiveOperationException {
        Issue949ReflectiveFieldSetBug.class.getDeclaredField("list").set(this, null);
    }
}

/** The Field is kept in a local variable and used later: it is recorded where it is obtained. */
class Issue949ReflectiveFieldLocalBug {
    private List<String> list;

    protected Supplier<Object> set(List<String> l) {
        this.list = l;
        return () -> this.list.size();
    }

    protected void reset() throws ReflectiveOperationException {
        Field f = Issue949ReflectiveFieldLocalBug.class.getDeclaredField("list");
        f.setAccessible(true);
        System.out.println("resetting");
        f.set(this, null);
    }
}

/** A Field obtained with a name that is not a constant may be any field of the class. */
class Issue949ReflectiveUnknownNameBug {
    private List<String> list;

    protected Supplier<Object> set(List<String> l) {
        this.list = l;
        return () -> this.list.size();
    }

    protected void reset(String name) throws ReflectiveOperationException {
        Issue949ReflectiveUnknownNameBug.class.getDeclaredField(name).set(this, null);
    }
}

/** Reflection on an unrelated class does not make the field of the lambda class unstable. */
class Issue949ReflectionOnOtherClassOk {
    private List<String> list;

    protected Supplier<Object> set(List<String> l) {
        this.list = l;
        return () -> this.list.size();
    }
}

class Issue949ReflectionOnOtherClassTarget {
    private List<String> list;

    protected void reset() throws ReflectiveOperationException {
        Issue949ReflectionOnOtherClassTarget.class.getDeclaredField("list").set(this, null);
    }

    protected List<String> getList() {
        return list;
    }
}
