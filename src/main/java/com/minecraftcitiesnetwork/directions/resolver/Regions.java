package com.minecraftcitiesnetwork.directions.resolver;

import com.minecraftcitiesnetwork.directions.config.DirectionsSettingsParser.Place;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/** WorldGuard's regions. Main thread. */
public final class Regions {
    private Regions() {
    }

    /** Null when WorldGuard does not look after this world. */
    public static @Nullable RegionManager in(@NotNull World world) {
        return WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(world));
    }

    public static boolean contains(@NotNull RegionManager regions, @NotNull String id, @NotNull Location at) {
        return regions.getApplicableRegions(BukkitAdapter.asBlockVector(at)).getRegions().stream()
                .anyMatch(region -> region.getId().equalsIgnoreCase(id));
    }

    /** The ids of this world's regions that start with {@code prefix}, which is in lower case. Sorted. */
    public static @NotNull List<String> startingWith(@NotNull World world, @NotNull String prefix) {
        RegionManager regions = in(world);
        return regions == null ? List.of() : regions.getRegions().keySet().stream()
                .filter(id -> id.toLowerCase(Locale.ROOT).startsWith(prefix))
                .sorted()
                .toList();
    }

    /** The middle of the region with this id, in the first world that has one. */
    public static @Nullable Place find(@NotNull String id) {
        for (World world : Bukkit.getWorlds()) {
            RegionManager regions = in(world);
            ProtectedRegion region = regions == null ? null : regions.getRegion(id);
            if (region != null) {
                BlockVector3 min = region.getMinimumPoint();
                BlockVector3 max = region.getMaximumPoint();
                return new Place(world.getName(), (min.x() + max.x()) / 2.0, (min.z() + max.z()) / 2.0);
            }
        }
        return null;
    }
}
