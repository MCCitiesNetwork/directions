package com.minecraftcitiesnetwork.directions.navigation;

import org.bukkit.Bukkit;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.UUID;
import java.util.function.Predicate;

/** Tells Bedrock players, who join through Geyser and Floodgate, apart from Java players. */
final class BedrockPlayers {
    private BedrockPlayers() {
    }

    /** Matches Bedrock players' UUIDs; matches nobody when Floodgate is not installed. */
    static Predicate<UUID> detect() {
        if (!Bukkit.getPluginManager().isPluginEnabled("floodgate")) {
            return id -> false;
        }
        return Floodgate.bedrockPlayers();
    }

    /** Only loaded once Floodgate is known to be present, so its classes are never needed without it. */
    private static final class Floodgate {
        static Predicate<UUID> bedrockPlayers() {
            FloodgateApi api = FloodgateApi.getInstance();
            return api::isFloodgatePlayer;
        }
    }
}
