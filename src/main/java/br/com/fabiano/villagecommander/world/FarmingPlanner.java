package br.com.fabiano.villagecommander.world;

import br.com.fabiano.villagecommander.entity.WorkerTask;
import net.minecraft.block.Block;
import net.minecraft.block.BlockCrops;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.init.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** Only produces one task at a time; ripe crops take priority over planting. */
public final class FarmingPlanner {
    private FarmingPlanner() { }

    public static WorkerTask next(World world, VillageData village, BlockPos workplace) {
        for (int pass = 0; pass < 4; pass++) for (BlockPos base : village.fields()) {
            if (!base.equals(workplace)) continue;
            boolean authored = village.isAuthoredSite(base);
            int first = authored ? 0 : 1, last = authored ? 4 : 5;
            int middle = authored ? 2 : 3;
            for (int dx = first; dx <= last; dx++) for (int dz = first; dz <= last; dz++) {
                if (dx == middle && dz == middle) continue; // Irrigation source.
                BlockPos crop = base.add(dx, authored ? 1 : 0, dz);
                if (!world.isBlockLoaded(crop) || !world.isBlockLoaded(crop.down()) || village.farmAssigned(world, crop)) continue;
                IBlockState soil = world.getBlockState(crop.down());
                IBlockState planted = world.getBlockState(crop);
                Block soilBlock = soil.getBlock();
                Block block = planted.getBlock();
                if (pass == 0 && block instanceof BlockCrops
                        && ((BlockCrops) block).isMaxAge(planted))
                    return new WorkerTask(WorkerTask.Kind.FARM_HARVEST, crop, base);
                if (pass == 1 && (soilBlock == Blocks.GRASS || soilBlock == Blocks.DIRT)
                        && (world.isAirBlock(crop) || VillageData.isSoftPlant(block)))
                    return new WorkerTask(WorkerTask.Kind.FARM_TILL, crop, base);
                if (pass == 2 && soilBlock == Blocks.FARMLAND && world.isAirBlock(crop)
                        && village.count(world, seed(seedKind(dx)), -1) > 0)
                    return new WorkerTask(seedKind(dx), crop, base);
                if (pass == 3 && block instanceof BlockCrops
                        && !((BlockCrops) block).isMaxAge(planted))
                    return new WorkerTask(WorkerTask.Kind.FARM_TEND, crop, base);
            }
        }
        return null;
    }

    private static WorkerTask.Kind seedKind(int column) {
        return column <= 2 ? WorkerTask.Kind.FARM_WHEAT
                : column == 3 ? WorkerTask.Kind.FARM_CARROT : WorkerTask.Kind.FARM_POTATO;
    }
    public static Item seed(WorkerTask.Kind kind) {
        switch (kind) {
            case FARM_WHEAT: return Items.WHEAT_SEEDS;
            case FARM_CARROT: return Items.CARROT;
            case FARM_POTATO: return Items.POTATO;
            default: return null;
        }
    }
    public static Block crop(WorkerTask.Kind kind) {
        switch (kind) {
            case FARM_WHEAT: return Blocks.WHEAT;
            case FARM_CARROT: return Blocks.CARROTS;
            case FARM_POTATO: return Blocks.POTATOES;
            default: return Blocks.AIR;
        }
    }
}
