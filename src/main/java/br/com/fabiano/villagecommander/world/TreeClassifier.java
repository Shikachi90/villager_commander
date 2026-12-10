package br.com.fabiano.villagecommander.world;

import br.com.fabiano.villagecommander.entity.EntityWorker;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Bounded connected trunk/crown detection. Never treats registered buildings as trees. */
public final class TreeClassifier {
    private TreeClassifier() { }
    public static boolean isTree(World world, VillageData village, BlockPos root) {
        return !logs(world, village, root).isEmpty();
    }
    public static List<BlockPos> logs(World world, VillageData village, BlockPos root) {
        List<BlockPos> result = new ArrayList<>();
        if (!world.isBlockLoaded(root) || !world.isBlockLoaded(root.down())
                || village.isProtectedWood(root) || !village.inForest(root)) return result;
        Block soil = world.getBlockState(root.down()).getBlock();
        if (soil != Blocks.GRASS && soil != Blocks.DIRT) return result;
        IBlockState origin = world.getBlockState(root);
        if (!EntityWorker.isLog(origin)) return result;
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        queue.add(root);
        int leaves = 0;
        while (!queue.isEmpty() && result.size() <= 192) {
            BlockPos pos = queue.removeFirst();
            if (!visited.add(pos)) continue;
            if (Math.abs(pos.getX() - root.getX()) > 5 || Math.abs(pos.getZ() - root.getZ()) > 5
                    || pos.getY() < root.getY() || pos.getY() > root.getY() + 27
                    || !world.isBlockLoaded(pos)) continue;
            IBlockState state = world.getBlockState(pos);
            if (!EntityWorker.isLog(state) || state.getBlock() != origin.getBlock()
                    || state.getBlock().damageDropped(state) != origin.getBlock().damageDropped(origin)) continue;
            if (village.isProtectedWood(pos)) return new ArrayList<>();
            for (EnumFacing face : EnumFacing.HORIZONTALS) {
                BlockPos neighbor = pos.offset(face);
                if (!world.isBlockLoaded(neighbor)) return new ArrayList<>();
                Block block = world.getBlockState(neighbor).getBlock();
                if (block == Blocks.PLANKS || block == Blocks.CHEST || block == Blocks.FURNACE
                        || block instanceof net.minecraft.block.BlockFence
                        || block instanceof net.minecraft.block.BlockFenceGate
                        || block instanceof net.minecraft.block.BlockDoor) return new ArrayList<>();
            }
            result.add(pos);
            if (pos.getY() >= root.getY() + 2) {
                for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
                    for (int dy = -1; dy <= 2; dy++) {
                        if (Math.abs(dx) + Math.abs(dz) > 3) continue;
                        BlockPos leaf = pos.add(dx, dy, dz);
                        if (!world.isBlockLoaded(leaf)) continue;
                        Block crown = world.getBlockState(leaf).getBlock();
                        if (crown == Blocks.LEAVES || crown == Blocks.LEAVES2) leaves++;
                    }
            }
            // Acacia branches often meet the trunk diagonally.
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++)
                for (int dz = -1; dz <= 1; dz++)
                    if (dx != 0 || dy != 0 || dz != 0) queue.addLast(pos.add(dx, dy, dz));
        }
        if (result.size() < 3 || result.size() > 192 || leaves < 5) return new ArrayList<>();
        result.sort(Comparator.comparingInt(BlockPos::getY));
        result.remove(root);
        result.add(0, root);
        return result;
    }
}
