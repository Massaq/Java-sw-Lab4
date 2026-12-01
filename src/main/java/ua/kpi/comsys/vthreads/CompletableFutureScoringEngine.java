package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/**
 * Approach 2: Asynchronous non-blocking reactive pipeline using CompletableFuture.supplyAsync() & allOf().
 */
public class CompletableFutureScoringEngine implements FinancialScoringEngine {

    private final CreditAgencyClient agencyClient;

    public CompletableFutureScoringEngine() {
        this(new CreditAgencyClient());
    }

    public CompletableFutureScoringEngine(CreditAgencyClient agencyClient) {
        if (agencyClient == null) {
            throw new IllegalArgumentException("agencyClient must not be null");
        }
        this.agencyClient = agencyClient;
    }

    public CompletableFuture<ScoringVerdict> evaluateRequestAsync(CreditRequest request) {
        ScoringSupport.validate(request);
        long startNanos = System.nanoTime();

        List<CompletableFuture<RiskScore>> futures = CreditAgencyClient.AGENCIES.stream()
                .map(agency -> {
                    long delayMs = agencyClient.nextDelayMs();
                    Executor delayedExecutor = delayMs > 0
                            ? CompletableFuture.delayedExecutor(delayMs, TimeUnit.MILLISECONDS)
                            : CompletableFuture::runAsync;
                    return CompletableFuture.supplyAsync(
                            () -> agencyClient.generateScore(agency),
                            delayedExecutor
                    );
                })
                .toList();

        return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                .thenApply(ignored -> {
                    List<RiskScore> scores = futures.stream()
                            .map(CompletableFuture::join)
                            .toList();
                    return ScoringSupport.buildVerdict(request, scores, startNanos);
                });
    }

    @Override
    public ScoringVerdict evaluateRequest(CreditRequest request) {
        try {
            return evaluateRequestAsync(request).join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof IllegalArgumentException iae) {
                throw iae;
            }
            throw new IllegalStateException("Async scoring pipeline failed", e.getCause());
        }
    }
}
