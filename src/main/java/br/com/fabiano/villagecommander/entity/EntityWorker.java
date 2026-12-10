package br.com.fabiano.villagecommander.entity;

import br.com.fabiano.villagecommander.world.VillageData;
import br.com.fabiano.villagecommander.world.BuildingPlan;
import br.com.fabiano.villagecommander.world.FarmingPlanner;
import br.com.fabiano.villagecommander.world.MineController;
import br.com.fabiano.villagecommander.world.GrowthBoost;
import br.com.fabiano.villagecommander.world.TreeClassifier;
import br.com.fabiano.villagecommander.world.StructureBlueprint;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityCreature;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemFood;
import net.minecraft.block.BlockCrops;
import java.util.List;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;

/** A small server-side state machine; all jobs and carried items are saved on the entity. */
public class EntityWorker extends EntityCreature {
    private static final UUID ROAD_BONUS = UUID.fromString("cc4c1fd0-1f18-4d1e-8525-52a06119c2a1");
    private final Deque<WorkerTask> jobs = new ArrayDeque<>();
    private final ItemStack[] cargo = new ItemStack[9];
    private boolean autoDeliver = true;
    private boolean carryingMaterial;
    private int loadedMaterials;
    private int idleTicks;
    private int stalledChecks;
    private int routeRetries;
    private BlockPos routeGoal;
    private BlockPos detourTarget;
    private int detourExpiresAt;
    private int hunger = 100;
    private WorkerRole role = WorkerRole.BUILDER;
    private BlockPos workplace;
    private ItemStack tool = ItemStack.EMPTY;
    private int forgeProgress;
    private boolean seekingFood;
    private double previousX, previousZ;
    private String activity = "Aguardando ordens";

    public EntityWorker(World world) {
        super(world);
        setSize(0.6F, 1.95F);
        for (int i = 0; i < cargo.length; i++) cargo[i] = ItemStack.EMPTY;
        this.enablePersistence();
    }

    @Override
    protected void applyEntityAttributes() {
        super.applyEntityAttributes();
        getEntityAttribute(SharedMonsterAttributes.MOVEMENT_SPEED).setBaseValue(0.32D);
        getEntityAttribute(SharedMonsterAttributes.MAX_HEALTH).setBaseValue(20D);
        getEntityAttribute(SharedMonsterAttributes.FOLLOW_RANGE).setBaseValue(32D);
    }

    public void addJob(WorkerTask job) { jobs.addLast(job); }
    public void clearJobs() { jobs.clear(); carryingMaterial = false; loadedMaterials = 0; getNavigator().clearPath(); }
    public int jobCount() { return jobs.size(); }
    public boolean hasTreeJob(BlockPos root) {
        for (WorkerTask job : jobs)
            if (job.kind == WorkerTask.Kind.REPLANT && job.target.equals(root)
                    || job.kind == WorkerTask.Kind.HARVEST && root.equals(job.site)) return true;
        return false;
    }
    public WorkerTask currentJob() { return jobs.peekFirst(); }
    public boolean hasMineJob(BlockPos target) {
        for (WorkerTask job : jobs)
            if ((job.kind == WorkerTask.Kind.MINE_ORE || job.kind == WorkerTask.Kind.MINE_STONE)
                    && job.target.equals(target)) return true;
        return false;
    }
    public boolean hasPlantingJob(BlockPos target) {
        for (WorkerTask job : jobs)
            if (job.kind == WorkerTask.Kind.REFOREST && job.target.equals(target)) return true;
        return false;
    }
    public boolean hasFarmJob(BlockPos target) {
        for (WorkerTask job : jobs) if (job.target.equals(target)
                && (job.kind.name().startsWith("FARM_") && job.kind != WorkerTask.Kind.FARM_BREAD)) return true;
        return false;
    }
    public String getActivity() { return activity; }
    public int getHunger() { return hunger; }
    public boolean isSeekingFood() { return seekingFood; }
    public WorkerRole getRole() { return role; }
    public BlockPos getWorkplace() { return workplace; }
    public int getToolHealth() { return tool.isEmpty() || tool.getItem() != role.tool ? 0
            : 100 * (tool.getMaxDamage() - tool.getItemDamage()) / tool.getMaxDamage(); }
    public void setRole(WorkerRole next, VillageData village) {
        if (role == next) return;
        releaseJobs(village);
        if (!tool.isEmpty()) {
            if (!village.store(world, tool)) entityDropItem(tool.copy(), 0.2F);
            tool = ItemStack.EMPTY;
        }
        role = next; forgeProgress = 0;
        workplace = findWorkplace(village);
        activity = "Nova função: " + next.title;
    }
    public void releaseJobs(VillageData village) {
        int outstanding = loadedMaterials > 0 ? loadedMaterials : carryingMaterial ? 1 : 0;
        for (WorkerTask job : jobs) if (outstanding-- > 0) village.refund(world, job);
        for (WorkerTask job : jobs) {
            if (job.kind.name().startsWith("BUILD_") || job.kind == WorkerTask.Kind.CLEAR_TERRAIN
                    || job.kind == WorkerTask.Kind.FILL_TERRAIN) village.addBacklog(job);
            else if (job.kind == WorkerTask.Kind.REPLANT) village.releaseTree(job.target);
            else if (job.kind == WorkerTask.Kind.REFOREST) village.releasePlanting(job.target);
            else if (job.kind == WorkerTask.Kind.MINE_ORE || job.kind == WorkerTask.Kind.MINE_STONE) village.releaseMine(job.target);
            else if (job.kind == WorkerTask.Kind.HARVEST && job.site != null) village.releaseTree(job.site);
            else if (job.kind.name().startsWith("FARM_") && job.kind != WorkerTask.Kind.FARM_BREAD)
                village.releaseFarm(job.target);
        }
        clearJobs();
    }
    public int carriedLogs() {
        int count = 0;
        for (ItemStack stack : cargo) if (!stack.isEmpty()) count += stack.getCount();
        return count;
    }
    private int deliverableCount() {
        int count = 0;
        for (ItemStack stack : cargo) if (!stack.isEmpty()
                && !(role == WorkerRole.LUMBERJACK && stack.getItem() == Item.getItemFromBlock(Blocks.SAPLING)))
            count += stack.getCount();
        return count;
    }
    public boolean isAutoDeliver() { return autoDeliver; }
    public void setAutoDeliver(boolean value) { autoDeliver = value; }

