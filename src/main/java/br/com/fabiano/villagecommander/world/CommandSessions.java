package br.com.fabiano.villagecommander.world;

import br.com.fabiano.villagecommander.entity.EntityWorker;
import br.com.fabiano.villagecommander.entity.WorkerTask;
import br.com.fabiano.villagecommander.entity.WorkerRole;
import br.com.fabiano.villagecommander.VillageCommander;
import br.com.fabiano.villagecommander.network.CommandPacket;
import br.com.fabiano.villagecommander.network.VillageSnapshotPacket;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.GameType;
import net.minecraft.world.WorldServer;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Server owns all orders. Client packets only express user intent. */
public class CommandSessions {
    private enum Mode { SELECT, HARVEST, DEPOT, BUILD, ROAD }
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private static class Session {
        boolean enabled;
        boolean autoDelivery = true;
        GameType previousMode;
        Mode mode = Mode.SELECT;
        BuildingPlan blueprint = BuildingPlan.CABIN;
        int rotation;
        BlockPos corner;
        UUID focused;
        final Set<UUID> selected = new HashSet<>();
    }

    public static class SessionView {
        public final boolean enabled;
        public final boolean autoDelivery;
        public final int mode;
        public final int blueprint;
        public final int rotation;
        public final BlockPos corner;
        public final UUID focused;
        public final Set<UUID> selected;

        private SessionView(Session session) {
            enabled = session.enabled;
            autoDelivery = session.autoDelivery;
            mode = session.mode.ordinal();
            blueprint = session.blueprint.ordinal();
            rotation = session.rotation;
            corner = session.corner;
            focused = session.focused;
            selected = new HashSet<>(session.selected);
        }
    }

    private static void sync(EntityPlayerMP player, Session session) {
        VillageCommander.NETWORK.sendTo(VillageSnapshotPacket.capture(player, new SessionView(session)), player);
    }

    private static Session session(EntityPlayer player) {
        return SESSIONS.computeIfAbsent(player.getUniqueID(), key -> new Session());
    }

