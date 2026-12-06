package dev.swarmmobs.agent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;

/** Bounded, stable cross-species delivery of shared game encounter messages. */
public final class SwarmSocialDelivery {
    public static <T, K> List<T> balanced(List<T> ordered, Function<T, K> species, int limit) {
        if (limit <= 0) return List.of();
        var groups = new LinkedHashMap<K, java.util.ArrayDeque<T>>();
        for (T member : ordered) {
            groups.computeIfAbsent(species.apply(member), key -> new java.util.ArrayDeque<>()).add(member);
        }
        var result = new ArrayList<T>();
        while (result.size() < limit && !groups.isEmpty()) {
            var iterator = groups.values().iterator();
            while (iterator.hasNext() && result.size() < limit) {
                var group = iterator.next();
                result.add(group.removeFirst());
                if (group.isEmpty()) iterator.remove();
            }
        }
        return List.copyOf(result);
    }
    private SwarmSocialDelivery() {}
}