    @Override
    public void onLivingUpdate() {
        super.onLivingUpdate();
        if (world.isRemote) return;
        VillageData village = VillageData.get(world);
        updateRoadSpeed(village);
        if (ticksExisted % 10 != 0) return;
        village.registerWorker(getUniqueID());
        WorkerTask job = jobs.peekFirst();
        // Pause the queue and carried building material. Resume exactly the same job after a meal.
        if (ticksExisted % (job == null ? 300 : 180) == 0 && hunger > 0) hunger--;
        if (hunger <= 25) seekingFood = true;
        if (seekingFood) {
            eat(village);
            return;
        }
        if (autoDeliver && deliverableCount() >= 192 && (job == null || job.kind == WorkerTask.Kind.HARVEST
                || job.kind == WorkerTask.Kind.FARM_HARVEST)) { deliver(village); return; }
        if (job == null && autoDeliver && deliverableCount() > 0) { deliver(village); return; }
        if (job == null) {
            autonomous(village);
            job = jobs.peekFirst();
        }
        if (job == null) return;
        if (!world.isBlockLoaded(job.target)) { activity = "Área descarregada"; return; }
        if (role.tool != null && !equip(village)) return;
        if (job.kind == WorkerTask.Kind.HARVEST) harvest(job, village);
        else if (job.kind == WorkerTask.Kind.REPLANT) replant(job, village);
        else if (job.kind == WorkerTask.Kind.REFOREST) reforest(job, village);
        else if (job.kind == WorkerTask.Kind.FOREST_TEND || job.kind == WorkerTask.Kind.FARM_TEND) tend(job, village);
        else if (job.kind == WorkerTask.Kind.MINE_ORE || job.kind == WorkerTask.Kind.MINE_STONE) mine(job, village);
        else if (job.kind == WorkerTask.Kind.FARM_BREAD) bake(job, village);
        else if (job.kind == WorkerTask.Kind.FARM_TILL || job.kind == WorkerTask.Kind.FARM_HARVEST
                || job.kind == WorkerTask.Kind.FARM_WHEAT || job.kind == WorkerTask.Kind.FARM_CARROT
                || job.kind == WorkerTask.Kind.FARM_POTATO) farm(job, village);
        else build(job, village);
    }

    private void updateRoadSpeed(VillageData village) {
        BlockPos underFeet = new BlockPos(Math.floor(posX), Math.floor(getEntityBoundingBox().minY) - 1, Math.floor(posZ));
        boolean onRoad = onGround && village.isRoad(world, underFeet);
        net.minecraft.entity.ai.attributes.IAttributeInstance speed = getEntityAttribute(SharedMonsterAttributes.MOVEMENT_SPEED);
        AttributeModifier active = speed.getModifier(ROAD_BONUS);
        if (onRoad && active == null)
            speed.applyModifier(new AttributeModifier(ROAD_BONUS, "Village road bonus", 0.25D, 1).setSaved(false));
        if (!onRoad && active != null) speed.removeModifier(active);
    }

    private BlockPos findWorkplace(VillageData village) {
        switch (role) {
            case LUMBERJACK: return village.nearestSite(BuildingPlan.LUMBER_HUT, getPosition());
            case FARMER: return village.nearestSite(BuildingPlan.FIELD, getPosition());
            case BLACKSMITH: return village.nearestSite(BuildingPlan.SMITHY, getPosition());
            case MINER: return village.nearestSite(BuildingPlan.MINE, getPosition());
            default: return village.getDepot();
        }
    }
    private void autonomous(VillageData village) {
        if (workplace == null) workplace = findWorkplace(village);
        switch (role) {
            case BUILDER:
                if (village.getDepot() == null && village.storagePositions().isEmpty()) {
                    activity = "Construtor precisa de depósito"; return;
                }
                WorkerTask waiting = village.pollBacklog();
                if (waiting != null) {
                    jobs.add(waiting);
                    if (waiting.kind.name().startsWith("BUILD_")) for (int i = 1; i < 8; i++) {
                        WorkerTask next = village.pollBacklog();
                        if (next == null) break;
                        if (!waiting.site.equals(next.site) || !next.kind.name().startsWith("BUILD_")) {
                            village.addBacklog(next); break;
                        }
                        jobs.add(next);
                    }
                }
                else activity = "Aguardando obras";
                break;
            case LUMBERJACK:
                if (!village.isSiteComplete(BuildingPlan.LUMBER_HUT, workplace)) {
                    workplace = findWorkplace(village);
                    if (workplace == null) { activity = "Aguardando cabana de lenhador"; return; }
                }
                if (!village.hasForest()) { activity = "Aguardando área de floresta (H)"; return; }
                if (ticksExisted % 80 != 0) return;
                BlockPos root = village.findTree(world);
                if (root == null) {
                    BlockPos empty = village.findPlantingSpot(world);
                    if (empty != null) {
                        int variant = saplingVariant(village);
                        if (variant >= 0) jobs.add(new WorkerTask(WorkerTask.Kind.REFOREST, empty, null, variant));
                        else { village.releasePlanting(empty); activity = "Reflorestamento: aguardando mudas"; }
                    } else {
                        BlockPos sapling = village.findSapling(world);
                        if (sapling != null) jobs.add(new WorkerTask(WorkerTask.Kind.FOREST_TEND, sapling, null));
                        else activity = "Floresta em regeneração";
                    }
                    return;
                }
                int variant = world.getBlockState(root).getBlock() == Blocks.LOG2 ? 4 : 0;
                variant += world.getBlockState(root).getBlock().damageDropped(world.getBlockState(root)) % 4;
                for (BlockPos pos : TreeClassifier.logs(world, village, root)) {
                    if (village.inForest(pos)) jobs.add(new WorkerTask(WorkerTask.Kind.HARVEST, pos, root, variant));
                }
                jobs.add(new WorkerTask(WorkerTask.Kind.REPLANT, root, null, variant));
                break;
            case FARMER:
                if (!village.isSiteComplete(BuildingPlan.FIELD, workplace)) {
                    workplace = findWorkplace(village);
                    if (workplace == null) { activity = "Aguardando campo agrícola"; return; }
                }
                if (ticksExisted % 40 != 0) return;
                WorkerTask task = FarmingPlanner.next(world, village, workplace);
                if (task != null) { village.claimFarm(task.target); jobs.add(task); }
                else if (village.count(world, net.minecraft.init.Items.WHEAT, -1) >= 3
                        && village.canStore(world, new ItemStack(net.minecraft.init.Items.BREAD))) {
                    BlockPos storage = village.stationFor(world, net.minecraft.init.Items.WHEAT, -1);
                    if (storage != null) jobs.add(new WorkerTask(WorkerTask.Kind.FARM_BREAD, storage, null));
                } else activity = "Aguardando crescimento das culturas";
                break;
            case BLACKSMITH:
                smith(village);
                break;
            case MINER:
                if (!village.isSiteComplete(BuildingPlan.MINE, workplace)) workplace = findWorkplace(village);
                if (workplace == null) { activity = "Aguardando mina construída"; return; }
                if (ticksExisted % 40 == 0) {
                    WorkerTask target = village.mineJob(world, workplace);
                    if (target != null) jobs.add(target);
                }
                break;
            default: break;
        }
    }

