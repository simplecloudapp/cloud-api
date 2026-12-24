package app.simplecloud.api.internal.nats;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Records what a class logs at the levels a server owner sees, as "LEVEL: message". */
final class RecordedLog extends Handler implements AutoCloseable {

    private final Logger logger;
    private final List<String> records = new CopyOnWriteArrayList<>();

    private RecordedLog(Logger logger) {
        this.logger = logger;
    }

    static RecordedLog of(Class<?> loggingClass) {
        RecordedLog log = new RecordedLog(Logger.getLogger(loggingClass.getName()));
        log.logger.addHandler(log);
        return log;
    }

    List<String> getRecords() {
        return records;
    }

    void awaitRecord(String prefix) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (records.stream().noneMatch(record -> record.startsWith(prefix))) {
            assertTrue(System.nanoTime() < deadline, "not logged; found only " + records);
            Thread.sleep(10);
        }
    }

    @Override
    public void publish(LogRecord record) {
        records.add(record.getLevel() + ": " + record.getMessage());
    }

    @Override
    public void flush() {
    }

    @Override
    public void close() {
        logger.removeHandler(this);
    }
}
