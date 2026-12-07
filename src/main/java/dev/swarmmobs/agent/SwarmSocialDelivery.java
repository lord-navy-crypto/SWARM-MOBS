package dev.swarmmobs.agent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;

/** Bounded, stable cross-species delivery of shared game encounter messages. */
public final class SwarmSocialDelivery {
    public static <T, K> List<T> balanced(List<T> ordered, Function<T, K> species, int limit) {
        return balanced(ordered, species, limit, 0);
    }

    public static <T, K> List<T> balanced(List<T> ordered, Function<T, K> species, int limit, long round) {
        if (limit <= 0) return List.of();
        var groups = new LinkedHashMap<K, java.util.ArrayDeque<T>>();
        for (T member : ordered) {
            groups.computeIfAbsent(species.apply(member), key -> new java.util.ArrayDeque<>()).add(member);
        }
        // Rotate each species independently so distant members are not permanently skipped.
        for (var group : groups.values()) {
            int offset = Math.floorMod(round, group.size());
            for (int i = 0; i < offset; i++) group.addLast(group.removeFirst());
        }
        // When the budget is smaller than the species count, rotate species too.
        if (groups.size() > limit) {
            var keys = new ArrayList<>(groups.keySet());
            java.util.Collections.rotate(keys, -Math.floorMod(round, keys.size()));
            var rotated = new LinkedHashMap<K, java.util.ArrayDeque<T>>();
            for (K key : keys) rotated.put(key, groups.get(key));
            groups = rotated;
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