    private boolean equip(VillageData village) {
        if (!tool.isEmpty() && tool.getItem() == role.tool) return true;
        BlockPos station = village.stationFor(world, role.tool, -1);
        if (station == null) return true; // Work by hand, at half the rate.
        if (!nearHorizontal(station, 2.6D)) {
            activity = "Buscando ferramenta de ferro";
            approach(station.getX() + 0.5D, station.getY(), station.getZ() + 0.5D);
            return false;
        }
        if (village.takeAt(world, station, role.tool, -1, 1)) {
            tool = new ItemStack(role.tool);
            activity = "Equipando ferramenta";
        }
        return true;
    }
    private boolean readyToWork() { return !tool.isEmpty() && tool.getItem() == role.tool || ticksExisted % 20 == 0; }
    private void wearTool() {
        if (!tool.isEmpty() && tool.getItem() == role.tool) {
            tool.damageItem(1, this);
            if (tool.isEmpty()) activity = "Ferramenta quebrada";
        }
    }
    private void smith(VillageData village) {
        if (!village.isSiteComplete(BuildingPlan.SMITHY, workplace)) workplace = findWorkplace(village);
        BlockPos smithy = workplace;
        if (smithy == null) { activity = "Aguardando ferraria"; return; }
        Item wanted = village.forgeTarget(world);
        if (wanted == null) { forgeProgress = 0; activity = "Ferraria abastecida"; return; }
        BlockPos furnace = village.smithyFurnace(smithy);
        if (furnace == null) { activity = "Ferraria sem fornalha"; return; }
        if (!world.isBlockLoaded(furnace) || world.getBlockState(furnace).getBlock() != Blocks.FURNACE) {
            activity = "Forno indisponível"; return;
        }
        if (!nearHorizontal(furnace, 2.6D)) {
            activity = "Indo à ferraria";
            approach(furnace.getX() + 0.5D, furnace.getY(), furnace.getZ() + 0.5D);
            return;
        }
        if (!village.hasForgeInputs(world)) { forgeProgress = 0; activity = "Aguardando ferro/carvão"; return; }
        forgeProgress += 10;
        activity = "Forjando ferramenta " + forgeProgress + "/120";
        if (forgeProgress >= 120) {
            if (village.forge(world, wanted)) activity = "Ferramenta produzida";
            else activity = "Armazém cheio ou sem materiais";
            forgeProgress = 0;
        }
    }

    private void eat(VillageData village) {
        BlockPos station = village.foodStation(world);
        if (station == null) { activity = "Sem alimento ou depósito"; getNavigator().clearPath(); return; }
        if (!nearHorizontal(station, 2.6D)) {
            activity = "Indo buscar alimento";
            approach(station.getX() + 0.5D, station.getY(), station.getZ() + 0.5D);
            return;
        }
        int nutrition = village.eatAt(world, station);
        if (nutrition <= 0) { activity = "Aguardando alimento"; return; }
        hunger = Math.min(100, hunger + nutrition * 5);
        activity = "Alimentando-se";
        if (hunger >= 70) { seekingFood = false; getNavigator().clearPath(); }
    }