    public static void execute(EntityPlayerMP player, CommandPacket command) {
        Session session = session(player);
        WorldServer world = player.getServerWorld();
        if (command.action == CommandPacket.Action.TOGGLE) {
            session.enabled = !session.enabled;
            if (session.enabled) {
                session.previousMode = player.interactionManager.getGameType();
                player.setGameType(GameType.CREATIVE);
                player.capabilities.allowFlying = true;
                player.capabilities.isFlying = true;
                player.sendPlayerAbilities();
                player.setInvisible(true);
                say(player, "Comando ligado. N cria 3 trabalhadores; clique direito seleciona.");
            } else {
                if (session.previousMode != null) player.setGameType(session.previousMode);
                player.capabilities.isFlying = false;
                player.sendPlayerAbilities();
                player.setInvisible(false);
                say(player, "Comando desligado.");
            }
            sync(player, session);
            return;
        }
        if (!session.enabled) return;
        switch (command.action) {
            case SPAWN:
                VillageData village = VillageData.get(world);
                // Migrate loaded 0.2 workers into the persistent population registry.
                for (Entity entity : world.loadedEntityList)
                    if (entity instanceof EntityWorker) village.registerWorker(entity.getUniqueID());
                int created = 0;
                BlockPos ground = world.getHeight(player.getPosition());
                int slots = Math.min(3, Math.max(0, village.housingLimit() - village.population()));
                for (int i = 0; i < slots; i++) {
                    EntityWorker worker = new EntityWorker(world);
                    BlockPos place = world.getHeight(ground.add(i * 2, 0, 0));
                    worker.setPosition(place.getX() + 0.5D, place.getY(), place.getZ() + 0.5D);
                    worker.setAutoDeliver(session.autoDelivery);
                    if (world.spawnEntity(worker)) {
                        village.registerWorker(worker.getUniqueID());
                        session.selected.add(worker.getUniqueID()); created++;
                    }
                }
                say(player, created + " trabalhador(es) criado(s). Moradia: " + village.population()
                        + "/" + village.housingLimit() + ".");
                break;
            case HARVEST:
                session.mode = Mode.HARVEST;
                session.corner = null;
                say(player, "Marque o primeiro canto. A prévia mostra o tamanho antes do segundo clique.");
                break;
            case DEPOT:
                session.mode = Mode.DEPOT;
                session.corner = null;
                say(player, "Clique direito no chão livre para criar o baú do depósito.");
                break;
            case CABIN:
                if (session.mode == Mode.BUILD) session.blueprint = session.blueprint.next();
                session.mode = Mode.BUILD;
                session.corner = null;
                StructureBlueprint selectedPlan = StructureBlueprint.of(session.blueprint);
                say(player, "Planta: " + session.blueprint.title + " (" + selectedPlan.rotatedWidth(session.rotation) + " × "
                        + selectedPlan.rotatedDepth(session.rotation) + "). B alterna; clique direito posiciona.");
                break;
            case ROTATE:
                if (session.mode == Mode.BUILD) {
                    session.rotation = (session.rotation + 1) & 3;
                    say(player, "Planta girada: " + session.rotation * 90 + "°.");
                }
                break;
            case ROAD:
                session.mode = Mode.ROAD;
                session.corner = null;
                say(player, "Caminhos: clique na terra ou grama para fazer trilha. Cascalho e pedregulho existentes também servem.");
                break;
            case DELIVERY:
                session.autoDelivery = !session.autoDelivery;
                for (EntityWorker worker : workers(world, session)) worker.setAutoDeliver(session.autoDelivery);
                say(player, "Entrega automática: " + (session.autoDelivery ? "ligada" : "desligada") + ".");
                break;
            case CLEAR:
                session.selected.clear();
                session.focused = null;
                session.mode = Mode.SELECT;
                session.corner = null;
                say(player, "Seleção limpa.");
                break;
            case CANCEL:
                session.mode = Mode.SELECT;
                session.corner = null;
                say(player, "Marcação cancelada. A seleção continua ativa.");
                break;
            case SELECT:
            case SELECT_ADD:
            case SELECT_MENU:
            case SELECT_ADD_MENU:
                Entity target = world.getEntityByID(command.entityId);
                boolean fromMenu = command.action == CommandPacket.Action.SELECT_MENU
                        || command.action == CommandPacket.Action.SELECT_ADD_MENU;
                if (!(target instanceof EntityWorker) || target.getDistanceSq(player) > (fromMenu ? 96 * 96 : 64 * 64)
                        || !fromMenu && !visibleWorker(player, target)) return;
                if (command.action == CommandPacket.Action.SELECT || command.action == CommandPacket.Action.SELECT_MENU) {
                    session.selected.clear();
                    session.selected.add(target.getUniqueID());
                    session.focused = target.getUniqueID();
                } else if (session.selected.add(target.getUniqueID())) session.focused = target.getUniqueID();
                else {
                    session.selected.remove(target.getUniqueID());
                    session.focused = session.selected.isEmpty() ? null : session.selected.iterator().next();
                }
                break;
            case SET_ROLE:
                Entity entity = world.getEntityByID(command.entityId);
                if (!(entity instanceof EntityWorker) || entity.getDistanceSq(player) > 96 * 96
                        || !entity.getUniqueID().equals(session.focused)
                        || command.roleId < 0 || command.roleId >= WorkerRole.values().length) return;
                WorkerRole next = WorkerRole.values()[command.roleId];
                ((EntityWorker) entity).setRole(next, VillageData.get(world));
                say(player, "Trabalhador #" + entity.getEntityId() + " agora é " + next.title + ".");
                break;
            case BLOCK:
                if (command.pos == null || !world.isBlockLoaded(command.pos)
                        || player.getDistanceSq(command.pos) > 64 * 64) return;
                blockClick(player, session, command.pos);
                break;
            default:
                break;
        }
        sync(player, session);
    }

