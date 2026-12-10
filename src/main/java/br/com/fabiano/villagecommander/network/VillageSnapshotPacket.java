package br.com.fabiano.villagecommander.network;

import br.com.fabiano.villagecommander.client.ClientControls;
import br.com.fabiano.villagecommander.entity.EntityWorker;
import br.com.fabiano.villagecommander.entity.WorkerTask;
import br.com.fabiano.villagecommander.world.CommandSessions;
import br.com.fabiano.villagecommander.world.BuildingPlan;
import net.minecraft.init.Items;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import br.com.fabiano.villagecommander.world.VillageData;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.FMLCommonHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Compact, per-player view of authoritative server state. Sent at most twice per second. */
public class VillageSnapshotPacket implements IMessage {
    public static class WorkerView {
        public int id;
        public String status;
        public int jobs;
        public int cargo;
        public int hunger;
        public int role;
        public int toolHealth;
        public BlockPos workplace;
        public boolean selected;
        public boolean focused;
        public int targetX, targetY, targetZ;
        public String task;
    }

    public boolean enabled;
    public boolean autoDelivery;
    public int mode;
    public int blueprint;
    public int rotation;
    public int population, housing, stockFood, mealsLastDay, barns;
    public int seeds, carrots, potatoes, coal, ironOre, fields, mines;
    public boolean lumberHut, smithy;
    public BlockPos forestMin, forestMax;
    public BlockPos corner;
    public BlockPos depot;
    public int stockLogs;
    public int stockPlanks;
    public int depotFood, depotLogs, barnFood, barnLogs, mineStoneProduced, mineOreProduced;
    public int selectedCount;
    public final List<WorkerView> workers = new ArrayList<>();

    public VillageSnapshotPacket() { }

