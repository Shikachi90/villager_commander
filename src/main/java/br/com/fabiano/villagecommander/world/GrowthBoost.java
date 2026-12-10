package br.com.fabiano.villagecommander.world;

import br.com.fabiano.villagecommander.entity.WorkerRole;
import net.minecraft.block.BlockCrops;
import net.minecraft.block.BlockSapling;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** Explicit, bounded maintenance actions; never changes global randomTickSpeed. */
public final class GrowthBoost {
    private GrowthBoost() { }

    public static boolean tend(World world, VillageData village, WorkerRole role, BlockPos pos,
                               BlockPos workplace, java.util.Random random) {
        if (world.isRemote || !world.isBlockLoaded(pos) || world.getLightFromNeighbors(pos) < 9) return false;
        IBlockState state = world.getBlockState(pos);
        if (role == WorkerRole.FARMER && village.isSiteComplete(BuildingPlan.FIELD, workplace)
                && pos.getX() >= workplace.getX() + (village.isAuthoredSite(workplace) ? 0 : 1)
                && pos.getX() < workplace.getX() + (village.isAuthoredSite(workplace) ? 5 : 6)
                && pos.getZ() >= workplace.getZ() + (village.isAuthoredSite(workplace) ? 0 : 1)
                && pos.getZ() < workplace.getZ() + (village.isAuthoredSite(workplace) ? 5 : 6)
                && state.getBlock() instanceof BlockCrops
                && world.getBlockState(pos.down()).getBlock() == Blocks.FARMLAND) {
            BlockCrops crop = (BlockCrops) state.getBlock();
            if (crop.isMaxAge(state)) return false;
            crop.grow(world, pos, state); // Exactly one age step per maintenance action.
            return true;
        }
        if (role == WorkerRole.LUMBERJACK && village.inForest(pos) && state.getBlock() instanceof BlockSapling
                && (world.getBlockState(pos.down()).getBlock() == Blocks.DIRT
                || world.getBlockState(pos.down()).getBlock() == Blocks.GRASS)) {
            // Vanilla saplings roll their usual chance and stage, respecting light/space.
            // Three attempts every 5 seconds provide a visible but bounded bonus.
            for (int i = 0; i < 3 && world.getBlockState(pos).getBlock() instanceof BlockSapling; i++)
                Blocks.SAPLING.updateTick(world, pos, world.getBlockState(pos), random);
            return true;
        }
        return false;
    }
}