    private void harvest(WorkerTask job, VillageData village) {
        if (job.site == null || village.isProtectedWood(job.target) || !village.inForest(job.target)
                || Math.abs(job.target.getX() - job.site.getX()) > 5
                || Math.abs(job.target.getZ() - job.site.getZ()) > 5
                || job.target.getY() < job.site.getY() || job.target.getY() > job.site.getY() + 27
                || job.target.equals(job.site) && world.isBlockLoaded(job.site) && isLog(world.getBlockState(job.site))
                && !TreeClassifier.isTree(world, village, job.site)) {
            BlockPos root = job.site;
            jobs.removeIf(task -> task.kind == WorkerTask.Kind.HARVEST && root != null && root.equals(task.site)
                    || task.kind == WorkerTask.Kind.REPLANT && root != null && root.equals(task.target));
            if (root != null) village.releaseTree(root);
            activity = "Tronco protegido; corte cancelado";
            return;
        }
        IBlockState state = world.getBlockState(job.target);
        if (!isLog(state)) {
            jobs.pollFirst();
            if (jobs.peekFirst() != null && jobs.peekFirst().kind == WorkerTask.Kind.REPLANT)
                recoverSapling(job);
            activity = "Tronco já coletado"; return;
        }
        if (carriedLogs() >= 9 * 64) {
            if (autoDeliver) deliver(village);
            else activity = "Inventário cheio";
            return;
        }
        // Moving beside a trunk is enough even for the upper logs of the same tree.
        BlockPos foot = job.site;
        if (!nearHorizontal(foot, 2.8D) || Math.abs(posY - foot.getY()) > 2.5D) {
            activity = "Indo cortar madeira";
            approach(foot.getX() + 1.5D, foot.getY(), foot.getZ() + 1.5D);
            return;
        }
        // Produce a common oak stockpile while retaining the original species in the replant task.
        ItemStack drop = new ItemStack(Blocks.LOG, 1, 0);
        if (!canStore(drop)) {
            if (autoDeliver) deliver(village);
            else activity = "Inventário cheio";
            return;
        }
        if (readyToWork() && world.destroyBlock(job.target, false)) {
            store(drop);
            wearTool();
            jobs.pollFirst();
            // One guaranteed sapling represents a seedling recovered from this tree's foliage.
            WorkerTask next = jobs.peekFirst();
            if (job.site != null && next != null && next.kind == WorkerTask.Kind.REPLANT
                    && next.target.equals(job.site)) {
                recoverSapling(job);
            }
            activity = "Cortando árvore";
        }
    }

    private void recoverSapling(WorkerTask harvested) {
        ItemStack seedling = new ItemStack(Blocks.SAPLING, 1, harvested.variant);
        if (canStore(seedling)) store(seedling);
    }

    private void build(WorkerTask job, VillageData village) {
        if (job.kind == WorkerTask.Kind.CLEAR_TERRAIN || job.kind == WorkerTask.Kind.FILL_TERRAIN) {
            BlockPos access = job.target;
            if (!nearHorizontal(access, 2.8D) || Math.abs(posY - access.getY()) > 2.5D) {
                activity = "Preparando terreno"; approach(access.getX() + 1.5D, access.getY(), access.getZ() + 1.5D);
                return;
            }
            if (!readyToWork()) return;
            if (job.kind == WorkerTask.Kind.CLEAR_TERRAIN) {
                Block block = world.getBlockState(job.target).getBlock();
                if (StructureBlueprint.natural(block) || VillageData.isSoftPlant(block))
                    world.setBlockState(job.target, Blocks.AIR.getDefaultState(), 3);
            } else if (world.isAirBlock(job.target)
                    && StructureBlueprint.natural(world.getBlockState(job.target.down()).getBlock()))
                world.setBlockState(job.target, Blocks.DIRT.getDefaultState(), 3);
            jobs.pollFirst(); village.terrainPrepared(job.site); wearTool();
            return;
        }
        BlockPos depot = village.materialStation(world, job.kind);
        if (depot == null) { activity = "Sem depósito válido"; return; }
        BlockPos site = job.site == null ? job.target : job.site;
        boolean replaceSoil = job.kind == WorkerTask.Kind.BUILD_BLOCK && job.target.getY() <= site.getY()
                && (world.getBlockState(job.target).getBlock() == Blocks.DIRT
                || world.getBlockState(job.target).getBlock() == Blocks.GRASS
                || world.getBlockState(job.target).getBlock() == Blocks.STONE
                || world.getBlockState(job.target).getBlock() == Blocks.GRAVEL
                || world.getBlockState(job.target).getBlock() == Blocks.GRASS_PATH);
        if (!world.isAirBlock(job.target) && !world.getBlockState(job.target).getMaterial().isReplaceable() && !replaceSoil) {
            activity = "Obra obstruída; remova o bloco";
            return;
        }
        if (loadedMaterials <= 0 && !carryingMaterial) {
            if (!nearHorizontal(depot, 2.6D)) {
                activity = "Buscando material no depósito";
                approach(depot.getX() + 0.5D, depot.getY(), depot.getZ() + 0.5D);
                return;
            }
            for (WorkerTask candidate : jobs) {
                if (loadedMaterials >= 8 || !candidate.kind.name().startsWith("BUILD_")) break;
                if (!village.consume(world, candidate)) break;
                loadedMaterials++;
            }
            if (loadedMaterials == 0) { activity = "Aguardando material no depósito"; return; }
            carryingMaterial = true;
        }

        BlockPos access = site.add(-1, village.isAuthoredSite(site) ? 1 : 0, -1);
        if (!nearHorizontal(access, 2.3D)) {
            activity = "Indo construir " + village.siteName(site);
            approach(access.getX() + 0.5D, access.getY(), access.getZ() + 0.5D);
            return;
        }
        Block block = job.kind == WorkerTask.Kind.BUILD_LOG ? Blocks.LOG
                : job.kind == WorkerTask.Kind.BUILD_CHEST ? Blocks.CHEST
                : job.kind == WorkerTask.Kind.BUILD_FURNACE ? Blocks.FURNACE : Blocks.PLANKS;
        net.minecraft.block.state.IBlockState placed = job.kind == WorkerTask.Kind.BUILD_BLOCK ? job.blockState : block.getDefaultState();
        if (readyToWork() && world.setBlockState(job.target, placed, 3)) {
            jobs.pollFirst();
            loadedMaterials = Math.max(0, loadedMaterials - 1);
            carryingMaterial = loadedMaterials > 0;
            village.blockPlaced(world, site);
            wearTool();
            activity = "Construindo " + village.siteName(site);
        }
    }

