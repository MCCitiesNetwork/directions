package com.minecraftcitiesnetwork.directions.model;

import org.jetbrains.annotations.NotNull;
import java.util.List;

public record RouteResult(@NotNull List<String> pathNodes, double totalCost) {
}
