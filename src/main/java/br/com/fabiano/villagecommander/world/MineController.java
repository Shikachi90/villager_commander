package br.com.fabiano.villagecommander.world;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Shallow room; old 0.5 geometry remains available for existing worlds. */
public final class MineController {
    private MineController() { }
    private static BlockPos cell(BlockPos base, int x, int y, int z, int rotation, boolean authored) {
        if (authored) return StructureBlueprint.of(BuildingPlan.MINE).at(base, new BlockPos(x, y + 2, z), rotation);
        return BuildingPlan.MINE.at(base, x, y, z, rotation);
    }
    public static BlockPos entry(BlockPos base, int rotation, boolean authored) {
        return authored ? cell(base, 5, -4, 2, rotation, true) : cell(base, 3, -4, 5, rotation, false);
    }
    public static BlockPos stoneFace(BlockPos base, int rotation, boolean authored) {
        return authored ? cell(base, 6, -3, 1, rotation, true) : cell(base, 1, -3, 4, rotation, false);
    }
    public static List<BlockPos> nodes(BlockPos base, int rotation, boolean authored) {
        List<BlockPos> result = new ArrayList<>();
        if (authored) {
            for (int z = 0; z <= 4; z++) for (int x : new int[]{2, 6})
                if (!(x == 6 && z == 1)) result.add(cell(base, x, -3, z, rotation, true));
            for (int x : new int[]{3, 5}) for (int z : new int[]{0, 4})
                result.add(cell(base, x, -3, z, rotation, true));
        } else {
            for (int z = 2; z <= 5; z++) for (int x : new int[]{1, 5})
                if (!(x == 1 && z == 4)) result.add(cell(base, x, -3, z, rotation, false));
            for (int x : new int[]{2, 4}) for (int z : new int[]{2, 5})
                result.add(cell(base, x, -3, z, rotation, false));
        }
        return result;
    }
    public static boolean isGenerated(Block block) {
        for (Block eligible : MineConfig.OUTPUTS) if (eligible == block) return true;
        return false;
    }
    private static List<BlockPos> excavation(BlockPos base, int rotation, boolean authored) {
        List<BlockPos> result = new ArrayList<>();
        if (authored) {
            for (int x = 2; x <= 6; x++) for (int z = 0; z <= 4; z++)
                for (int y = -4; y <= -2; y++) result.add(cell(base, x, y, z, rotation, true));
            for (int x = 0; x <= 4; x++) {
                result.add(cell(base, x, -x, 2, rotation, true));
                result.add(cell(base, x, 1-x, 2, rotation, true));
            }
        } else {
            for (int x = 1; x <= 5; x++) for (int z = 2; z <= 5; z++)
                for (int y = -4; y <= -2; y++) result.add(cell(base, x, y, z, rotation, false));
            for (int z = 0; z <= 4; z++) {
                result.add(cell(base, 3, -z, z, rotation, false));
                result.add(cell(base, 3, 1-z, z, rotation, false));
            }
        }
        return result;
    }
    public static boolean clear(World world, BlockPos base, int rotation, boolean authored) {
        if (base.getY() < 7 || base.getY() + 6 >= world.getActualHeight()) return false;
        for (BlockPos pos : excavation(base, rotation, authored)) {
            if (!world.isBlockLoaded(pos) || world.getTileEntity(pos) != null
                    || world.getBlockState(pos).getMaterial().isLiquid()
                    || world.getBlockState(pos).getBlockHardness(world, pos) < 0) return false;
            if (!authored && pos.getY() < base.getY() - 1 && world.isAirBlock(pos)) return false;
        }
        return true;
    }
    public static void open(World world, BlockPos base, int rotation, boolean authored) {
        for (BlockPos pos : excavation(base, rotation, authored)) world.setBlockState(pos, Blocks.AIR.getDefaultState(), 3);
        if (authored) {
            // The submitted model already contains the first two wooden steps.
            for (int x = 2; x <= 4; x++)
                world.setBlockState(cell(base, x, -x - 1, 2, rotation, true), Blocks.STONE.getDefaultState(), 3);
        } else {
            for (int z = 0; z <= 4; z++)
                world.setBlockState(cell(base, 3, -z - 1, z, rotation, false), Blocks.STONE.getDefaultState(), 3);
        }
    }
    public static int populate(World world, BlockPos base, int rotation, boolean authored) {
        List<BlockPos> free = new ArrayList<>();
        for (BlockPos pos : nodes(base, rotation, authored)) if (world.isBlockLoaded(pos) && world.isAirBlock(pos)) free.add(pos);
        Collections.shuffle(free, world.rand);
        int wanted = 4 + world.rand.nextInt(5);
        if (free.size() < wanted) return 0;
        for (int i = 0; i < wanted; i++)
            world.setBlockState(free.get(i), MineConfig.roll(world.rand).getDefaultState(), 3);
        return wanted;
    }
}
