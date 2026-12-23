package com.nibe.meeting.rag;

import com.nibe.meeting.rag.SearchIndex.Hit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Combines several result lists (reciprocal rank fusion). Only the ranks count, because the scores of a search by
 * meaning and of a search by words cannot be compared.
 */
final class RankFusion {

    /** The usual value. It keeps a single first place from beating two good places. */
    private static final int K = 60;

    private record Key(UUID versionId, int firstLine) {
    }

    private RankFusion() {
    }

    static List<Hit> fuse(List<List<Hit>> results) {
        Map<Key, Hit> hits = new LinkedHashMap<>();
        Map<Key, Double> scores = new HashMap<>();
        for (List<Hit> result : results) {
            for (int rank = 0; rank < result.size(); rank++) {
                Key key = new Key(result.get(rank).versionId(), result.get(rank).firstLine());
                hits.putIfAbsent(key, result.get(rank));
                scores.merge(key, 1.0 / (K + rank + 1), Double::sum);
            }
        }
        return hits.entrySet().stream()
                .sorted(Comparator.comparingDouble(e -> -scores.get(e.getKey())))
                .map(Map.Entry::getValue).toList();
    }
}