    private static void blockClick(EntityPlayerMP player, Session session, BlockPos clicked) {
        WorldServer world = player.getServerWorld();
        VillageData village = VillageData.get(world);
        if (session.mode == Mode.DEPOT) {
            BlockPos place = clicked.up();
            if (!canReplace(world, place)) { say(player, "Escolha um chão com espaço livre acima."); return; }
            if (world.setBlockState(place, Blocks.CHEST.getDefaultState(), 3)) {
                village.depotApron(world, clicked);
                village.setDepot(place);
                village.seedDepot(world);
                session.mode = Mode.SELECT;
                say(player, "Depósito criado. A madeira coletada será guardada neste baú.");
            }
        } else if (session.mode == Mode.HARVEST) {
            if (session.corner == null) {
                session.corner = clicked;
                say(player, "Primeiro canto marcado. Clique no canto oposto.");
            } else {
                BlockPos first = session.corner;
                if (harvestArea(player, session, first, clicked)) {
                    session.corner = null;
                    session.mode = Mode.SELECT;
                }
            }
        } else if (session.mode == Mode.BUILD) {
            if (planBuilding(player, session, clicked)) session.mode = Mode.SELECT;
        } else if (session.mode == Mode.ROAD) {
            if (!village.registerRoad(world, clicked)) say(player, "Caminho requer terra, grama, cascalho ou pedregulho sem bloqueios.");
        }
    }

    private static boolean harvestArea(EntityPlayerMP player, Session session, BlockPos a, BlockPos b) {
        WorldServer world = player.getServerWorld();
        if (Math.abs(a.getX() - b.getX()) > 31 || Math.abs(a.getZ() - b.getZ()) > 31) {
            say(player, "Área grande demais (máximo 32 × 32). A prévia continua ativa."); return false;
        }
        boolean hasLumberjack = false;
        for (EntityWorker worker : workers(world, session))
            if (worker.getRole() == WorkerRole.LUMBERJACK) hasLumberjack = true;
        if (!hasLumberjack) { say(player, "Selecione ao menos um lenhador antes de marcar a floresta."); return false; }
        VillageData.get(world).setForest(a, b);
        say(player, "Floresta designada. Os lenhadores da vila colherão e replantarão continuamente.");
        return true;
    }

    private static boolean planBuilding(EntityPlayerMP player, Session session, BlockPos base) {
        WorldServer world = player.getServerWorld();
        List<EntityWorker> workers = workers(world, session);
        workers.removeIf(worker -> worker.getRole() != WorkerRole.BUILDER);
        if (workers.isEmpty()) { say(player, "Selecione ao menos um construtor antes."); return false; }
        VillageData village = VillageData.get(world);
        if (village.storagePositions().stream().noneMatch(pos -> village.inventoryAt(world, pos) != null)) {
            say(player, "Crie um depósito primeiro (G)."); return false;
        }
        BuildingPlan type = session.blueprint;
        int rotation = session.rotation;
        if (village.overlapsPlan(base, type, rotation)) {
            say(player, "Já existe uma obra planejada neste espaço."); return false;
        }
        if (!StructureBlueprint.of(type).valid(world, base, rotation, type == BuildingPlan.FIELD)) {
            say(player, "A prévia vermelha indica terreno irregular, espaço ocupado ou descarregado."); return false;
        }
        if (type == BuildingPlan.MINE && !MineController.clear(world, base, rotation, true)) {
            say(player, "Mina: terreno subterrâneo deve estar carregado, sólido e sem água ou blocos protegidos."); return false;
        }
        List<WorkerTask> plan = type.jobs(base, rotation);
        List<WorkerTask> preparation = StructureBlueprint.of(type).preparation(world, base, rotation);
        village.plan(base, type, plan.size(), rotation, preparation.size());
        for (WorkerTask task : preparation) village.addBacklog(task);
        for (WorkerTask task : plan) village.addBacklog(task);
        say(player, type.title + " planejado(a): " + plan.size() + " blocos. "
                + "Moradia e baús são ativados ao concluir toda a obra.");
        return true;
    }