    public static VillageSnapshotPacket capture(EntityPlayerMP player, CommandSessions.SessionView state) {
        VillageSnapshotPacket packet = new VillageSnapshotPacket();
        VillageData village = VillageData.get(player.world);
        packet.enabled = state.enabled;
        packet.autoDelivery = state.autoDelivery;
        packet.mode = state.mode;
        packet.blueprint = state.blueprint;
        packet.rotation = state.rotation;
        packet.population = village.population();
        packet.housing = village.housingLimit();
        packet.stockFood = village.countFood(player.world);
        packet.mealsLastDay = village.mealsLastDay(player.world.getTotalWorldTime());
        packet.barns = village.barnCount();
        packet.fields = village.fields().size();
        packet.mines = village.mineCount();
        packet.lumberHut = village.hasCompleted(BuildingPlan.LUMBER_HUT);
        packet.smithy = village.hasCompleted(BuildingPlan.SMITHY);
        packet.forestMin = village.getForestMin(); packet.forestMax = village.getForestMax();
        packet.seeds = village.count(player.world, Items.WHEAT_SEEDS, -1);
        packet.carrots = village.count(player.world, Items.CARROT, -1);
        packet.potatoes = village.count(player.world, Items.POTATO, -1);
        packet.coal = village.count(player.world, Items.COAL, -1);
        packet.ironOre = village.count(player.world, Item.getItemFromBlock(Blocks.IRON_ORE), -1);
        packet.corner = state.corner;
        packet.depot = village.getDepot();
        packet.stockLogs = village.countLogs(player.world);
        packet.stockPlanks = village.countPlanks(player.world);
        packet.depotFood = village.depotFood(player.world);
        packet.depotLogs = village.depotLogs(player.world);
        packet.barnFood = village.barnFood(player.world);
        packet.barnLogs = village.barnLogs(player.world);
        packet.mineStoneProduced = village.mineStoneProduced();
        packet.mineOreProduced = village.mineOreProduced();
        packet.selectedCount = state.selected.size();
        for (Entity entity : player.getServerWorld().loadedEntityList) {
            if (!(entity instanceof EntityWorker) || entity.getDistanceSq(player) > 96 * 96) continue;
            if (packet.workers.size() >= 48) break;
            EntityWorker worker = (EntityWorker) entity;
            WorkerView view = new WorkerView();
            view.id = worker.getEntityId();
            view.status = worker.getActivity();
            view.jobs = worker.jobCount();
            view.cargo = worker.carriedLogs();
            view.hunger = worker.getHunger();
            view.role = worker.getRole().ordinal();
            view.toolHealth = worker.getToolHealth();
            view.workplace = worker.getWorkplace();
            UUID uuid = worker.getUniqueID();
            view.selected = state.selected.contains(uuid);
            view.focused = uuid.equals(state.focused);
            WorkerTask job = worker.currentJob();
            view.task = job == null ? "" : job.kind == WorkerTask.Kind.HARVEST ? "Cortar madeira"
                    : job.kind == WorkerTask.Kind.REPLANT ? "Replantar árvore"
                    : job.kind == WorkerTask.Kind.REFOREST ? "Reflorestar área"
                    : job.kind == WorkerTask.Kind.FOREST_TEND ? "Cuidar das mudas"
                    : job.kind == WorkerTask.Kind.MINE_ORE ? "Extrair minério"
                    : job.kind == WorkerTask.Kind.MINE_STONE ? "Extrair pedra"
                    : job.kind == WorkerTask.Kind.FARM_TEND ? "Cuidar do campo"
                    : job.kind == WorkerTask.Kind.FARM_TILL ? "Arar campo"
                    : job.kind == WorkerTask.Kind.FARM_HARVEST ? "Colher alimentos"
                    : job.kind == WorkerTask.Kind.FARM_BREAD ? "Fazer pão"
                    : job.kind.name().startsWith("FARM_") ? "Plantar cultura"
                    : "Construir " + village.siteName(job.site == null ? job.target : job.site);
            if (job != null) {
                view.targetX = job.target.getX();
                view.targetY = job.target.getY();
                view.targetZ = job.target.getZ();
            }
            packet.workers.add(view);
        }
        return packet;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        enabled = buf.readBoolean();
        autoDelivery = buf.readBoolean();
        mode = buf.readUnsignedByte();
        blueprint = buf.readUnsignedByte();
        rotation = buf.readUnsignedByte() & 3;
        population = buf.readInt(); housing = buf.readInt(); stockFood = buf.readInt();
        mealsLastDay = buf.readInt(); barns = buf.readInt();
        seeds = buf.readInt(); carrots = buf.readInt(); potatoes = buf.readInt();
        coal = buf.readInt(); ironOre = buf.readInt(); fields = buf.readInt(); mines = buf.readInt();
        lumberHut = buf.readBoolean(); smithy = buf.readBoolean();
        forestMin = buf.readBoolean() ? BlockPos.fromLong(buf.readLong()) : null;
        forestMax = buf.readBoolean() ? BlockPos.fromLong(buf.readLong()) : null;
        corner = buf.readBoolean() ? BlockPos.fromLong(buf.readLong()) : null;
        depot = buf.readBoolean() ? BlockPos.fromLong(buf.readLong()) : null;
        stockLogs = buf.readInt();
        stockPlanks = buf.readInt();
        selectedCount = buf.readUnsignedShort();
        depotFood = buf.readInt(); depotLogs = buf.readInt(); barnFood = buf.readInt(); barnLogs = buf.readInt();
        mineStoneProduced = buf.readInt(); mineOreProduced = buf.readInt();
        int size = Math.min(48, buf.readUnsignedByte());
        for (int i = 0; i < size; i++) {
            WorkerView view = new WorkerView();
            view.id = buf.readInt();
            view.status = ByteBufUtils.readUTF8String(buf);
            view.jobs = buf.readUnsignedShort();
            view.cargo = buf.readUnsignedShort();
            view.hunger = buf.readUnsignedByte();
            view.role = buf.readUnsignedByte();
            view.toolHealth = buf.readUnsignedByte();
            view.workplace = buf.readBoolean() ? BlockPos.fromLong(buf.readLong()) : null;
            view.selected = buf.readBoolean();
            view.focused = buf.readBoolean();
            view.task = ByteBufUtils.readUTF8String(buf);
            view.targetX = buf.readInt();
            view.targetY = buf.readInt();
            view.targetZ = buf.readInt();
            workers.add(view);
        }
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeBoolean(enabled);
        buf.writeBoolean(autoDelivery);
        buf.writeByte(mode);
        buf.writeByte(blueprint);
        buf.writeByte(rotation);
        buf.writeInt(population); buf.writeInt(housing); buf.writeInt(stockFood);
        buf.writeInt(mealsLastDay); buf.writeInt(barns);
        buf.writeInt(seeds); buf.writeInt(carrots); buf.writeInt(potatoes);
        buf.writeInt(coal); buf.writeInt(ironOre); buf.writeInt(fields); buf.writeInt(mines);
        buf.writeBoolean(lumberHut); buf.writeBoolean(smithy);
        buf.writeBoolean(forestMin != null); if (forestMin != null) buf.writeLong(forestMin.toLong());
        buf.writeBoolean(forestMax != null); if (forestMax != null) buf.writeLong(forestMax.toLong());
        buf.writeBoolean(corner != null);
        if (corner != null) buf.writeLong(corner.toLong());
        buf.writeBoolean(depot != null);
        if (depot != null) buf.writeLong(depot.toLong());
        buf.writeInt(stockLogs);
        buf.writeInt(stockPlanks);
        buf.writeShort(Math.min(65535, selectedCount));
        buf.writeInt(depotFood); buf.writeInt(depotLogs); buf.writeInt(barnFood); buf.writeInt(barnLogs);
        buf.writeInt(mineStoneProduced); buf.writeInt(mineOreProduced);
        buf.writeByte(workers.size());
        for (WorkerView view : workers) {
            buf.writeInt(view.id);
            ByteBufUtils.writeUTF8String(buf, view.status);
            buf.writeShort(Math.min(65535, view.jobs));
            buf.writeShort(Math.min(65535, view.cargo));
            buf.writeByte(view.hunger);
            buf.writeByte(view.role);
            buf.writeByte(view.toolHealth);
            buf.writeBoolean(view.workplace != null);
            if (view.workplace != null) buf.writeLong(view.workplace.toLong());
            buf.writeBoolean(view.selected);
            buf.writeBoolean(view.focused);
            ByteBufUtils.writeUTF8String(buf, view.task);
            buf.writeInt(view.targetX);
            buf.writeInt(view.targetY);
            buf.writeInt(view.targetZ);
        }
    }

    public static class Handler implements IMessageHandler<VillageSnapshotPacket, IMessage> {
        @Override
        public IMessage onMessage(VillageSnapshotPacket packet, MessageContext context) {
            FMLCommonHandler.instance().getWorldThread(context.netHandler).addScheduledTask(() -> ClientControls.accept(packet));
            return null;
        }
    }
}
