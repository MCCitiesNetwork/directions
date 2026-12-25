package com.minecraftcitiesnetwork.directions.drive;

import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;

/**
 * How high a block's collision reaches, from its name and its state as a world save has them, the way
 * {@code WorldBlocks} has it from the server. This has no server, so it goes by name: a few kinds have their own
 * heights, what is walked through is 0, and everything else is a whole block.
 */
final class BlockHeights {
    /** Walked through: plants, torches, signs, rails and the like. */
    private static final Pattern PASSABLE = Pattern.compile("air$|water$|lava$|bubble_column|grass$|fern$|flower"
            + "|tulip|poppy|dandelion|orchid|allium|bluet|daisy|lily|cornflower|rose$|peony|lilac|sunflower|sapling"
            + "|torch|button|pressure_plate|sign$|banner$|rail$|redstone_wire|tripwire|lever|vine|sugar_cane"
            + "|_bush$|^bush$|mushroom$|fungus$|roots$|sprouts|coral$|coral_fan$|kelp|seagrass|^light$|structure_void"
            + "|ladder|string|wheat$|carrots|potatoes|beetroots|glow_lichen|leaf_litter|petals|wildflowers"
            + "|eyeblossom|hanging_moss|cobweb|crop$|stem$|fire$|frogspawn|spore_blossom|propagule|portal$"
            + "|end_gateway|powder_snow|sculk_vein|dripleaf_stem|small_dripleaf|nether_wart$|bulb$");
    /** Whole blocks whose names look like something walked through. */
    private static final Set<String> WHOLE = Set.of("mushroom_stem", "crimson_stem", "warped_stem",
            "stripped_crimson_stem", "stripped_warped_stem", "mangrove_roots", "muddy_mangrove_roots",
            "copper_bulb", "exposed_copper_bulb", "weathered_copper_bulb", "oxidized_copper_bulb", "waxed_copper_bulb",
            "waxed_exposed_copper_bulb", "waxed_weathered_copper_bulb", "waxed_oxidized_copper_bulb");
    private static final double CARPET = 1 / 16.0;
    private static final double TRAPDOOR = 3 / 16.0;
    private static final double SNOW_LAYER = 1 / 8.0;
    private static final double FENCE = 1.5;
    private static final double HALF = 0.5;
    private static final Map<String, Double> OWN = Map.ofEntries(Map.entry("flower_pot", 0.375),
            Map.entry("lantern", 0.5625), Map.entry("soul_lantern", 0.5625), Map.entry("cake", 0.5),
            Map.entry("daylight_detector", 0.375), Map.entry("stonecutter", 0.5625), Map.entry("chest", 0.875),
            Map.entry("trapped_chest", 0.875), Map.entry("ender_chest", 0.875), Map.entry("enchanting_table", 0.75),
            Map.entry("farmland", 0.9375), Map.entry("dirt_path", 0.9375), Map.entry("soul_sand", 0.875),
            Map.entry("mud", 0.875), Map.entry("honey_block", 0.9375), Map.entry("end_portal_frame", 0.8125));

    private BlockHeights() {
    }

    /** @param name with its namespace, as {@code minecraft:stone} */
    static double of(@NotNull String name, @NotNull Map<String, String> state) {
        String n = name.substring(name.indexOf(':') + 1);
        if (n.endsWith("_slab")) {
            // The bottom slab is the default state, which a save gives by name alone.
            return state.getOrDefault("type", "bottom").equals("bottom") ? HALF : 1;
        }
        if (n.endsWith("trapdoor")) {
            boolean lying = state.getOrDefault("open", "false").equals("false");
            return lying && state.getOrDefault("half", "bottom").equals("bottom") ? TRAPDOOR : 1;
        }
        if (n.endsWith("_carpet")) {
            return CARPET;
        }
        if (n.equals("snow")) {
            return (Integer.parseInt(state.getOrDefault("layers", "1")) - 1) * SNOW_LAYER;
        }
        if (n.endsWith("_fence_gate")) {
            return state.getOrDefault("open", "false").equals("true") ? 0 : FENCE;
        }
        if (n.endsWith("_fence") || n.endsWith("_wall")) {
            return FENCE;
        }
        if (n.endsWith("_bed") || n.endsWith("_head") || n.endsWith("_skull")) {
            return n.endsWith("_bed") ? 0.5625 : HALF;
        }
        if (OWN.containsKey(n)) {
            return OWN.get(n);
        }
        if (WHOLE.contains(n) || n.endsWith("_block")) {
            return 1;
        }
        return PASSABLE.matcher(n).find() ? 0 : 1;
    }
}
