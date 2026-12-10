package br.com.fabiano.villagecommander.entity;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTUtil;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;

public final class WorkerTask {
    public enum Kind { HARVEST, BUILD_LOG, BUILD_PLANK, BUILD_CHEST, BUILD_FURNACE, REPLANT, FARM_TILL, FARM_WHEAT, FARM_CARROT, FARM_POTATO, FARM_HARVEST, FARM_BREAD, MINE_ORE, MINE_STONE, REFOREST, FOREST_TEND, FARM_TEND, BUILD_BLOCK, CLEAR_TERRAIN, FILL_TERRAIN }

    public final Kind kind;
    public final BlockPos target;
    public final BlockPos site;
    public final int variant;
    public final IBlockState blockState;

    public WorkerTask(Kind kind, BlockPos target, BlockPos site) {
        this(kind, target, site, 0);
    }
    public WorkerTask(Kind kind, BlockPos target, BlockPos site, int variant) {
        this(kind, target, site, variant, null);
    }
    public WorkerTask(Kind kind, BlockPos target, BlockPos site, int variant, IBlockState blockState) {
        this.kind = kind; this.target = target; this.site = site; this.variant = variant; this.blockState = blockState;
    }

    public NBTTagCompound save() {
        NBTTagCompound nbt = new NBTTagCompound();
        nbt.setString("kind", kind.name());
        nbt.setLong("target", target.toLong());
        if (site != null) nbt.setLong("site", site.toLong());
        nbt.setInteger("variant", variant);
        if (blockState != null) nbt.setTag("blockState", NBTUtil.writeBlockState(new NBTTagCompound(), blockState));
        return nbt;
    }

    public static WorkerTask load(NBTTagCompound nbt) {
        try {
            Kind kind = Kind.valueOf(nbt.getString("kind"));
            if (kind == Kind.BUILD_BLOCK && !nbt.hasKey("blockState", 10)) return null;
            return new WorkerTask(kind, BlockPos.fromLong(nbt.getLong("target")),
                    nbt.hasKey("site") ? BlockPos.fromLong(nbt.getLong("site")) : null, nbt.getInteger("variant"),
                    nbt.hasKey("blockState", 10) ? NBTUtil.readBlockState(nbt.getCompoundTag("blockState")) : null);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
