package com.minecraftcitiesnetwork.directions.drive.bukkit;

import com.minecraftcitiesnetwork.directions.drive.RoadBlocks;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.util.BoundingBox;
import org.jetbrains.annotations.NotNull;

/** The blocks of a world as vehicles meet them: by collision shape. Never loads a chunk. */
record WorldBlocks(@NotNull World world) implements RoadBlocks {
    @Override
    public double height(int x, int y, int z) {
        if (!world.isChunkLoaded(x >> 4, z >> 4)) {
            return Double.NaN;
        }
        if (y < world.getMinHeight() || y >= world.getMaxHeight()) {
            return 0;
        }
        Block block = world.getBlockAt(x, y, z);
        Material type = block.getType();
        if (type.isAir()) {
            return 0;
        }
        if (type.isOccluding()) {
            return 1;
        }
        if (block.isPassable()) {
            return 0;
        }
        double height = 0;
        for (BoundingBox box : block.getCollisionShape().getBoundingBoxes()) {
            height = Math.max(height, box.getMaxY());
        }
        return height;
    }
}
