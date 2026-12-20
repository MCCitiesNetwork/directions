package com.minecraftcitiesnetwork.directions.model;

import org.jetbrains.annotations.NotNull;
import java.util.List;

public record Line(@NotNull String id, @NotNull String type, @NotNull CostModel costModel,
        @NotNull List<String> stops) {
}
