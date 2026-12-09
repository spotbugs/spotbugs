package overridableMethodCall;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.Serializable;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.function.Supplier;

public class DeferredLifecycleMethodReferences implements Cloneable, Serializable {
    private static final long serialVersionUID = 1L;
    private transient Predicate<String> deferredCheck;

    @Override
    public DeferredLifecycleMethodReferences clone() throws CloneNotSupportedException {
        DeferredLifecycleMethodReferences copy = (DeferredLifecycleMethodReferences) super.clone();
        Predicate<String> deferred = copy::checkLater;
        copy.deferredCheck = deferred.negate();
        Predicate<String> immediate = copy::checkNow;
        immediate.negate().test("");
        return copy;
    }

    private void readObject(ObjectInputStream stream) throws IOException, ClassNotFoundException {
        stream.defaultReadObject();
        Predicate<String> deferred = this::checkLater;
        deferredCheck = deferred.negate();
        Predicate<String> immediate = this::checkNow;
        immediate.negate().test("");
    }

    public boolean runDeferredCheck(String value) {
        return deferredCheck.test(value);
    }

    protected boolean checkLater(String value) {
        return value.isEmpty();
    }

    protected boolean checkNow(String value) {
        return value.isEmpty();
    }

    public static class EscapedReceiver implements Cloneable, Serializable {
        private static final long serialVersionUID = 1L;
        private transient Predicate<String> deferredCheck;

        @Override
        public EscapedReceiver clone() throws CloneNotSupportedException {
            EscapedReceiver copy = (EscapedReceiver) super.clone();
            Access access = new Access(Objects.requireNonNull(copy));
            copy.deferredCheck = ((Predicate<String>) copy::check).negate();
            access.checkNow();
            return copy;
        }

        private void readObject(ObjectInputStream stream) throws IOException, ClassNotFoundException {
            stream.defaultReadObject();
            Access access = new Access(this);
            deferredCheck = ((Predicate<String>) this::check).negate();
            access.checkNow();
        }

        protected boolean check(String value) {
            return value.isEmpty();
        }

        private static class Access {
            private final EscapedReceiver target;

            Access(EscapedReceiver target) {
                this.target = target;
            }

            void checkNow() {
                target.deferredCheck.test("");
            }
        }
    }

    public static class ReceiverCall implements Cloneable, Serializable {
        private static final long serialVersionUID = 1L;
        private static ReceiverCall published;
        private transient Predicate<String> deferredCheck;

        private void publish() {
            published = this;
        }

        private static void checkPublished() {
            published.deferredCheck.test("");
        }

        @Override
        public ReceiverCall clone() throws CloneNotSupportedException {
            ReceiverCall copy = (ReceiverCall) super.clone();
            copy.publish();
            copy.deferredCheck = ((Predicate<String>) copy::check).negate();
            checkPublished();
            return copy;
        }

        private void readObject(ObjectInputStream stream) throws IOException, ClassNotFoundException {
            stream.defaultReadObject();
            publish();
            deferredCheck = ((Predicate<String>) this::check).negate();
            checkPublished();
        }

        protected boolean check(String value) {
            return value.isEmpty();
        }
    }

    public static class CapturedReceiver implements Cloneable, Serializable {
        private static final long serialVersionUID = 1L;
        private static Supplier<CapturedReceiver> published;
        private transient Predicate<String> deferredCheck;

        private static void publish(Supplier<CapturedReceiver> supplier) {
            published = supplier;
        }

        private static void checkPublished() {
            published.get().deferredCheck.test("");
        }

        @Override
        public CapturedReceiver clone() throws CloneNotSupportedException {
            CapturedReceiver copy = (CapturedReceiver) super.clone();
            publish(() -> copy);
            copy.deferredCheck = ((Predicate<String>) copy::check).negate();
            checkPublished();
            return copy;
        }

        private void readObject(ObjectInputStream stream) throws IOException, ClassNotFoundException {
            stream.defaultReadObject();
            publish(() -> this);
            deferredCheck = ((Predicate<String>) this::check).negate();
            checkPublished();
        }

        protected boolean check(String value) {
            return value.isEmpty();
        }
    }

    public static class InvokedClosure implements Cloneable, Serializable {
        private static final long serialVersionUID = 1L;
        private transient Predicate<String> deferredCheck;

        @Override
        public InvokedClosure clone() throws CloneNotSupportedException {
            InvokedClosure copy = (InvokedClosure) super.clone();
            Supplier<InvokedClosure> holder = () -> copy;
            Access access = new Access(holder.get());
            copy.deferredCheck = ((Predicate<String>) copy::check).negate();
            access.checkNow();
            return copy;
        }

        private void readObject(ObjectInputStream stream) throws IOException, ClassNotFoundException {
            stream.defaultReadObject();
            Runnable runCheck = () -> deferredCheck.test("");
            deferredCheck = ((Predicate<String>) this::check).negate();
            runCheck.run();
        }

        protected boolean check(String value) {
            return value.isEmpty();
        }

        private static class Access {
            private final InvokedClosure target;

            Access(InvokedClosure target) {
                this.target = target;
            }

            void checkNow() {
                target.deferredCheck.test("");
            }
        }
    }

    public static class StoreOnly implements Cloneable, Serializable {
        private static final long serialVersionUID = 1L;
        private transient Predicate<String> deferredCheck;

        @Override
        public StoreOnly clone() throws CloneNotSupportedException {
            StoreOnly copy = (StoreOnly) super.clone();
            copy.deferredCheck = ((Predicate<String>) copy::check).negate();
            return copy;
        }

        private void readObject(ObjectInputStream stream) throws IOException, ClassNotFoundException {
            stream.defaultReadObject();
            deferredCheck = ((Predicate<String>) this::check).negate();
        }

        public boolean runDeferredCheck(String value) {
            return deferredCheck.test(value);
        }

        protected boolean check(String value) {
            return value.isEmpty();
        }
    }

    public static class ClassInitialization implements Cloneable, Serializable {
        private static final long serialVersionUID = 1L;
        private static Runnable published;
        private transient Predicate<String> deferredCheck;
        private transient boolean triggered;

        @Override
        public ClassInitialization clone() throws CloneNotSupportedException {
            ClassInitialization copy = (ClassInitialization) super.clone();
            published = () -> copy.deferredCheck.test("");
            copy.deferredCheck = ((Predicate<String>) copy::check).negate();
            copy.triggered = CloneTrigger.VALUE;
            return copy;
        }

        private void readObject(ObjectInputStream stream) throws IOException, ClassNotFoundException {
            stream.defaultReadObject();
            published = () -> deferredCheck.test("");
            deferredCheck = ((Predicate<String>) this::check).negate();
            triggered = ReadObjectTrigger.VALUE;
        }

        protected boolean check(String value) {
            return value.isEmpty();
        }

        private static boolean checkPublished() {
            published.run();
            return true;
        }

        private static class CloneTrigger {
            static final boolean VALUE = checkPublished();
        }

        private static class ReadObjectTrigger {
            static final boolean VALUE = checkPublished();
        }
    }
}
