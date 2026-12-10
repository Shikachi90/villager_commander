package br.com.fabiano.villagecommander.world;

import br.com.fabiano.villagecommander.entity.WorkerTask;
import br.com.fabiano.villagecommander.entity.EntityWorker;
import br.com.fabiano.villagecommander.entity.WorkerRole;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Persistent village state. Legacy 0.2 depot and plank keys remain readable. */
public class VillageData extends WorldSavedData {
    private static final String KEY = "villagecommander_village";
    private BlockPos depot;
    private int plankCredits;
    private boolean starterGranted;
    private BlockPos forestMin, forestMax;
    private final Set<BlockPos> reservedTrees = new HashSet<>();
    private final Set<BlockPos> reservedPlanting = new HashSet<>();
    private final Set<BlockPos> reservedMine = new HashSet<>();
    private final Set<BlockPos> reservedFarm = new HashSet<>();
    private final Set<BlockPos> roads = new HashSet<>();
    private final Set<BlockPos> placedWood = new HashSet<>();
    private final List<WorkerTask> buildBacklog = new ArrayList<>();
    private final List<Site> sites = new ArrayList<>();
    private final Set<UUID> population = new HashSet<>();
    private final List<Long> meals = new ArrayList<>();
    private int mineStoneProduced, mineOreProduced;

    private static final class Site {
        BlockPos base;
        BuildingPlan plan;
        int remaining;
        int preparationRemaining;
        boolean complete;
        int rotation;
        boolean authored;
        long nextMineBatch;
        Site(BlockPos base, BuildingPlan plan, int remaining, int rotation) {
            this.base = base; this.plan = plan; this.remaining = remaining; this.rotation = rotation & 3;
        }
    }

    public VillageData() { super(KEY); }
    public VillageData(String name) { super(name); }
    public static VillageData get(World world) {
        MapStorage storage = world.getPerWorldStorage();
        VillageData data = (VillageData) storage.getOrLoadData(VillageData.class, KEY);
        if (data == null) { data = new VillageData(); storage.setData(KEY, data); }
        return data;
    }

