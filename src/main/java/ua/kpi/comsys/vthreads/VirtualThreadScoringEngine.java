package ua.kpi.comsys.vthreads;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Approach 3: Modern Java 25 Virtual Threads using Executors.newVirtualThreadPerTaskExecutor().
 */
public class VirtualThreadScoringEngine implements FinancialScoringEngine {

    private final CreditAgencyClient agencyClient;

    public VirtualThreadScoringEngine() {
        this(new CreditAgencyClient());
    }

    public VirtualThreadScoringEngine(CreditAgencyClient agencyClient) {
        if (agencyClient == null) {
            throw new IllegalArgumentException("agencyClient must not be null");
        }
        this.agencyClient = agencyClient;
    }

    @Override
    public ScoringVerdict evaluateRequest(CreditRequest request) {
        ScoringSupport.validate(request);
        long startNanos = System.nanoTime();

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<RiskScore>> futures = new ArrayList<>(CreditAgencyClient.AGENCIES.size());
            for (String agency : CreditAgencyClient.AGENCIES) {
                futures.add(executor.submit(() -> agencyClient.fetchBlocking(agency, request)));
            }

            List<RiskScore> scores = new ArrayList<>(futures.size());
            for (Future<RiskScore> future : futures) {
                scores.add(future.get());
            }

            return ScoringSupport.buildVerdict(request, scores, startNanos);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Virtual thread scoring interrupted", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Agency I/O failure on virtual thread", e.getCause());
        }
    }
}
