package dev.swarmmobs.ai;

import java.util.List;
import java.util.function.Function;

/** Deterministic round-robin selection over the currently eligible dimensions. */
public final class SwarmDimensionRotationPolicy {
    public static <T> T next(
            List<T> candidates,
            String previousKey,
            Function<T, String> keyOf
    ) {
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        if (keyOf == null) {
            throw new IllegalArgumentException("keyOf must not be null");
        }

        int previousIndex = -1;
        if (previousKey != null) {
            for (int i = 0; i < candidates.size(); i++) {
                T candidate = candidates.get(i);
                if (candidate != null && previousKey.equals(keyOf.apply(candidate))) {
                    previousIndex = i;
                    break;
                }
            }
        }

        return candidates.get((previousIndex + 1) % candidates.size());
    }

    private SwarmDimensionRotationPolicy() {}
}
