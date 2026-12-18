package ee.microstack.starter.web.logging;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import lombok.extern.slf4j.Slf4j;

/** Runs HTTP log sanitization and formatting away from servlet request threads. */
@Slf4j
public final class HttpLogDispatcher implements AutoCloseable {
    private final AtomicLong droppedEvents = new AtomicLong();
    private final ThreadPoolExecutor executor =
            new ThreadPoolExecutor(
                    1,
                    1,
                    0,
                    TimeUnit.MILLISECONDS,
                    new ArrayBlockingQueue<>(1024),
                    task -> {
                        Thread thread = new Thread(task, "http-log-worker");
                        thread.setDaemon(true);
                        return thread;
                    },
                    (task, pool) -> {
                        if (droppedEvents.incrementAndGet() == 1) {
                            log.warn("HTTP log queue is full; log events are being dropped");
                        }
                    });

    public HttpLogDispatcher() {
        executor.prestartCoreThread();
    }

    public void submit(Runnable logTask) {
        executor.execute(logTask);
    }

    public long droppedEventCount() {
        return droppedEvents.get();
    }

    boolean awaitIdle(long timeout, TimeUnit unit) throws InterruptedException {
        CountDownLatch barrier = new CountDownLatch(1);
        try {
            executor.execute(barrier::countDown);
            return barrier.await(timeout, unit);
        } catch (java.util.concurrent.RejectedExecutionException exception) {
            return false;
        }
    }

    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException exception) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
