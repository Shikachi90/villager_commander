package br.com.fabiano.villagecommander.world;

import br.com.fabiano.villagecommander.entity.WorkerTask;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTUtil;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Minecraft 1.12 structure-block assets. All sides read the same bundled files. */
public final class StructureBlueprint {
    private static final Map<BuildingPlan, StructureBlueprint> CACHE = new EnumMap<>(BuildingPlan.class);
    public static final class Cell {
        public final BlockPos local;
        public final IBlockState state;
        private Cell(BlockPos local, IBlockState state) { this.local = local; this.state = state; }
    }
    public final int width, depth, height, surfaceY;
    public final List<Cell> blocks;
    public final List<Cell> terrain;

    private StructureBlueprint(int width, int depth, int height, int surfaceY, List<Cell> blocks, List<Cell> terrain) {
        this.width = width; this.depth = depth; this.height = height; this.surfaceY = surfaceY;
        this.blocks = Collections.unmodifiableList(blocks);
        this.terrain = Collections.unmodifiableList(terrain);
    }
    public static synchronized StructureBlueprint of(BuildingPlan plan) {
        StructureBlueprint existing = CACHE.get(plan);
        if (existing != null) return existing;
        String file;
        int surface;
        switch (plan) {
            case CABIN: file = "house_lvl_1.nbt"; surface = 1; break;
            case LUMBER_HUT: file = "lumber_lvl_1.nbt"; surface = 0; break;
            case BARN: file = "barn_lvl_1.nbt"; surface = 0; break;
            case SMITHY: file = "blacksmith_lvl_1.nbt"; surface = 0; break;
            case FIELD: file = "farm_lvl_1.nbt"; surface = 0; break;
            case MINE: file = "mines_lvl_1.nbt"; surface = 2; break;
            default: throw new IllegalArgumentException(plan.name());
        }
        String path = "/assets/villagecommander/structures/" + file;
        try (InputStream input = StructureBlueprint.class.getResourceAsStream(path)) {
            if (input == null) throw new IllegalStateException("Estrutura ausente: " + path);
            NBTTagCompound nbt = CompressedStreamTools.readCompressed(input);
            NBTTagList size = nbt.getTagList("size", 3);
            int width = size.getIntAt(0), height = size.getIntAt(1), depth = size.getIntAt(2);
            if (width < 1 || depth < 1 || height < 1 || width > 32 || depth > 32 || height > 32)
                throw new IllegalStateException("Dimensões inválidas: " + path);
            NBTTagList palette = nbt.getTagList("palette", 10);
            List<Cell> cells = new ArrayList<>(), terrain = new ArrayList<>();
            NBTTagList captured = nbt.getTagList("blocks", 10);
            for (int i = 0; i < captured.tagCount(); i++) {
                NBTTagCompound block = captured.getCompoundTagAt(i);
                NBTTagList pos = block.getTagList("pos", 3);
                int x = pos.getIntAt(0), y = pos.getIntAt(1), z = pos.getIntAt(2);
                int index = block.getInteger("state");
                if (x < 0 || x >= width || y < 0 || y >= height || z < 0 || z >= depth
                        || index < 0 || index >= palette.tagCount()) throw new IllegalStateException("NBT inválido: " + path);
                IBlockState state = NBTUtil.readBlockState(palette.getCompoundTagAt(index));
                Block type = state.getBlock();
                if (type == Blocks.AIR || type == Blocks.STRUCTURE_VOID || type == Blocks.STRUCTURE_BLOCK) continue;
                Cell cell = new Cell(new BlockPos(x, y, z), state);
                if (type == Blocks.DIRT || type == Blocks.GRASS) terrain.add(cell);
                else {
                    if (type != Blocks.LOG && type != Blocks.LOG2 && type != Blocks.PLANKS
                            && type != Blocks.CHEST && type != Blocks.FURNACE && type != Blocks.WATER)
                        throw new IllegalStateException("Bloco sem regra de construção em " + path + ": " + type.getRegistryName());
                    cells.add(cell);
                }
            }
            cells.sort(Comparator.comparingInt((Cell c) -> c.local.getY())
                    .thenComparingInt(c -> c.local.getZ()).thenComparingInt(c -> c.local.getX()));
            StructureBlueprint result = new StructureBlueprint(width, depth, height, surface, cells, terrain);
            CACHE.put(plan, result);
            return result;
        } catch (IOException exception) { throw new IllegalStateException("Falha ao carregar " + path, exception); }
    }
    public int rotatedWidth(int rotation) { return (rotation & 1) == 0 ? width : depth; }
    public int rotatedDepth(int rotation) { return (rotation & 1) == 0 ? depth : width; }
    public BlockPos at(BlockPos ground, BlockPos local, int rotation) {
        int x = local.getX(), y = local.getY() - surfaceY, z = local.getZ();
        switch (rotation & 3) {
            case 1: return ground.add(depth - 1 - z, y, x);
            case 2: return ground.add(width - 1 - x, y, depth - 1 - z);
            case 3: return ground.add(z, y, width - 1 - x);
            default: return ground.add(x, y, z);
        }
    }
    public IBlockState rotate(IBlockState state, int rotation) {
        Rotation[] values = { Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90 };
        return state.withRotation(values[rotation & 3]);
    }
    public List<WorkerTask> jobs(BlockPos ground, int rotation) {
        List<WorkerTask> jobs = new ArrayList<>();
        for (Cell cell : blocks) jobs.add(new WorkerTask(WorkerTask.Kind.BUILD_BLOCK,
                at(ground, cell.local, rotation), ground, 0, rotate(cell.state, rotation)));
        return jobs;
    }
    public List<BlockPos> features(BlockPos ground, int rotation, Block type) {
        List<BlockPos> positions = new ArrayList<>();
        for (Cell cell : blocks) if (cell.state.getBlock() == type) positions.add(at(ground, cell.local, rotation));
        return positions;
    }
    public static boolean natural(Block block) {
        return block == Blocks.GRASS || block == Blocks.DIRT || block == Blocks.STONE
                || block == Blocks.GRAVEL || block == Blocks.GRASS_PATH;
    }
    public List<WorkerTask> preparation(World world, BlockPos ground, int rotation) {
        List<WorkerTask> tasks = new ArrayList<>();
        for (int dx = 0; dx < rotatedWidth(rotation); dx++) for (int dz = 0; dz < rotatedDepth(rotation); dz++) {
            BlockPos pos = ground.add(dx, 0, dz);
            if (world.isAirBlock(pos) || VillageData.isSoftPlant(world.getBlockState(pos).getBlock()))
                tasks.add(new WorkerTask(WorkerTask.Kind.FILL_TERRAIN, pos, ground));
            else if (natural(world.getBlockState(pos.up()).getBlock()))
                tasks.add(new WorkerTask(WorkerTask.Kind.CLEAR_TERRAIN, pos.up(), ground));
            for (int y = 1; y <= Math.max(2, height - surfaceY); y++) {
                BlockPos above = pos.up(y);
                if (VillageData.isSoftPlant(world.getBlockState(above).getBlock()))
                    tasks.add(new WorkerTask(WorkerTask.Kind.CLEAR_TERRAIN, above, ground));
            }
        }
        return tasks;
    }
    public boolean valid(World world, BlockPos ground, int rotation, boolean field) {
        int low = ground.getY() - surfaceY, high = low + height - 1;
        if (low < 1 || high >= world.getActualHeight() - 1) return false;
        for (int dx = 0; dx < rotatedWidth(rotation); dx++) for (int dz = 0; dz < rotatedDepth(rotation); dz++) {
            BlockPos topsoil = ground.add(dx, 0, dz);
            if (!world.isBlockLoaded(topsoil) || !world.isBlockLoaded(topsoil.up())
                    || world.getTileEntity(topsoil) != null) return false;
            Block beneath = world.getBlockState(topsoil).getBlock();
            Block below = world.getBlockState(topsoil.down()).getBlock();
            Block above = world.getBlockState(topsoil.up()).getBlock();
            boolean lowSpot = (beneath == Blocks.AIR || VillageData.isSoftPlant(beneath)) && natural(below);
            boolean highSpot = natural(beneath) && natural(above);
            if (!natural(beneath) && !lowSpot) return false;
            if (field && beneath != Blocks.GRASS && beneath != Blocks.DIRT && !lowSpot) return false;
            if (highSpot && field && above != Blocks.GRASS && above != Blocks.DIRT) return false;
            for (int dy = 1; dy <= Math.max(2, height - surfaceY); dy++) {
                BlockPos air = topsoil.up(dy);
                if (!world.isBlockLoaded(air)) return false;
                Block block = world.getBlockState(air).getBlock();
                if (dy == 1 && highSpot) continue;
                if (block != Blocks.AIR && !VillageData.isSoftPlant(block)) return false;
            }
        }
        for (Cell cell : blocks) {
            BlockPos pos = at(ground, cell.local, rotation);
            if (!world.isBlockLoaded(pos)) return false;
            if (pos.getY() > ground.getY()) continue;
            if (world.getTileEntity(pos) != null || world.getBlockState(pos).getBlockHardness(world, pos) < 0) return false;
            Block existing = world.getBlockState(pos).getBlock();
            if (!natural(existing) && existing != Blocks.AIR
                    && !VillageData.isSoftPlant(existing)) return false;
        }
        return true;
    }
}
