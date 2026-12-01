package ua.kpi.comsys.vthreads;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Approach 1: Classic platform thread pool based on ThreadPoolExecutor.
 */
public class ThreadPoolScoringEngine implements FinancialScoringEngine, AutoCloseable {

    private final ThreadPoolExecutor executor;
    private final CreditAgencyClient agencyClient;

    public ThreadPoolScoringEngine() {
        this(10, new CreditAgencyClient());
    }

    public ThreadPoolScoringEngine(int poolSize, CreditAgencyClient agencyClient) {
        if (poolSize <= 0) {
            throw new IllegalArgumentException("poolSize must be positive");
        }
        if (agencyClient == null) {
            throw new IllegalArgumentException("agencyClient must not be null");
        }
        this.executor = new ThreadPoolExecutor(
                poolSize,
                poolSize,
                0L,
                TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>()
        );
        this.agencyClient = agencyClient;
    }

    @Override
    public ScoringVerdict evaluateRequest(CreditRequest request) {
        ScoringSupport.validate(request);
        long startNanos = System.nanoTime();

        List<Future<RiskScore>> futures = new ArrayList<>(CreditAgencyClient.AGENCIES.size());
        for (String agency : CreditAgencyClient.AGENCIES) {
            futures.add(executor.submit(() -> agencyClient.fetchBlocking(agency, request)));
        }

        List<RiskScore> scores = new ArrayList<>(futures.size());
        for (Future<RiskScore> future : futures) {
            try {
                scores.add(future.get());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Scoring interrupted during agency call", e);
            } catch (ExecutionException e) {
                throw new IllegalStateException("Agency I/O failure during scoring", e.getCause());
            }
        }

        return ScoringSupport.buildVerdict(request, scores, startNanos);
    }

    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