    private void replant(WorkerTask job, VillageData village) {
        BlockPos root = job.target;
        Item sapling = Item.getItemFromBlock(Blocks.SAPLING);
        if (!world.isAirBlock(root)) {
            if (world.getBlockState(root).getBlock() == Blocks.LEAVES
                    || world.getBlockState(root).getBlock() == Blocks.LEAVES2) world.destroyBlock(root, false);
            else { jobs.pollFirst(); village.releaseTree(root); activity = "Local da muda obstruído"; return; }
        }
        if (!hasCargo(sapling, job.variant)) {
            BlockPos station = village.stationFor(world, sapling, job.variant);
            if (station == null) {
                jobs.pollFirst(); village.releaseTree(root);
                activity = "Sem muda para replantio; continuando a floresta";
                return;
            }
            if (!nearHorizontal(station, 2.6D)) {
                activity = "Buscando muda";
                approach(station.getX() + 0.5D, station.getY(), station.getZ() + 0.5D); return;
            }
            ItemStack seedling = new ItemStack(sapling, 1, job.variant);
            if (!canStore(seedling)) { if (autoDeliver) deliver(village); else activity = "Inventário cheio"; return; }
            if (village.takeAt(world, station, sapling, job.variant, 1)) store(seedling);
            return;
        }
        if (!nearHorizontal(root, 2.8D)) {
            activity = "Indo replantar árvore";
            approach(root.getX() + 1.5D, root.getY(), root.getZ() + 1.5D); return;
        }
        if (world.setBlockState(root, Blocks.SAPLING.getStateFromMeta(job.variant), 3)) {
            consumeCargo(sapling, job.variant);
            jobs.pollFirst(); village.releaseTree(root);
            activity = "Replantando a mesma espécie";
        }
    }

    private int saplingVariant(VillageData village) {
        Item seed = Item.getItemFromBlock(Blocks.SAPLING);
        for (int variant = 0; variant < 6; variant++)
            if (hasCargo(seed, variant) || village.stationFor(world, seed, variant) != null) return variant;
        return -1;
    }

    private void reforest(WorkerTask job, VillageData village) {
        BlockPos root = job.target;
        Item seed = Item.getItemFromBlock(Blocks.SAPLING);
        if (!world.isBlockLoaded(root) || !world.isAirBlock(root)
                || !(world.getBlockState(root.down()).getBlock() == Blocks.DIRT
                || world.getBlockState(root.down()).getBlock() == Blocks.GRASS)) {
            jobs.pollFirst(); village.releasePlanting(root); activity = "Solo indisponível para muda"; return;
        }
        if (!hasCargo(seed, job.variant)) {
            BlockPos station = village.stationFor(world, seed, job.variant);
            if (station == null) {
                jobs.pollFirst(); village.releasePlanting(root); activity = "Sem mudas para reflorestar"; return;
            }
            if (!nearHorizontal(station, 2.6D)) {
                activity = "Buscando mudas para reflorestar";
                approach(station.getX() + 0.5D, station.getY(), station.getZ() + 0.5D); return;
            }
            if (!canStore(new ItemStack(seed, 1, job.variant))) {
                if (autoDeliver) deliver(village); else activity = "Inventário cheio";
                return;
            }
            if (village.takeAt(world, station, seed, job.variant, 1)) store(new ItemStack(seed, 1, job.variant));
            return;
        }
        if (!nearHorizontal(root, 2.8D) || Math.abs(posY - root.getY()) > 2) {
            activity = "Reflorestando área";
            approach(root.getX() + 1.5D, root.getY(), root.getZ() + 1.5D); return;
        }
        if (world.setBlockState(root, Blocks.SAPLING.getStateFromMeta(job.variant), 3)) {
            consumeCargo(seed, job.variant);
            jobs.pollFirst(); village.releasePlanting(root);
            activity = "Muda plantada na floresta";
        }
    }

    private void tend(WorkerTask job, VillageData village) {
        if (!world.isBlockLoaded(job.target)) { jobs.pollFirst(); return; }
        if (!nearHorizontal(job.target, 2.8D) || Math.abs(posY - job.target.getY()) > 2) {
            activity = job.kind == WorkerTask.Kind.FARM_TEND ? "Indo cuidar do campo" : "Indo cuidar das mudas";
            approach(job.target.getX() + 1.5D, job.target.getY(), job.target.getZ() + 1.5D); return;
        }
        activity = job.kind == WorkerTask.Kind.FARM_TEND ? "Cuidando do crescimento" : "Cuidando do reflorestamento";
        if (ticksExisted % 100 != 0) return;
        GrowthBoost.tend(world, village, role, job.target, workplace, rand);
        jobs.pollFirst();
        if (job.kind == WorkerTask.Kind.FARM_TEND) village.releaseFarm(job.target);
    }

