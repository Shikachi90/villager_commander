package br.com.fabiano.villagecommander.client;

import br.com.fabiano.villagecommander.entity.EntityWorker;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;

/** One client-side aim shared by preview and click; the server repeats reach checks. */
public final class CommanderRaycast {
    public static final double REACH = 64.0D;
    private CommanderRaycast() { }

    public static RayTraceResult trace(Minecraft mc) {
        if (mc.player == null || mc.world == null) return null;
        Vec3d start = mc.player.getPositionEyes(1.0F);
        Vec3d end = start.add(mc.player.getLook(1.0F).scale(REACH));
        RayTraceResult block = mc.world.rayTraceBlocks(start, end, false, true, false);
        double best = block == null ? REACH * REACH : start.squareDistanceTo(block.hitVec);
        RayTraceResult result = block;
        AxisAlignedBB broad = mc.player.getEntityBoundingBox().expand(
                end.x - start.x, end.y - start.y, end.z - start.z).grow(1.0D);
        for (Entity entity : mc.world.getEntitiesWithinAABB(EntityWorker.class, broad)) {
            if (!entity.canBeCollidedWith()) continue;
            AxisAlignedBB bounds = entity.getEntityBoundingBox().grow(0.3D);
            RayTraceResult intercept = bounds.calculateIntercept(start, end);
            if (intercept != null && start.squareDistanceTo(intercept.hitVec) < best) {
                best = start.squareDistanceTo(intercept.hitVec);
                result = new RayTraceResult(entity, intercept.hitVec);
            }
        }
        return result;
    }

    /** A ground anchor projected ahead of the camera. Scrolling changes its range. */
    public static BlockPos panorama(Minecraft mc, int distance) {
        if (mc.player == null || mc.world == null) return null;
        Vec3d eye = mc.player.getPositionEyes(1F);
        Vec3d look = mc.player.getLook(1F);
        double horizontal = Math.sqrt(look.x * look.x + look.z * look.z);
        if (horizontal < 0.1D) return null;
        int x = (int) Math.floor(eye.x + look.x / horizontal * distance);
        int z = (int) Math.floor(eye.z + look.z / horizontal * distance);
        BlockPos column = new BlockPos(x, 0, z);
        if (!mc.world.isBlockLoaded(column)) return null;
        BlockPos surface = mc.world.getHeight(column).down();
        // Leaves and snow should not anchor a house in the air.
        for (int i = 0; i < 16 && surface.getY() > 1; i++) {
            Block block = mc.world.getBlockState(surface).getBlock();
            if (block == Blocks.GRASS || block == Blocks.DIRT || block == Blocks.STONE
                    || block == Blocks.GRAVEL || block == Blocks.GRASS_PATH) return surface;
            surface = surface.down();
        }
        return null;
    }
}
