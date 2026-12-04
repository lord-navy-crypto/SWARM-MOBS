package dev.swarmmobs.ai;

import dev.swarmmobs.ai.ollama.OllamaStrategyProvider;
import dev.swarmmobs.config.SwarmConfig;
import net.minecraft.server.level.ServerLevel;

import java.util.OptionalLong;
import java.util.concurrent.CompletableFuture;

public final class SwarmAiShadowService {
    private static final SwarmAiRequestGate REQUEST_GATE = new SwarmAiRequestGate();

    public static CompletableFuture<SwarmStrategyDecision> request(ServerLevel level) {
        return requestInternal(level, false);
    }

    public static CompletableFuture<SwarmStrategyDecision> requestActive(ServerLevel level) {
        if (!SwarmConfig.EXTERNAL_AI_ACTIVE_ENABLED.get()) {
            return CompletableFuture.failedFuture(
                    new IllegalStateException("Active AI strategy is disabled.")
            );
        }
        return requestInternal(level, true);
    }

    private static CompletableFuture<SwarmStrategyDecision> requestInternal(
            ServerLevel level,
            boolean applyActive
    ) {
        if (!SwarmConfig.EXTERNAL_AI_ENABLED.get()) {
            var fallback = SwarmStrategyDecision.baseline(
                    "deterministic-fallback",
                    "Local AI is disabled; deterministic gameplay remains active."
            );
            SwarmAiShadowState.complete(
                    SwarmAiShadowState.begin(level.getGameTime()),
                    fallback,
                    0L
            );
            return CompletableFuture.completedFuture(fallback);
        }

        OptionalLong requestGeneration = REQUEST_GATE.tryBegin();
        if (requestGeneration.isEmpty()) {
            return CompletableFuture.failedFuture(
                    new IllegalStateException("A shadow AI request is already in flight.")
            );
        }
        long generation = requestGeneration.getAsLong();

        long sequence = SwarmAiShadowState.begin(level.getGameTime());
        long startedNanos = System.nanoTime();
        CompletableFuture<SwarmStrategyDecision> future;

        try {
            SwarmStrategyRequest request = SwarmStrategyRequestFactory.from(level);
            future = OllamaStrategyProvider.INSTANCE.decide(request);
        } catch (RuntimeException exception) {
            if (REQUEST_GATE.isCurrent(generation)) {
                SwarmAiShadowState.fail(sequence, exception, 0L);
            }
            REQUEST_GATE.finish(generation);
            return CompletableFuture.failedFuture(exception);
        }

        future.whenComplete((decision, error) -> {
            long latencyMs = Math.max(0L, (System.nanoTime() - startedNanos) / 1_000_000L);
            Runnable applyResult = () -> {
                // The integrated or dedicated server may have stopped while
                // inference was running. Never apply an old world's result
                // to a newly opened world or let it release a newer request.
                if (!REQUEST_GATE.isCurrent(generation)) {
                    return;
                }
                try {
                    if (error != null) {
                        SwarmAiShadowState.fail(sequence, error, latencyMs);
                    } else {
                        SwarmAiShadowState.complete(sequence, decision, latencyMs);
                        if (applyActive
                                && SwarmAiControlPolicy.mayApplyActiveStrategy(
                                        SwarmConfig.EXTERNAL_AI_ENABLED.get(),
                                        SwarmConfig.EXTERNAL_AI_ACTIVE_ENABLED.get()
                                )) {
                            SwarmAiActiveState.consider(
                                    level.dimension().location().toString(),
                                    decision,
                                    level.getGameTime(),
                                    SwarmConfig.EXTERNAL_AI_ACTIVE_TTL_TICKS.get(),
                                    SwarmConfig.EXTERNAL_AI_ACTIVE_MIN_HOLD_TICKS.get()
                            );
                        }
                    }
                } finally {
                    REQUEST_GATE.finish(generation);
                }
            };

            try {
                level.getServer().execute(applyResult);
            } catch (RuntimeException serverStopping) {
                // Reset is also performed by the server lifecycle listener.
                // Token-aware finish is safe if a newer world already started.
                REQUEST_GATE.finish(generation);
            }
        });

        return future;
    }

    public static boolean requestInFlight() {
        return REQUEST_GATE.isInFlight();
    }

    public static void reset() {
        REQUEST_GATE.reset();
        SwarmAiShadowState.reset();
    }

    private SwarmAiShadowService() {}
}