    private void mine(WorkerTask job, VillageData village) {
        int rotation = village.rotationOf(job.site);
        BlockPos entry = MineController.entry(job.site, rotation, village.isAuthoredSite(job.site));
        if (!world.isBlockLoaded(entry) || !world.isBlockLoaded(job.target)) {
            activity = "Mina descarregada"; return;
        }
        if (!nearHorizontal(entry, 2.4D) || Math.abs(posY - entry.getY()) > 1.5D) {
            activity = "Descendo à mina";
            approach(entry.getX() + 0.5D, entry.getY(), entry.getZ() + 0.5D); return;
        }
        Block block = world.getBlockState(job.target).getBlock();
        if (!(job.kind == WorkerTask.Kind.MINE_STONE ? block == Blocks.STONE : MineController.isGenerated(block))) {
            jobs.pollFirst(); village.releaseMine(job.target); return;
        }
        if (!nearHorizontal(job.target, 2.2D)) {
            activity = "Indo à frente de extração";
            double x = job.target.getX() + (job.target.getX() < entry.getX() ? 1.5D : -0.5D);
            approach(x, entry.getY(), job.target.getZ() + 0.5D); return;
        }
        ItemStack output = block == Blocks.STONE ? new ItemStack(Blocks.COBBLESTONE)
                : block == Blocks.COAL_ORE ? new ItemStack(net.minecraft.init.Items.COAL)
                : block == Blocks.DIAMOND_ORE ? new ItemStack(net.minecraft.init.Items.DIAMOND)
                : block == Blocks.EMERALD_ORE ? new ItemStack(net.minecraft.init.Items.EMERALD)
                : new ItemStack(block);
        if (!canStore(output)) {
            if (autoDeliver) deliver(village); else activity = "Inventário da mina cheio";
            return;
        }
        if (!readyToWork()) return;
        if (world.destroyBlock(job.target, false)) {
            store(output); wearTool(); jobs.pollFirst(); village.releaseMine(job.target);
            village.recordMineYield(block == Blocks.STONE);
            activity = block == Blocks.STONE ? "Coletando pedra" : "Extraindo minério";
        }
    }

    private void bake(WorkerTask job, VillageData village) {
        if (!nearHorizontal(job.target, 2.6D)) {
            activity = "Levando trigo ao depósito";
            approach(job.target.getX() + 0.5D, job.target.getY(), job.target.getZ() + 0.5D);
            return;
        }
        if (village.craftBread(world)) activity = "Produzindo pão da colheita";
        else activity = "Aguardando trigo/espaço para pão";
        jobs.pollFirst();
    }

    private void farm(WorkerTask job, VillageData village) {
        BlockPos crop = job.target;
        if (job.kind == WorkerTask.Kind.FARM_HARVEST) {
            IBlockState state = world.getBlockState(crop);
            if (!(state.getBlock() instanceof BlockCrops)
                    || !((BlockCrops) state.getBlock()).isMaxAge(state)) { finishFarm(village); return; }
            List<ItemStack> drops = state.getBlock().getDrops(world, crop, state, 0);
            if (autoDeliver && carriedLogs() >= 192 || !canStoreAll(drops)) {
                if (autoDeliver) deliver(village); else activity = "Inventário agrícola cheio";
                return;
            }
            if (!nearHorizontal(crop, 2.8D)) {
                activity = "Indo colher"; approach(crop.getX() + 0.5D, crop.getY(), crop.getZ() + 0.5D); return;
            }
            if (!readyToWork()) return;
            if (world.destroyBlock(crop, false)) {
                for (ItemStack drop : drops) store(drop);
                wearTool(); finishFarm(village); activity = "Colhendo alimentos";
            }
            return;
        }
        if (job.kind == WorkerTask.Kind.FARM_TILL
                && VillageData.isSoftPlant(world.getBlockState(crop).getBlock())) {
            if (!nearHorizontal(crop, 2.8D)) {
                activity = "Limpando campo"; approach(crop.getX() + 0.5D, crop.getY(), crop.getZ() + 0.5D); return;
            }
            if (readyToWork()) {
                world.setBlockState(crop, Blocks.AIR.getDefaultState(), 3);
                wearTool(); activity = "Removendo vegetação";
            }
            return;
        }
        if (!world.isAirBlock(crop)) { finishFarm(village); return; }
        if (job.kind == WorkerTask.Kind.FARM_TILL) {
            Block below = world.getBlockState(crop.down()).getBlock();
            if (below != Blocks.DIRT && below != Blocks.GRASS) { finishFarm(village); return; }
            if (!nearHorizontal(crop, 2.8D)) {
                activity = "Indo arar campo"; approach(crop.getX() + 0.5D, crop.getY(), crop.getZ() + 0.5D); return;
            }
            if (readyToWork() && world.setBlockState(crop.down(), Blocks.FARMLAND.getDefaultState(), 3)) {
                wearTool(); finishFarm(village); activity = "Arando terra";
            }
            return;
        }
        if (world.getBlockState(crop.down()).getBlock() != Blocks.FARMLAND) { finishFarm(village); return; }
        Item seed = FarmingPlanner.seed(job.kind);
        if (!hasCargo(seed, -1)) {
            BlockPos station = village.stationFor(world, seed, -1);
            if (station == null) { activity = "Aguardando sementes/raízes"; return; }
            if (!nearHorizontal(station, 2.6D)) {
                activity = "Buscando sementes";
                approach(station.getX() + 0.5D, station.getY(), station.getZ() + 0.5D); return;
            }
            ItemStack planting = new ItemStack(seed);
            if (!canStore(planting)) { if (autoDeliver) deliver(village); else activity = "Inventário cheio"; return; }
            if (village.takeAt(world, station, seed, -1, 1)) store(planting);
            return;
        }
        if (!nearHorizontal(crop, 2.8D)) {
            activity = "Indo plantar"; approach(crop.getX() + 0.5D, crop.getY(), crop.getZ() + 0.5D); return;
        }
        if (world.setBlockState(crop, FarmingPlanner.crop(job.kind).getDefaultState(), 3)) {
            consumeCargo(seed, -1); finishFarm(village); activity = "Plantando cultura";
        }
    }

    private void finishFarm(VillageData village) {
        WorkerTask finished = jobs.pollFirst();
        if (finished != null) village.releaseFarm(finished.target);
    }

    private boolean hasCargo(Item item, int meta) {
        for (ItemStack stack : cargo) if (!stack.isEmpty() && stack.getItem() == item
                && (meta < 0 || stack.getMetadata() == meta)) return true;
        return false;
    }
    private void consumeCargo(Item item, int meta) {
        for (int i = 0; i < cargo.length; i++) if (!cargo[i].isEmpty() && cargo[i].getItem() == item
                && (meta < 0 || cargo[i].getMetadata() == meta)) {
            cargo[i].shrink(1); if (cargo[i].isEmpty()) cargo[i] = ItemStack.EMPTY; return;
        }
    }
    private boolean canStoreAll(List<ItemStack> drops) {
        ItemStack[] simulated = cargoCopy();
        for (ItemStack drop : drops) if (!insert(simulated, drop)) return false;
        return true;
    }

