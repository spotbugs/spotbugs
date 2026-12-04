package ghIssues.issue949;
import java.util.List;
import java.util.function.Supplier;

public class Issue949{
    private List<String> availableRestrictions;

        private void log(String msg, Supplier<Object> a, Supplier<Object> b) {
            System.out.println(msg + a.get() + b.get());
        }

        protected void doSetAvailableRestrictions(List<String> availableRestrictions) {
            this.availableRestrictions = availableRestrictions;
                log("Got {} restriction{} injected",
                    () -> this.availableRestrictions.size(),
                    () -> this.availableRestrictions.size() == 1 ? "" : 's');
        }

        protected void setDirect(List<String> restrictions) {
            this.availableRestrictions = restrictions;
            System.out.println(this.availableRestrictions.size());
        }
}
