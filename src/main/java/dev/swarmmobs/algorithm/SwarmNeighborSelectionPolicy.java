package dev.swarmmobs.algorithm;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Selects movement and communication peers from one neighborhood scan.
 *
 * A stable bounded top-k pass retains only the nearest capped candidates.
 * This avoids copying and sorting a potentially large dense-world candidate
 * list while preserving the independent radius/cap semantics of both channels.
 */
public final class SwarmNeighborSelectionPolicy {
    public record Selection<T>(List<T> movement, List<T> communication) {}

    @SuppressWarnings("unchecked")
    public static <T> Selection<T> select(
            List<T> candidates,
            ToDoubleFunction<T> distanceSquared,
            double movementRadius,
            double communicationRadius,
            int maxNeighbors,
            boolean communicationEnabled
    ) {
        int cap = Math.max(0, maxNeighbors);
        if (cap == 0 || candidates == null || candidates.isEmpty()) {
            return new Selection<>(List.of(), List.of());
        }

        Object[] nearest = new Object[cap];
        double[] nearestDistances = new double[cap];
        int nearestCount = 0;

        for (T candidate : candidates) {
            if (candidate == null) continue;
            double distance = distanceSquared.applyAsDouble(candidate);
            if (!Double.isFinite(distance) || distance < 0.0) continue;

            // Insert after equal distances to preserve stable input ordering.
            int insertion = 0;
            while (insertion < nearestCount
                    && nearestDistances[insertion] <= distance) {
                insertion++;
            }
            if (insertion >= cap) continue;

            int nextCount = Math.min(cap, nearestCount + 1);
            for (int index = nextCount - 1; index > insertion; index--) {
                nearest[index] = nearest[index - 1];
                nearestDistances[index] = nearestDistances[index - 1];
            }
            nearest[insertion] = candidate;
            nearestDistances[insertion] = distance;
            nearestCount = nextCount;
        }

        double movementRange = Math.max(0.0, movementRadius);
        double movementRangeSquared = movementRange * movementRange;
        double communicationRange = Math.max(0.0, communicationRadius);
        double communicationRangeSquared = communicationRange * communicationRange;

        List<T> movement = new ArrayList<>(nearestCount);
        List<T> communication = communicationEnabled
                ? new ArrayList<>(nearestCount)
                : List.of();

        for (int index = 0; index < nearestCount; index++) {
            T candidate = (T) nearest[index];
            double distance = nearestDistances[index];
            if (distance <= movementRangeSquared) movement.add(candidate);
            if (communicationEnabled && distance <= communicationRangeSquared) {
                communication.add(candidate);
            }
        }

        return new Selection<>(
                List.copyOf(movement),
                communicationEnabled ? List.copyOf(communication) : List.of()
        );
    }

    private SwarmNeighborSelectionPolicy() {}
}