    private static List<EntityWorker> workers(WorldServer world, Session session) {
        List<EntityWorker> result = new ArrayList<>();
        for (Entity entity : world.loadedEntityList) {
            if (entity instanceof EntityWorker && session.selected.contains(entity.getUniqueID())) result.add((EntityWorker) entity);
        }
        result.sort(Comparator.comparing(Entity::getUniqueID));
        return result;
    }

    private static boolean canReplace(WorldServer world, BlockPos position) {
        return world.isAirBlock(position) || world.getBlockState(position).getMaterial().isReplaceable();
    }

    private static boolean visibleWorker(EntityPlayerMP player, Entity target) {
        net.minecraft.util.math.Vec3d eye = player.getPositionEyes(1F);
        net.minecraft.util.math.Vec3d center = new net.minecraft.util.math.Vec3d(target.posX,
                target.posY + target.height * 0.65D, target.posZ);
        return player.world.rayTraceBlocks(eye, center, false, true, false) == null;
    }

    private static void say(EntityPlayerMP player, String message) {
        player.sendMessage(new TextComponentString("[Vila] " + message));
    }

    @SubscribeEvent
    public void onWorkerDeath(LivingDeathEvent event) {
        if (!event.getEntityLiving().world.isRemote && event.getEntityLiving() instanceof EntityWorker) {
            VillageData village = VillageData.get(event.getEntityLiving().world);
            ((EntityWorker) event.getEntityLiving()).releaseJobs(village);
            village.removeWorker(event.getEntityLiving().getUniqueID());
        }
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.world.isRemote
                || !(event.player instanceof EntityPlayerMP) || event.player.ticksExisted % 10 != 0) return;
        Session state = SESSIONS.get(event.player.getUniqueID());
        if (state != null && state.enabled) sync((EntityPlayerMP) event.player, state);
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Session state = SESSIONS.remove(event.player.getUniqueID());
        if (state != null && state.enabled) {
            if (event.player instanceof EntityPlayerMP && state.previousMode != null)
                ((EntityPlayerMP) event.player).setGameType(state.previousMode);
            event.player.capabilities.isFlying = false;
            event.player.setInvisible(false);
        }
    }

    @SubscribeEvent
    public void onBreak(BlockEvent.BreakEvent event) {
        if (session(event.getPlayer()).enabled) event.setCanceled(true);
        else if (!event.getWorld().isRemote) VillageData.get(event.getWorld()).forgetPlacedWood(event.getPos());
    }

    @SubscribeEvent
    public void onPlace(BlockEvent.PlaceEvent event) {
        if (session(event.getPlayer()).enabled) event.setCanceled(true);
        else if (!event.getWorld().isRemote) {
            net.minecraft.block.Block block = event.getPlacedBlock().getBlock();
            if (block == Blocks.LOG || block == Blocks.LOG2)
                VillageData.get(event.getWorld()).markPlacedWood(event.getPos());
        }
    }

    @SubscribeEvent
    public void onRightBlock(PlayerInteractEvent.RightClickBlock event) {
        if (session(event.getEntityPlayer()).enabled) event.setCanceled(true);
    }

    @SubscribeEvent
    public void onLeftBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (session(event.getEntityPlayer()).enabled) event.setCanceled(true);
    }

    @SubscribeEvent
    public void onRightEntity(PlayerInteractEvent.EntityInteract event) {
        if (session(event.getEntityPlayer()).enabled) event.setCanceled(true);
    }

    @SubscribeEvent
    public void onAttack(AttackEntityEvent event) {
        if (session(event.getEntityPlayer()).enabled) event.setCanceled(true);
    }
}
