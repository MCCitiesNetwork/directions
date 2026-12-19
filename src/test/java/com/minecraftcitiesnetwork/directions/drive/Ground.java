package com.minecraftcitiesnetwork.directions.drive;

import com.minecraftcitiesnetwork.directions.walk.coarse.ChunkKeys;
import com.minecraftcitiesnetwork.directions.walk.coarse.CoarseGraph;
import com.minecraftcitiesnetwork.directions.walk.coarse.CoarseNode;
import com.minecraftcitiesnetwork.directions.walk.coarse.ComponentId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A walking graph of named areas, each the connected ground of one chunk. */
final class Ground {
    private final Map<String, ComponentId> ids = new HashMap<>();
    private final Map<String, Set<ComponentId>> edges = new HashMap<>();

    Ground area(String name, int x, int y, int z) {
        ids.put(name, new ComponentId(x >> 4, z >> 4, x, y, z));
        edges.put(name, new HashSet<>());
        return this;
    }

    Ground join(String a, String b) {
        edges.get(a).add(ids.get(b));
        edges.get(b).add(ids.get(a));
        return this;
    }

    /** Five joined areas along a north-south street: name0 to name4. */
    Ground street(String name, int x) {
        for (int i = 0; i < 5; i++) {
            area(name + i, x, 65, i * 16 + 8);
            if (i > 0) join(name + (i - 1), name + i);
        }
        return this;
    }

    CoarseGraph build() {
        Map<Long, List<CoarseNode>> chunks = new HashMap<>();
        ids.forEach((name, id) -> chunks.computeIfAbsent(ChunkKeys.key(id.chunkX(), id.chunkZ()), k -> new ArrayList<>())
                .add(new CoarseNode(id, id.y(), id.y() + 1, List.copyOf(edges.get(name)))));
        return CoarseGraph.of(chunks);
    }
}
