import java.time.Duration;

public class SleepWithLockDuration {
    boolean ready;

    void sleepWithDuration() throws InterruptedException {
        synchronized (this) {
            while (!ready) {
                Thread.sleep(Duration.ofSeconds(1));
            }
        }
    }
}