    private boolean nearHorizontal(BlockPos target, double radius) {
        double dx = posX - target.getX() - 0.5D;
        double dz = posZ - target.getZ() - 0.5D;
        return dx * dx + dz * dz <= radius * radius && Math.abs(posY - target.getY()) < 4.0D;
    }

    private void approach(double x, double y, double z) {
        BlockPos goal = new BlockPos(x, y, z);
        BlockPos pathGoal = walkableNear(goal);
        if (!goal.equals(routeGoal)) {
            routeGoal = goal; stalledChecks = 0; routeRetries = 0;
            detourTarget = null;
            previousX = posX; previousZ = posZ;
            getNavigator().clearPath();
        }
        if (detourTarget != null) {
            if (nearHorizontal(detourTarget, 1.0D) || ticksExisted >= detourExpiresAt) detourTarget = null;
            else return;
        }
        double traveled = Math.hypot(posX - previousX, posZ - previousZ);
        stalledChecks = traveled < 0.12D ? stalledChecks + 1 : 0;
        if (traveled >= 0.12D) routeRetries = 0;
        previousX = posX; previousZ = posZ;
        if (stalledChecks == 4 && clearNearbyLeaves(x, z)) {
            stalledChecks = 0;
            getNavigator().clearPath();
            activity = "Abrindo caminho nas folhas";
        }
        if (stalledChecks >= 8 && stalledChecks % 8 == 0) {
            routeRetries++;
            getNavigator().clearPath();
            // Try a nearby walkable waypoint before asking the navigator for the final goal again.
            BlockPos waypoint = detour(pathGoal);
            if (waypoint != null && routeRetries <= 3) {
                detourTarget = waypoint;
                detourExpiresAt = ticksExisted + 60;
                getNavigator().tryMoveToXYZ(waypoint.getX() + 0.5D, waypoint.getY(), waypoint.getZ() + 0.5D, 1.0D);
                activity = "Procurando desvio (" + routeRetries + "/3)";
                return;
            }
        }
        if (routeRetries > 3) {
            activity = "Caminho bloqueado";
            // A later tick retries in case the terrain changes, while the HUD keeps the warning.
            if (stalledChecks % 40 == 0) { routeRetries = 2; getNavigator().clearPath(); }
            return;
        }
        if (idleTicks++ % 4 == 0 || getNavigator().noPath())
            getNavigator().tryMoveToXYZ(pathGoal.getX() + 0.5D, pathGoal.getY(), pathGoal.getZ() + 0.5D, 1.0D);
    }

