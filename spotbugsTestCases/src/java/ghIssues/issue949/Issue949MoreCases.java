package ghIssues.issue949;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * More lambda variants for issue 949: nested classes, anonymous classes, method references, constructors. Classes named
 * {@code ...Ok} must not report UWF_FIELD_NOT_INITIALIZED_IN_CONSTRUCTOR, classes named {@code ...Bug} must report it.
 */
class Issue949InnerReceiverBug {
    void log(Supplier<Object> s) {
        System.out.println(s.get());
    }

    /** The lambda reads the field of an Inner instance, not of its own receiver. */
    protected void set(Inner inner, List<String> l) {
        inner.list = l;
        log(() -> inner.list.size());
    }

    class Inner {
        private List<String> list;
    }
}

class Issue949StaticNestedReceiverBug {
    void log(Supplier<Object> s) {
        System.out.println(s.get());
    }

    /** The lambda reads the field of a Nested instance, not of its own receiver. */
    protected void set(Nested nested, List<String> l) {
        nested.list = l;
        log(() -> nested.list.size());
    }

    static class Nested {
        private List<String> list;
    }
}

class Issue949OuterFieldFromInnerBug {
    private List<String> list;

    void log(Supplier<Object> s) {
        System.out.println(s.get());
    }

    protected void set(List<String> l) {
        this.list = l;
    }

    class Inner {
        /** The receiver of the read is Outer.this, not the receiver of the lambda (the Inner instance). */
        void run() {
            log(() -> Issue949OuterFieldFromInnerBug.this.list.size());
        }
    }
}

class Issue949InnerOwnFieldOk {
    class Inner {
        private List<String> list;

        void log(Supplier<Object> s) {
            System.out.println(s.get());
        }

        protected void set(List<String> l) {
            this.list = l;
            log(() -> this.list.size());
        }
    }
}

class Issue949StaticNestedOwnFieldOk {
    static class Nested {
        private List<String> list;

        void log(Supplier<Object> s) {
            System.out.println(s.get());
        }

        protected void set(List<String> l) {
            this.list = l;
            log(() -> this.list.size());
        }
    }
}

class Issue949AnonymousClassBug {
    private List<String> list;

    void log(Supplier<Object> s) {
        System.out.println(s.get());
    }

    protected void set(List<String> l) {
        this.list = l;
        log(new Supplier<Object>() {
            @Override
            public Object get() {
                return list.size();
            }
        });
    }
}

class Issue949MethodReferenceBug {
    private List<String> list;

    void log(Supplier<Object> s) {
        System.out.println(s.get());
    }

    protected Object size() {
        return list.size();
    }

    protected void set(List<String> l) {
        this.list = l;
        log(this::size);
    }
}

class Issue949LambdaInConstructorOk {
    private List<String> list;

    Issue949LambdaInConstructorOk(List<String> l) {
        this.list = l;
        log(() -> this.list.size());
    }

    void log(Supplier<Object> s) {
        System.out.println(s.get());
    }

    protected void reset() {
        this.list = new ArrayList<>();
    }
}

class Issue949TwoLambdasBug {
    private List<String> list;

    void log(Supplier<Object> s) {
        System.out.println(s.get());
    }

    protected void set(List<String> l) {
        Supplier<Object> before = () -> this.list.size();
        this.list = l;
        log(before);
        log(() -> this.list.size());
    }
}

class Issue949NullCheckBeforeLambdaBug {
    private List<String> list;

    void log(Supplier<Object> s) {
        System.out.println(s.get());
    }

    protected void setList(List<String> l) {
        this.list = l;
    }

    protected void print() {
        if (list != null) {
            log(() -> list.size());
        }
    }
}

/**
 * The field is reset to the value of another field, whose nullness is unknown (it is only written with a parameter and
 * may still be uninitialized): the copy may be null, so the field is not stable.
 */
class Issue949CopyFromOtherFieldBug {
    private List<String> list;

    private List<String> backup;

    protected Supplier<Object> set(List<String> l) {
        this.list = l;
        return () -> this.list.size();
    }

    protected void setBackup(List<String> b) {
        this.backup = b;
    }

    protected void restore() {
        this.list = this.backup;
    }
}

/**
 * The field is reset to the value of another field of unknown nullness, but only after a null check: the copy is not
 * null, so the field is stable.
 */
class Issue949CheckedCopyFromOtherFieldOk {
    private List<String> list;

    private List<String> backup;

    protected Supplier<Object> set(List<String> l) {
        this.list = l;
        return () -> this.list.size();
    }

    protected void setBackup(List<String> b) {
        this.backup = b;
    }

    protected void restore() {
        List<String> saved = backup;
        if (saved != null) {
            this.list = saved;
        }
    }
}
