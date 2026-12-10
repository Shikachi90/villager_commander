package br.com.fabiano.villagecommander.world;

import net.minecraft.init.Blocks;
import net.minecraft.block.Block;
import net.minecraftforge.common.config.Configuration;
import java.io.File;

/** Server configuration: weights are relative, not percentages. */
public final class MineConfig {
    private MineConfig() { }
    public static int cycleTicks = 1200;
    public static final Block[] OUTPUTS = { Blocks.STONE, Blocks.COAL_ORE, Blocks.IRON_ORE,
            Blocks.GOLD_ORE, Blocks.DIAMOND_ORE, Blocks.EMERALD_ORE };
    public static int[] weights = { 48, 30, 16, 4, 1, 1 };

    public static void load(File directory) {
        Configuration config = new Configuration(new File(directory, "villagecommander-mine.cfg"));
        config.load();
        cycleTicks = config.getInt("cycleTicks", "mine", 1200, 200, 24000,
                "Delay between resource batches, in server ticks (20 ticks = 1 second).");
        String[] names = { "stone", "coal", "iron", "gold", "diamond", "emerald" };
        for (int i = 0; i < names.length; i++)
            weights[i] = config.getInt(names[i], "weights", weights[i], 0, 10000,
                    "Relative chance for this resource in each of 4-8 nodes per batch.");
        if (config.hasChanged()) config.save();
    }

    public static Block roll(java.util.Random random) {
        int sum = 0;
        for (int value : weights) sum += value;
        if (sum <= 0) return Blocks.STONE;
        int draw = random.nextInt(sum);
        for (int i = 0; i < weights.length; i++) {
            draw -= weights[i];
            if (draw < 0) return OUTPUTS[i];
        }
        return Blocks.STONE;
    }
}