    private boolean walkable(BlockPos pos) {
        return world.isBlockLoaded(pos) && world.isBlockLoaded(pos.down()) && world.isBlockLoaded(pos.up())
                && world.getBlockState(pos).getMaterial().isReplaceable()
                && world.getBlockState(pos.up()).getMaterial().isReplaceable()
                && world.getBlockState(pos.down()).getMaterial().blocksMovement();
    }
    private BlockPos walkableNear(BlockPos goal) {
        BlockPos best = goal;
        double score = Double.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
            for (int dy = -2; dy <= 2; dy++) {
                BlockPos candidate = goal.add(dx, dy, dz);
                if (!walkable(candidate)) continue;
                double cost = dx * dx + dz * dz + dy * dy * 1.5D
                        + candidate.distanceSq(getPosition()) * 0.01D;
                if (cost < score) { score = cost; best = candidate; }
            }
        return best;
    }
    private BlockPos detour(BlockPos goal) {
        BlockPos center = getPosition();
        BlockPos best = null;
        double score = Double.MAX_VALUE;
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) for (int dy = -2; dy <= 2; dy++) {
            if (Math.abs(dx) + Math.abs(dz) < 2) continue;
            BlockPos pos = center.add(dx, dy, dz);
            if (!walkable(pos)) continue;
            double candidate = pos.distanceSq(goal) + Math.abs(dy) * 2
                    + (routeRetries % 2 == 0 ? dx : dz) * 0.01D;
            if (candidate < score) { score = candidate; best = pos; }
        }
        return best;
    }

    private boolean clearNearbyLeaves(double targetX, double targetZ) {
        double dx = targetX - posX, dz = targetZ - posZ;
        double length = Math.hypot(dx, dz);
        if (length < 0.1D) return false;
        for (int distance = 0; distance <= 2; distance++) {
            int x = (int) Math.floor(posX + dx / length * distance);
            int z = (int) Math.floor(posZ + dz / length * distance);
            for (int dy = 0; dy <= 2; dy++) {
                BlockPos candidate = new BlockPos(x, (int) Math.floor(posY) + dy, z);
                if (!world.isBlockLoaded(candidate)) continue;
                Block block = world.getBlockState(candidate).getBlock();
                if (block == Blocks.LEAVES || block == Blocks.LEAVES2)
                    return world.destroyBlock(candidate, false);
            }
        }
        return false;
    }

    private void deliver(VillageData village) {
        BlockPos depot = village.deliveryStation(world, cargo);
        IInventory chest = village.inventoryAt(world, depot);
        if (depot == null || chest == null) { activity = "Depósitos cheios ou ausentes"; return; }
        if (!nearHorizontal(depot, 2.6D)) {
            activity = "Levando recursos ao depósito";
            approach(depot.getX() + 0.5D, depot.getY(), depot.getZ() + 0.5D);
            return;
        }
        int before = carriedLogs();
        for (int c = 0; c < cargo.length; c++) {
            ItemStack held = cargo[c];
            if (held.isEmpty()) continue;
            if (role == WorkerRole.LUMBERJACK && held.getItem() == Item.getItemFromBlock(Blocks.SAPLING)) continue;
            for (int slot = 0; slot < chest.getSizeInventory() && !held.isEmpty(); slot++) {
                ItemStack existing = chest.getStackInSlot(slot);
                if (existing.isEmpty()) {
                    chest.setInventorySlotContents(slot, held.copy());
                    held = ItemStack.EMPTY;
                } else if (ItemStack.areItemsEqual(existing, held) && ItemStack.areItemStackTagsEqual(existing, held)) {
                    int room = Math.min(existing.getMaxStackSize(), chest.getInventoryStackLimit()) - existing.getCount();
                    int moved = Math.min(room, held.getCount());
                    if (moved > 0) { existing.grow(moved); held.shrink(moved); }
                }
            }
            cargo[c] = held;
            chest.markDirty();
        }
        activity = carriedLogs() == before ? "Depósito cheio" : "Entregando madeira";
    }

    private ItemStack[] cargoCopy() {
        ItemStack[] result = new ItemStack[cargo.length];
        for (int i = 0; i < cargo.length; i++) result[i] = cargo[i].isEmpty() ? ItemStack.EMPTY : cargo[i].copy();
        return result;
    }
    private boolean canStore(ItemStack input) { return insert(cargoCopy(), input); }
    private void store(ItemStack input) { insert(cargo, input); }
    private boolean insert(ItemStack[] slots, ItemStack input) {
        ItemStack remaining = input.copy();
        for (ItemStack slot : slots) {
            if (remaining.isEmpty()) return true;
            if (slot.isEmpty() || !ItemStack.areItemsEqual(slot, remaining)
                    || !ItemStack.areItemStackTagsEqual(slot, remaining)) continue;
            int moved = Math.min(remaining.getCount(), slot.getMaxStackSize() - slot.getCount());
            slot.grow(moved); remaining.shrink(moved);
        }
        for (int i = 0; i < slots.length && !remaining.isEmpty(); i++) if (slots[i].isEmpty()) {
            int moved = Math.min(remaining.getCount(), remaining.getMaxStackSize());
            slots[i] = remaining.copy(); slots[i].setCount(moved); remaining.shrink(moved);
        }
        return remaining.isEmpty();
    }

    public static boolean isLog(IBlockState state) {
        return state.getBlock() == Blocks.LOG || state.getBlock() == Blocks.LOG2;
    }

    @Override
    public void writeEntityToNBT(NBTTagCompound nbt) {
        super.writeEntityToNBT(nbt);
        nbt.setBoolean("autoDeliver", autoDeliver);
        nbt.setInteger("hunger", hunger);
        nbt.setBoolean("seekingFood", seekingFood);
        nbt.setString("role", role.name());
        if (workplace != null) nbt.setLong("workplace", workplace.toLong());
        nbt.setInteger("forgeProgress", forgeProgress);
        if (!tool.isEmpty()) { NBTTagCompound equipped = new NBTTagCompound(); tool.writeToNBT(equipped); nbt.setTag("tool", equipped); }
        nbt.setBoolean("carryingMaterial", carryingMaterial);
        nbt.setInteger("loadedMaterials", loadedMaterials);
        NBTTagList tasks = new NBTTagList();
        for (WorkerTask job : jobs) tasks.appendTag(job.save());
        nbt.setTag("jobs", tasks);
        NBTTagList stacks = new NBTTagList();
        for (int i = 0; i < cargo.length; i++) {
            if (cargo[i].isEmpty()) continue;
            NBTTagCompound item = new NBTTagCompound();
            item.setByte("slot", (byte) i);
            cargo[i].writeToNBT(item);
            stacks.appendTag(item);
        }
        nbt.setTag("cargo", stacks);
    }

    @Override
    public void readEntityFromNBT(NBTTagCompound nbt) {
        super.readEntityFromNBT(nbt);
        autoDeliver = !nbt.hasKey("autoDeliver") || nbt.getBoolean("autoDeliver");
        carryingMaterial = nbt.getBoolean("carryingMaterial");
        loadedMaterials = nbt.hasKey("loadedMaterials") ? Math.max(0, Math.min(8, nbt.getInteger("loadedMaterials")))
                : carryingMaterial ? 1 : 0;
        hunger = nbt.hasKey("hunger") ? Math.max(0, Math.min(100, nbt.getInteger("hunger"))) : 100;
        seekingFood = nbt.getBoolean("seekingFood");
        try { role = nbt.hasKey("role") ? WorkerRole.valueOf(nbt.getString("role")) : WorkerRole.BUILDER; }
        catch (IllegalArgumentException ignored) { role = WorkerRole.BUILDER; }
        forgeProgress = Math.max(0, Math.min(120, nbt.getInteger("forgeProgress")));
        workplace = nbt.hasKey("workplace") ? BlockPos.fromLong(nbt.getLong("workplace")) : null;
        tool = nbt.hasKey("tool") ? new ItemStack(nbt.getCompoundTag("tool")) : ItemStack.EMPTY;
        jobs.clear();
        NBTTagList tasks = nbt.getTagList("jobs", 10);
        for (int i = 0; i < tasks.tagCount(); i++) {
            WorkerTask task = WorkerTask.load(tasks.getCompoundTagAt(i));
            if (task != null) jobs.add(task);
        }
        for (int i = 0; i < cargo.length; i++) cargo[i] = ItemStack.EMPTY;
        NBTTagList stacks = nbt.getTagList("cargo", 10);
        for (int i = 0; i < stacks.tagCount(); i++) {
            NBTTagCompound item = stacks.getCompoundTagAt(i);
            int slot = item.getByte("slot") & 255;
            if (slot < cargo.length) cargo[slot] = new ItemStack(item);
        }
    }
}