    public BlockPos getDepot() { return depot; }
    public void setDepot(BlockPos pos) { depot = pos; markDirty(); }
    public void seedDepot(World world) {
        IInventory inv = inventory(world);
        if (!starterGranted && inv != null && inv.getStackInSlot(0).isEmpty()) {
            inv.setInventorySlotContents(0, new ItemStack(Items.BREAD, 16));
            inv.setInventorySlotContents(1, new ItemStack(Blocks.LOG, 48));
            inv.setInventorySlotContents(2, new ItemStack(Blocks.SAPLING, 16));
            inv.setInventorySlotContents(3, new ItemStack(Items.WHEAT_SEEDS, 16));
            inv.setInventorySlotContents(4, new ItemStack(Items.CARROT, 8));
            inv.setInventorySlotContents(5, new ItemStack(Items.POTATO, 8));
            inv.markDirty();
            starterGranted = true; markDirty();
        }
    }
    public IInventory inventory(World world) { return inventoryAt(world, depot); }
    public IInventory inventoryAt(World world, BlockPos pos) {
        if (pos == null || !world.isBlockLoaded(pos) || world.getBlockState(pos).getBlock() != Blocks.CHEST) return null;
        return world.getTileEntity(pos) instanceof IInventory ? (IInventory) world.getTileEntity(pos) : null;
    }
    /** An unfinished barn never contributes to storage. */
    public List<BlockPos> storagePositions() {
        List<BlockPos> result = new ArrayList<>();
        for (Site site : sites) if (site.complete && site.plan == BuildingPlan.BARN) {
            if (site.authored) result.addAll(StructureBlueprint.of(site.plan).features(site.base, site.rotation, Blocks.CHEST));
            else {
                result.add(BuildingPlan.BARN.at(site.base, 2, 1, 2, site.rotation));
                result.add(BuildingPlan.BARN.at(site.base, 4, 1, 2, site.rotation));
            }
        }
        if (depot != null) result.add(depot);
        return result;
    }
    public BlockPos foodStation(World world) {
        for (BlockPos pos : storagePositions()) if (countFood(inventoryAt(world, pos)) > 0) return pos;
        for (BlockPos pos : storagePositions()) if (inventoryAt(world, pos) != null) return pos;
        return null;
    }
    public BlockPos materialStation(World world, WorkerTask.Kind kind) {
        for (BlockPos pos : storagePositions()) {
            IInventory inv = inventoryAt(world, pos);
            if (inv == null) continue;
            for (int i = 0; i < inv.getSizeInventory(); i++) {
                ItemStack stack = inv.getStackInSlot(i);
                if (isLog(stack) || (!stack.isEmpty() && Block.getBlockFromItem(stack.getItem()) == Blocks.PLANKS
                        && kind != WorkerTask.Kind.BUILD_LOG)) return pos;
            }
        }
        for (BlockPos pos : storagePositions()) if (inventoryAt(world, pos) != null) return pos;
        return null;
    }
    public BlockPos deliveryStation(World world, ItemStack[] cargo) {
        for (BlockPos pos : storagePositions()) {
            IInventory inv = inventoryAt(world, pos);
            if (inv == null) continue;
            for (ItemStack held : cargo) if (!held.isEmpty())
                for (int i = 0; i < inv.getSizeInventory(); i++) {
                    ItemStack slot = inv.getStackInSlot(i);
                    if (slot.isEmpty() || ItemStack.areItemsEqual(slot, held)
                            && ItemStack.areItemStackTagsEqual(slot, held)
                            && slot.getCount() < Math.min(inv.getInventoryStackLimit(), slot.getMaxStackSize())) return pos;
                }
        }
        return null;
    }
    public int eatAt(World world, BlockPos pos) {
        IInventory inv = inventoryAt(world, pos);
        if (inv == null) return 0;
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (stack.isEmpty() || !(stack.getItem() instanceof ItemFood)) continue;
            int nutrition = ((ItemFood) stack.getItem()).getHealAmount(stack);
            if (nutrition <= 0) continue;
            inv.decrStackSize(i, 1); inv.markDirty();
            meals.add(world.getTotalWorldTime()); pruneMeals(world.getTotalWorldTime()); markDirty();
            return nutrition;
        }
        return 0;
    }
    private int countFood(IInventory inv) {
        if (inv == null) return 0;
        int total = 0;
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (!stack.isEmpty() && stack.getItem() instanceof ItemFood
                    && ((ItemFood) stack.getItem()).getHealAmount(stack) > 0) total += stack.getCount();
        }
        return total;
    }
    public int countFood(World world) {
        int total = 0;
        for (BlockPos pos : storagePositions()) total += countFood(inventoryAt(world, pos));
        return total;
    }
    public int depotFood(World world) { return countFood(inventoryAt(world, depot)); }
    public int barnFood(World world) {
        int count = 0;
        for (BlockPos pos : storagePositions()) if (!pos.equals(depot)) count += countFood(inventoryAt(world, pos));
        return count;
    }
    private int logsIn(IInventory inv) {
        int count = 0;
        if (inv != null) for (int i = 0; i < inv.getSizeInventory(); i++)
            if (isLog(inv.getStackInSlot(i))) count += inv.getStackInSlot(i).getCount();
        return count;
    }
    public int depotLogs(World world) { return logsIn(inventoryAt(world, depot)); }
    public int barnLogs(World world) {
        int count = 0;
        for (BlockPos pos : storagePositions()) if (!pos.equals(depot)) count += logsIn(inventoryAt(world, pos));
        return count;
    }
    public int mineStoneProduced() { return mineStoneProduced; }
    public int mineOreProduced() { return mineOreProduced; }
    public void recordMineYield(boolean stone) {
        if (stone) mineStoneProduced++; else mineOreProduced++;
        markDirty();
    }
    private void pruneMeals(long now) { meals.removeIf(tick -> tick > now || now - tick >= 24000L); }
    public int mealsLastDay(long now) { pruneMeals(now); return meals.size(); }

    private boolean isLog(ItemStack stack) {
        return !stack.isEmpty() && (Block.getBlockFromItem(stack.getItem()) == Blocks.LOG
                || Block.getBlockFromItem(stack.getItem()) == Blocks.LOG2);
    }
    public int countLogs(World world) {
        int total = 0;
        for (BlockPos pos : storagePositions()) {
            IInventory inv = inventoryAt(world, pos);
            if (inv == null) continue;
            for (int i = 0; i < inv.getSizeInventory(); i++)
                if (isLog(inv.getStackInSlot(i))) total += inv.getStackInSlot(i).getCount();
        }
        return total;
    }
    public int countPlanks(World world) {
        int total = plankCredits;
        for (BlockPos pos : storagePositions()) {
            IInventory inv = inventoryAt(world, pos);
            if (inv == null) continue;
            for (int i = 0; i < inv.getSizeInventory(); i++) {
                ItemStack stack = inv.getStackInSlot(i);
                if (!stack.isEmpty() && Block.getBlockFromItem(stack.getItem()) == Blocks.PLANKS) total += stack.getCount();
            }
        }
        return total;
    }
    /** Utility blocks use eight virtual planks each in this first resource economy. */
    public boolean consume(World world, WorkerTask.Kind kind) {
        if (kind == WorkerTask.Kind.BUILD_LOG) return take(world, Blocks.LOG) || take(world, Blocks.LOG2);
        if (kind == WorkerTask.Kind.BUILD_CHEST || kind == WorkerTask.Kind.BUILD_FURNACE) {
            if (countPlanks(world) + countLogs(world) * 4 < 8) return false;
            for (int i = 0; i < 8; i++) if (!takePlank(world)) return false;
            return true;
        }
        return kind == WorkerTask.Kind.BUILD_PLANK && takePlank(world);
    }
    public boolean consume(World world, WorkerTask task) {
        if (task.kind != WorkerTask.Kind.BUILD_BLOCK) return consume(world, task.kind);
        Block block = task.blockState.getBlock();
        if (block == Blocks.LOG || block == Blocks.LOG2) {
            int variant = block.damageDropped(task.blockState);
            for (BlockPos pos : storagePositions()) if (takeAt(world, pos, Item.getItemFromBlock(block), variant, 1)) return true;
            return false;
        }
        if (block == Blocks.PLANKS) return takePlank(world);
        if (block == Blocks.CHEST) {
            if (countPlanks(world) + countLogs(world) * 4 < 8) return false;
            for (int i = 0; i < 8; i++) takePlank(world);
            return true;
        }
        if (block == Blocks.FURNACE) {
            if (count(world, Item.getItemFromBlock(Blocks.COBBLESTONE), -1) < 8) return false;
            for (int i = 0; i < 8; i++) take(world, Blocks.COBBLESTONE);
            return true;
        }
        return block == Blocks.WATER;
    }
    private boolean takePlank(World world) {
        if (take(world, Blocks.PLANKS)) return true;
        if (plankCredits > 0) { plankCredits--; markDirty(); return true; }
        if (take(world, Blocks.LOG) || take(world, Blocks.LOG2)) {
            plankCredits = 3; markDirty(); return true;
        }
        return false;
    }
    private boolean take(World world, Block block) {
        for (BlockPos pos : storagePositions()) {
            IInventory inv = inventoryAt(world, pos);
            if (inv == null) continue;
            for (int i = 0; i < inv.getSizeInventory(); i++) {
                ItemStack stack = inv.getStackInSlot(i);
                if (!stack.isEmpty() && Block.getBlockFromItem(stack.getItem()) == block) {
                    inv.decrStackSize(i, 1); inv.markDirty(); return true;
                }
            }
        }
        return false;
    }
    public boolean overlapsPlan(BlockPos base, BuildingPlan type, int rotation) {
        StructureBlueprint requested = StructureBlueprint.of(type);
        int aMinY = base.getY() - Math.max(requested.surfaceY, type == BuildingPlan.MINE ? 5 : 0);
        int aMaxY = base.getY() - requested.surfaceY + requested.height;
        for (Site site : sites) {
            StructureBlueprint saved = site.authored ? StructureBlueprint.of(site.plan) : null;
            int bMinY = site.base.getY() - (site.plan == BuildingPlan.MINE ? 5 : site.authored ? saved.surfaceY : 0);
            int bMaxY = site.base.getY() + (site.authored ? saved.height - saved.surfaceY : site.plan.height);
            if (base.getX() < site.base.getX() + (site.authored ? saved.rotatedWidth(site.rotation) : site.plan.rotatedWidth(site.rotation))
                    && base.getX() + requested.rotatedWidth(rotation) > site.base.getX()
                    && aMinY < bMaxY && aMaxY > bMinY
                    && base.getZ() < site.base.getZ() + (site.authored ? saved.rotatedDepth(site.rotation) : site.plan.rotatedDepth(site.rotation))
                    && base.getZ() + requested.rotatedDepth(rotation) > site.base.getZ()) return true;
        }
        return false;
    }
    public void plan(BlockPos base, BuildingPlan type, int blocks, int rotation) {
        plan(base, type, blocks, rotation, 0);
    }
    public void plan(BlockPos base, BuildingPlan type, int blocks, int rotation, int preparation) {
        Site site = new Site(base, type, blocks, rotation);
        site.authored = true;
        site.preparationRemaining = preparation;
        sites.add(site); markDirty();
    }
    public void terrainPrepared(BlockPos base) {
        for (Site site : sites) if (site.base.equals(base) && site.preparationRemaining > 0) {
            site.preparationRemaining--; markDirty(); return;
        }
    }
    public void blockPlaced(World world, BlockPos base) {
        for (Site site : sites) if (site.base.equals(base) && !site.complete) {
            site.remaining = Math.max(0, site.remaining - 1);
            if (site.remaining == 0) {
                site.complete = true;
                if (site.plan == BuildingPlan.FIELD && !site.authored) {
                    BlockPos water = base.add(3, -1, 3);
                    if (world.isBlockLoaded(water)) world.setBlockState(water, Blocks.WATER.getDefaultState(), 3);
                }
                if (site.plan == BuildingPlan.MINE) {
                    MineController.open(world, base, site.rotation, site.authored);
                    site.nextMineBatch = world.getTotalWorldTime() + 200;
                }
            }
            markDirty(); return;
        }
    }
    public String siteName(BlockPos base) {
        for (Site site : sites) if (site.base.equals(base)) return site.plan.title;
        return "cabana";
    }
    public int rotationOf(BlockPos base) {
        for (Site site : sites) if (site.base.equals(base)) return site.rotation;
        return 0;
    }
    public boolean isAuthoredSite(BlockPos base) {
        for (Site site : sites) if (site.base.equals(base)) return site.authored;
        return false;
    }
    public BlockPos smithyFurnace(BlockPos base) {
        if (isAuthoredSite(base)) {
            List<BlockPos> furnaces = StructureBlueprint.of(BuildingPlan.SMITHY).features(base, rotationOf(base), Blocks.FURNACE);
            return furnaces.isEmpty() ? null : furnaces.get(0);
        }
        return BuildingPlan.SMITHY.at(base, 2, 1, 3, rotationOf(base));
    }
    public int mineCount() {
        int count = 0;
        for (Site site : sites) if (site.complete && site.plan == BuildingPlan.MINE) count++;
        return count;
    }
    public WorkerTask mineJob(World world, BlockPos base) {
        Site mine = null;
        for (Site site : sites) if (site.complete && site.plan == BuildingPlan.MINE && site.base.equals(base)) mine = site;
        if (mine == null) return null;
        List<BlockPos> nodes = MineController.nodes(base, mine.rotation, mine.authored);
        boolean occupied = false;
        for (BlockPos node : nodes) if (world.isBlockLoaded(node)
                && MineController.isGenerated(world.getBlockState(node).getBlock())) { occupied = true; break; }
        long now = world.getTotalWorldTime();
        if (!occupied && now >= mine.nextMineBatch && world.isBlockLoaded(MineController.entry(base, mine.rotation, mine.authored))) {
            MineController.populate(world, base, mine.rotation, mine.authored);
            mine.nextMineBatch = now + MineConfig.cycleTicks;
            markDirty();
        }
        for (BlockPos node : nodes) if (world.isBlockLoaded(node) && !reservedMine.contains(node) && !mineAssigned(world, node)
                && MineController.isGenerated(world.getBlockState(node).getBlock())) {
            reservedMine.add(node);
            return new WorkerTask(WorkerTask.Kind.MINE_ORE, node, base);
        }
        BlockPos stone = MineController.stoneFace(base, mine.rotation, mine.authored);
        if (!occupied && world.isBlockLoaded(stone) && !reservedMine.contains(stone) && !mineAssigned(world, stone)) {
            if (world.isAirBlock(stone)) world.setBlockState(stone, Blocks.STONE.getDefaultState(), 3);
            if (world.getBlockState(stone).getBlock() == Blocks.STONE) {
                reservedMine.add(stone);
                return new WorkerTask(WorkerTask.Kind.MINE_STONE, stone, base);
            }
        }
        return null;
    }
    public void releaseMine(BlockPos pos) { reservedMine.remove(pos); }
    private boolean mineAssigned(World world, BlockPos pos) {
        for (Entity entity : world.loadedEntityList)
            if (entity instanceof EntityWorker && ((EntityWorker) entity).hasMineJob(pos)) return true;
        return false;
    }
    public static boolean isSoftPlant(Block block) {
        return block == Blocks.TALLGRASS || block == Blocks.DOUBLE_PLANT
                || block == Blocks.DEADBUSH || block == Blocks.SNOW_LAYER;
    }
    public boolean registerRoad(World world, BlockPos pos) {
        if (roads.size() >= 16384 && !roads.contains(pos)) return false;
        if (!world.isBlockLoaded(pos) || world.getTileEntity(pos) != null) return false;
        Block current = world.getBlockState(pos).getBlock();
        if (current == Blocks.GRASS || current == Blocks.DIRT) {
            if (!world.isBlockLoaded(pos.up())) return false;
            Block above = world.getBlockState(pos.up()).getBlock();
            if (above != Blocks.AIR && !isSoftPlant(above)) return false;
            if (above != Blocks.AIR) world.setBlockState(pos.up(), Blocks.AIR.getDefaultState(), 3);
            if (!world.setBlockState(pos, Blocks.GRASS_PATH.getDefaultState(), 3)) return false;
        } else if (current != Blocks.GRASS_PATH && current != Blocks.GRAVEL && current != Blocks.COBBLESTONE) return false;
        roads.add(pos); markDirty(); return true;
    }
    public void depotApron(World world, BlockPos ground) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos pos = ground.add(dx, 0, dz);
            if (dx == 0 && dz == 0) {
                Block block = world.getBlockState(pos).getBlock();
                if (block == Blocks.GRASS || block == Blocks.DIRT) {
                    world.setBlockState(pos, Blocks.GRASS_PATH.getDefaultState(), 3);
                    roads.add(pos); markDirty();
                }
            } else registerRoad(world, pos);
        }
    }
    public boolean farmAssigned(World world, BlockPos crop) {
        for (Entity entity : world.loadedEntityList) if (entity instanceof EntityWorker
                && ((EntityWorker) entity).hasFarmJob(crop)) return true;
        // Jobs loaded from NBT are authoritative; discard stale claims after chunk unloads.
        reservedFarm.remove(crop);
        return false;
    }
    public void claimFarm(BlockPos crop) { reservedFarm.add(crop); }
    public void releaseFarm(BlockPos crop) { reservedFarm.remove(crop); }
    public boolean isRoad(World world, BlockPos pos) {
        if (!roads.contains(pos) || !world.isBlockLoaded(pos)) return false;
        Block block = world.getBlockState(pos).getBlock();
        return block == Blocks.GRASS_PATH || block == Blocks.GRAVEL || block == Blocks.COBBLESTONE;
    }
    public int housingLimit() {
        int limit = 3;
        for (Site site : sites) if (site.complete && site.plan == BuildingPlan.CABIN) limit += 3;
        return limit;
    }
    public int barnCount() {
        int count = 0;
        for (Site site : sites) if (site.complete && site.plan == BuildingPlan.BARN) count++;
        return count;
    }
    public int population() { return population.size(); }
    public void registerWorker(UUID id) { if (population.add(id)) markDirty(); }
    public void removeWorker(UUID id) { if (population.remove(id)) markDirty(); }


    public boolean hasCompleted(BuildingPlan type) {
        for (Site site : sites) if (site.complete && site.plan == type) return true;
        return false;
    }
    public BlockPos nearestSite(BuildingPlan type, BlockPos origin) {
        BlockPos best = null;
        double distance = Double.MAX_VALUE;
        for (Site site : sites) if (site.complete && site.plan == type) {
            double candidate = site.base.distanceSq(origin);
            if (candidate < distance) { best = site.base; distance = candidate; }
        }
        return best;
    }
    public boolean isSiteComplete(BuildingPlan type, BlockPos base) {
        if (base == null) return false;
        for (Site site : sites) if (site.complete && site.plan == type && site.base.equals(base)) return true;
        return false;
    }
    public BlockPos firstSite(BuildingPlan type) {
        for (Site site : sites) if (site.complete && site.plan == type) return site.base;
        return null;
    }
    public List<BlockPos> fields() {
        List<BlockPos> result = new ArrayList<>();
        for (Site site : sites) if (site.complete && site.plan == BuildingPlan.FIELD) result.add(site.base);
        return result;
    }
    public void setForest(BlockPos a, BlockPos b) {
        forestMin = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
        forestMax = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
        reservedTrees.clear(); reservedPlanting.clear(); markDirty();
    }
    public boolean hasForest() { return forestMin != null && forestMax != null; }
    public BlockPos getForestMin() { return forestMin; }
    public BlockPos getForestMax() { return forestMax; }
    public BlockPos findTree(World world) {
        if (!hasForest()) return null;
        int low = Math.max(1, forestMin.getY() - 6);
        int high = Math.min(world.getActualHeight() - 2, forestMax.getY() + 12);
        for (int x = forestMin.getX(); x <= forestMax.getX(); x++)
            for (int z = forestMin.getZ(); z <= forestMax.getZ(); z++)
                for (int y = low; y <= high; y++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (!world.isBlockLoaded(pos) || reservedTrees.contains(pos)) continue;
                    IBlockState state = world.getBlockState(pos);
                    if (!EntityWorker.isLog(state) || !TreeClassifier.isTree(world, this, pos)) continue;
                    net.minecraft.block.Block below = world.getBlockState(pos.down()).getBlock();
                    if (below != Blocks.GRASS && below != Blocks.DIRT && below != Blocks.FARMLAND) continue;
                    boolean assigned = false;
                    for (Entity entity : world.loadedEntityList)
                        if (entity instanceof EntityWorker && ((EntityWorker) entity).hasTreeJob(pos)) {
                            assigned = true; break;
                        }
                    if (!assigned) { reservedTrees.add(pos); return pos; }
                }
        return null;
    }
    public void releaseTree(BlockPos root) { reservedTrees.remove(root); }
    /** Site footprints include incomplete construction and the authored foundation below ground. */
    public boolean isProtectedWood(BlockPos pos) {
        if (placedWood.contains(pos)) return true;
        for (Site site : sites) {
            int width = site.authored ? StructureBlueprint.of(site.plan).rotatedWidth(site.rotation)
                    : site.plan.rotatedWidth(site.rotation);
            int depth = site.authored ? StructureBlueprint.of(site.plan).rotatedDepth(site.rotation)
                    : site.plan.rotatedDepth(site.rotation);
            int lower = site.base.getY() - (site.plan == BuildingPlan.MINE ? 5
                    : site.authored ? StructureBlueprint.of(site.plan).surfaceY : 0);
            int upper = site.base.getY() + (site.authored
                    ? StructureBlueprint.of(site.plan).height - StructureBlueprint.of(site.plan).surfaceY
                    : site.plan.height) + 1;
            if (pos.getX() >= site.base.getX() && pos.getX() < site.base.getX() + width
                    && pos.getZ() >= site.base.getZ() && pos.getZ() < site.base.getZ() + depth
                    && pos.getY() >= lower && pos.getY() <= upper) return true;
        }
        return false;
    }
    public void markPlacedWood(BlockPos pos) {
        if (placedWood.size() < 100000 && placedWood.add(pos)) markDirty();
    }
    public void forgetPlacedWood(BlockPos pos) {
        if (placedWood.remove(pos)) markDirty();
    }
    public BlockPos findPlantingSpot(World world) {
        if (!hasForest()) return null;
        for (int x = forestMin.getX(); x <= forestMax.getX(); x += 3)
            for (int z = forestMin.getZ(); z <= forestMax.getZ(); z += 3) {
                if (!world.isBlockLoaded(new BlockPos(x, forestMin.getY(), z))) continue;
                BlockPos root = world.getHeight(new BlockPos(x, 0, z));
                if (root.getY() < forestMin.getY() - 6 || root.getY() > forestMax.getY() + 6
                        || !world.isBlockLoaded(root) || reservedPlanting.contains(root)) continue;
                boolean assigned = false;
                for (Entity entity : world.loadedEntityList)
                    if (entity instanceof EntityWorker && ((EntityWorker) entity).hasPlantingJob(root)) {
                        assigned = true; break;
                    }
                if (assigned) continue;
                Block block = world.getBlockState(root.down()).getBlock();
                if ((block == Blocks.GRASS || block == Blocks.DIRT)
                        && world.isAirBlock(root) && world.isAirBlock(root.up())
                        && world.canBlockSeeSky(root)) {
                    reservedPlanting.add(root); return root;
                }
            }
        return null;
    }
    public void releasePlanting(BlockPos pos) { reservedPlanting.remove(pos); }
    public BlockPos findSapling(World world) {
        if (!hasForest()) return null;
        for (int x = forestMin.getX(); x <= forestMax.getX(); x++)
            for (int z = forestMin.getZ(); z <= forestMax.getZ(); z++) {
                if (!world.isBlockLoaded(new BlockPos(x, forestMin.getY(), z))) continue;
                BlockPos pos = world.getHeight(new BlockPos(x, 0, z)).down();
                if (world.isBlockLoaded(pos) && world.getBlockState(pos).getBlock() == Blocks.SAPLING) return pos;
            }
        return null;
    }
    public boolean inForest(BlockPos pos) {
        return hasForest() && pos.getX() >= forestMin.getX() && pos.getX() <= forestMax.getX()
                && pos.getZ() >= forestMin.getZ() && pos.getZ() <= forestMax.getZ();
    }
    public void addBacklog(WorkerTask task) { buildBacklog.add(task); markDirty(); }
    private boolean preparationPending(BlockPos base) {
        for (Site site : sites) if (site.base.equals(base)) return site.preparationRemaining > 0;
        return false;
    }
    public WorkerTask pollBacklog() {
        if (buildBacklog.isEmpty()) return null;
        for (int i = 0; i < buildBacklog.size(); i++) {
            WorkerTask task = buildBacklog.get(i);
            if (task.site != null && task.kind.name().startsWith("BUILD_") && preparationPending(task.site)) continue;
            buildBacklog.remove(i); markDirty(); return task;
        }
        return null;
    }
    public int count(World world, Item item, int meta) {
        int total = 0;
        for (BlockPos pos : storagePositions()) {
            IInventory inv = inventoryAt(world, pos);
            if (inv == null) continue;
            for (int i = 0; i < inv.getSizeInventory(); i++) {
                ItemStack stack = inv.getStackInSlot(i);
                if (!stack.isEmpty() && stack.getItem() == item && (meta < 0 || stack.getMetadata() == meta)) total += stack.getCount();
            }
        }
        return total;
    }
    public BlockPos stationFor(World world, Item item, int meta) {
        for (BlockPos pos : storagePositions()) {
            IInventory inv = inventoryAt(world, pos);
            if (inv == null) continue;
            for (int i = 0; i < inv.getSizeInventory(); i++) {
                ItemStack stack = inv.getStackInSlot(i);
                if (!stack.isEmpty() && stack.getItem() == item && (meta < 0 || stack.getMetadata() == meta)) return pos;
            }
        }
        return null;
    }
    public boolean takeAt(World world, BlockPos pos, Item item, int meta, int amount) {
        IInventory inv = inventoryAt(world, pos);
        if (inv == null) return false;
        int found = 0;
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (!stack.isEmpty() && stack.getItem() == item && (meta < 0 || stack.getMetadata() == meta)) found += stack.getCount();
        }
        if (found < amount) return false;
        for (int i = 0; i < inv.getSizeInventory() && amount > 0; i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (stack.isEmpty() || stack.getItem() != item || (meta >= 0 && stack.getMetadata() != meta)) continue;
            int consumed = Math.min(amount, stack.getCount());
            inv.decrStackSize(i, consumed); amount -= consumed;
        }
        inv.markDirty(); return true;
    }
    public boolean canStore(World world, ItemStack input) {
        for (BlockPos pos : storagePositions()) {
            IInventory inv = inventoryAt(world, pos);
            if (inv == null) continue;
            for (int i = 0; i < inv.getSizeInventory(); i++) {
                ItemStack slot = inv.getStackInSlot(i);
                if (slot.isEmpty() || ItemStack.areItemsEqual(slot, input)
                        && ItemStack.areItemStackTagsEqual(slot, input) && slot.getCount() + input.getCount() <= slot.getMaxStackSize()) return true;
            }
        }
        return false;
    }
    public boolean store(World world, ItemStack input) {
        if (!canStore(world, input)) return false;
        for (BlockPos pos : storagePositions()) {
            IInventory inv = inventoryAt(world, pos);
            if (inv == null) continue;
            for (int i = 0; i < inv.getSizeInventory(); i++) {
                ItemStack slot = inv.getStackInSlot(i);
                if (!slot.isEmpty() && ItemStack.areItemsEqual(slot, input)
                        && ItemStack.areItemStackTagsEqual(slot, input) && slot.getCount() + input.getCount() <= slot.getMaxStackSize()) {
                    slot.grow(input.getCount()); inv.markDirty(); return true;
                }
            }
            for (int i = 0; i < inv.getSizeInventory(); i++) if (inv.getStackInSlot(i).isEmpty()) {
                inv.setInventorySlotContents(i, input.copy()); inv.markDirty(); return true;
            }
        }
        return false;
    }
    public Item forgeTarget(World world) {
        if (!hasCompleted(BuildingPlan.SMITHY)) return null;
        Item[] items = { Items.IRON_AXE, Items.IRON_HOE, Items.IRON_PICKAXE };
        WorkerRole[] roles = { WorkerRole.LUMBERJACK, WorkerRole.FARMER, WorkerRole.BUILDER };
        for (int i = 0; i < items.length; i++) {
            boolean needed = false;
            for (Entity entity : world.loadedEntityList)
                if (entity instanceof EntityWorker && (((EntityWorker) entity).getRole() == roles[i]
                        || items[i] == Items.IRON_PICKAXE && ((EntityWorker) entity).getRole() == WorkerRole.MINER)) needed = true;
            if (needed && count(world, items[i], -1) == 0) return items[i];
        }
        return null;
    }
    public boolean craftBread(World world) {
        if (count(world, Items.WHEAT, -1) < 3 || !canStore(world, new ItemStack(Items.BREAD))) return false;
        int remaining = 3;
        for (BlockPos pos : storagePositions()) {
            IInventory inv = inventoryAt(world, pos);
            if (inv == null) continue;
            for (int slot = 0; slot < inv.getSizeInventory() && remaining > 0; slot++) {
                ItemStack stack = inv.getStackInSlot(slot);
                if (!stack.isEmpty() && stack.getItem() == Items.WHEAT) {
                    int used = Math.min(remaining, stack.getCount());
                    inv.decrStackSize(slot, used); remaining -= used;
                    inv.markDirty();
                }
            }
        }
        return remaining == 0 && store(world, new ItemStack(Items.BREAD));
    }
    public boolean hasForgeInputs(World world) {
        return count(world, Item.getItemFromBlock(Blocks.IRON_ORE), -1) >= 3
                && count(world, Items.COAL, -1) >= 1
                && countPlanks(world) + countLogs(world) * 4 >= 2;
    }
    public void refund(World world, WorkerTask.Kind kind) {
        ItemStack returned = kind == WorkerTask.Kind.BUILD_LOG ? new ItemStack(Blocks.LOG)
                : new ItemStack(Blocks.PLANKS, kind == WorkerTask.Kind.BUILD_CHEST
                        || kind == WorkerTask.Kind.BUILD_FURNACE ? 8 : 1);
        if (!store(world, returned)) {
            for (BlockPos pos : storagePositions()) if (world.isBlockLoaded(pos)) {
                world.spawnEntity(new EntityItem(world, pos.getX() + 0.5D,
                        pos.getY() + 1.0D, pos.getZ() + 0.5D, returned));
                break;
            }
        }
    }
    public void refund(World world, WorkerTask task) {
        if (task.kind != WorkerTask.Kind.BUILD_BLOCK) { refund(world, task.kind); return; }
        Block block = task.blockState.getBlock();
        ItemStack returned = block == Blocks.LOG || block == Blocks.LOG2 || block == Blocks.PLANKS
                ? new ItemStack(block, 1, block.damageDropped(task.blockState))
                : block == Blocks.CHEST ? new ItemStack(Blocks.PLANKS, 8)
                : block == Blocks.FURNACE ? new ItemStack(Blocks.COBBLESTONE, 8) : ItemStack.EMPTY;
        if (!returned.isEmpty() && !store(world, returned)) {
            BlockPos depotPos = foodStation(world);
            if (depotPos != null) world.spawnEntity(new EntityItem(world, depotPos.getX() + 0.5D,
                    depotPos.getY() + 1, depotPos.getZ() + 0.5D, returned));
        }
    }
    public boolean forge(World world, Item tool) {
        Item ore = Item.getItemFromBlock(Blocks.IRON_ORE);
        if (count(world, ore, -1) < 3 || count(world, Items.COAL, -1) < 1
                || countPlanks(world) + 4 * countLogs(world) < 2 || !canStore(world, new ItemStack(tool))) return false;
        for (int i = 0; i < 3; i++) take(world, Blocks.IRON_ORE);
        BlockPos coal = stationFor(world, Items.COAL, -1);
        if (coal == null || !takeAt(world, coal, Items.COAL, -1, 1)) return false;
        takePlank(world); takePlank(world);
        return store(world, new ItemStack(tool));
    }

    @Override public void readFromNBT(NBTTagCompound nbt) {
        depot = nbt.hasKey("depot") ? BlockPos.fromLong(nbt.getLong("depot")) : null;
        plankCredits = Math.max(0, Math.min(3, nbt.getInteger("plankCredits")));
        starterGranted = nbt.getBoolean("starterGranted");
        mineStoneProduced = nbt.getInteger("mineStoneProduced");
        mineOreProduced = nbt.getInteger("mineOreProduced");
        sites.clear(); population.clear(); meals.clear(); buildBacklog.clear(); reservedTrees.clear(); reservedMine.clear(); reservedPlanting.clear(); reservedFarm.clear(); roads.clear(); placedWood.clear();
        NBTTagList savedWood = nbt.getTagList("placedWood", 10);
        for (int i = 0; i < savedWood.tagCount(); i++) placedWood.add(BlockPos.fromLong(savedWood.getCompoundTagAt(i).getLong("pos")));
        NBTTagList storedRoads = nbt.getTagList("roads", 10);
        for (int i = 0; i < storedRoads.tagCount(); i++) roads.add(BlockPos.fromLong(storedRoads.getCompoundTagAt(i).getLong("pos")));
        forestMin = nbt.hasKey("forestMin") ? BlockPos.fromLong(nbt.getLong("forestMin")) : null;
        forestMax = nbt.hasKey("forestMax") ? BlockPos.fromLong(nbt.getLong("forestMax")) : null;
        NBTTagList backlog = nbt.getTagList("buildBacklog", 10);
        for (int i = 0; i < backlog.tagCount(); i++) {
            WorkerTask task = WorkerTask.load(backlog.getCompoundTagAt(i));
            if (task != null) buildBacklog.add(task);
        }
        NBTTagList storedSites = nbt.getTagList("sites", 10);
        for (int i = 0; i < storedSites.tagCount(); i++) {
            NBTTagCompound entry = storedSites.getCompoundTagAt(i);
            try {
                Site site = new Site(BlockPos.fromLong(entry.getLong("base")),
                        BuildingPlan.valueOf(entry.getString("type")), Math.max(0, entry.getInteger("remaining")), entry.getInteger("rotation"));
                site.nextMineBatch = entry.getLong("nextMineBatch");
                site.authored = entry.getBoolean("authored");
                site.preparationRemaining = Math.max(0, entry.getInteger("preparationRemaining"));
                site.complete = entry.getBoolean("complete"); sites.add(site);
            } catch (IllegalArgumentException ignored) { }
        }
        NBTTagList ids = nbt.getTagList("population", 10);
        for (int i = 0; i < ids.tagCount(); i++) {
            NBTTagCompound entry = ids.getCompoundTagAt(i);
            if (entry.hasUniqueId("id")) population.add(entry.getUniqueId("id"));
        }
        NBTTagList recorded = nbt.getTagList("meals", 10);
        for (int i = 0; i < recorded.tagCount(); i++) meals.add(recorded.getCompoundTagAt(i).getLong("tick"));
    }
    @Override public NBTTagCompound writeToNBT(NBTTagCompound nbt) {
        if (depot != null) nbt.setLong("depot", depot.toLong());
        if (forestMin != null) nbt.setLong("forestMin", forestMin.toLong());
        if (forestMax != null) nbt.setLong("forestMax", forestMax.toLong());
        NBTTagList backlog = new NBTTagList();
        for (WorkerTask task : buildBacklog) backlog.appendTag(task.save());
        nbt.setTag("buildBacklog", backlog);
        NBTTagList storedRoads = new NBTTagList();
        for (BlockPos road : roads) { NBTTagCompound entry = new NBTTagCompound(); entry.setLong("pos", road.toLong()); storedRoads.appendTag(entry); }
        nbt.setTag("roads", storedRoads);
        NBTTagList savedWood = new NBTTagList();
        for (BlockPos pos : placedWood) { NBTTagCompound entry = new NBTTagCompound(); entry.setLong("pos", pos.toLong()); savedWood.appendTag(entry); }
        nbt.setTag("placedWood", savedWood);
        nbt.setInteger("plankCredits", plankCredits);
        nbt.setBoolean("starterGranted", starterGranted);
        nbt.setInteger("mineStoneProduced", mineStoneProduced);
        nbt.setInteger("mineOreProduced", mineOreProduced);
        NBTTagList storedSites = new NBTTagList();
        for (Site site : sites) {
            NBTTagCompound entry = new NBTTagCompound();
            entry.setLong("base", site.base.toLong()); entry.setString("type", site.plan.name());
            entry.setInteger("remaining", site.remaining); entry.setBoolean("complete", site.complete);
            entry.setInteger("rotation", site.rotation); entry.setLong("nextMineBatch", site.nextMineBatch);
            entry.setBoolean("authored", site.authored);
            entry.setInteger("preparationRemaining", site.preparationRemaining);
            storedSites.appendTag(entry);
        }
        nbt.setTag("sites", storedSites);
        NBTTagList ids = new NBTTagList();
        for (UUID id : population) {
            NBTTagCompound entry = new NBTTagCompound(); entry.setUniqueId("id", id); ids.appendTag(entry);
        }
        nbt.setTag("population", ids);
        NBTTagList recorded = new NBTTagList();
        for (Long tick : meals) {
            NBTTagCompound entry = new NBTTagCompound(); entry.setLong("tick", tick); recorded.appendTag(entry);
        }
        nbt.setTag("meals", recorded);
        return nbt;
    }
}
