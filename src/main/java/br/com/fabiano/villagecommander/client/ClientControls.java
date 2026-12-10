package br.com.fabiano.villagecommander.client;

import br.com.fabiano.villagecommander.VillageCommander;
import br.com.fabiano.villagecommander.entity.EntityWorker;
import br.com.fabiano.villagecommander.network.CommandPacket;
import br.com.fabiano.villagecommander.network.VillageSnapshotPacket;
import br.com.fabiano.villagecommander.world.ServerProxy;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelVillager;
import net.minecraft.client.renderer.entity.RenderLiving;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent.ElementType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.client.registry.RenderingRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import org.lwjgl.input.Keyboard;

public class ClientControls extends ServerProxy {
    private static final String CATEGORY = "Village Commander";
    private static final KeyBinding TOGGLE = key("Comando: ativar/desativar", Keyboard.KEY_F8);
    private static final KeyBinding SPAWN = key("Criar três trabalhadores", Keyboard.KEY_N);
    private static final KeyBinding HARVEST = key("Marcar floresta", Keyboard.KEY_H);
    private static final KeyBinding DEPOT = key("Colocar depósito", Keyboard.KEY_G);
    private static final KeyBinding CABIN = key("Escolher planta", Keyboard.KEY_B);
    private static final KeyBinding ROLE = key("Inspecionar cargo do trabalhador", Keyboard.KEY_R);
    private static final KeyBinding ROTATE = key("Girar planta em 90 graus", Keyboard.KEY_V);
    private static final KeyBinding ROAD = key("Pintar caminhos", Keyboard.KEY_P);
    private static final KeyBinding DELIVERY = key("Alternar entrega automática", Keyboard.KEY_Y);
    private static final KeyBinding CLEAR = key("Limpar seleção", Keyboard.KEY_X);
    private static final KeyBinding CANCEL = key("Cancelar marcação", Keyboard.KEY_C);
    private static final KeyBinding PEOPLE = key("Gestão de trabalhadores", Keyboard.KEY_J);
    private static final KeyBinding ECONOMY = key("Economia e recursos", Keyboard.KEY_K);
    private boolean commandMode;
    private static int previewDistance = 14;
    private static VillageSnapshotPacket snapshot = new VillageSnapshotPacket();

    public static VillageSnapshotPacket snapshot() { return snapshot; }
    public static int previewDistance() { return previewDistance; }
    public static void accept(VillageSnapshotPacket update) { snapshot = update; }

    @SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        commandMode = false;
        snapshot = new VillageSnapshotPacket();
    }

    private static KeyBinding key(String name, int code) { return new KeyBinding(name, code, CATEGORY); }

    @Override
    public void preInit() {
        RenderingRegistry.registerEntityRenderingHandler(EntityWorker.class, (RenderManager manager) ->
                new RenderLiving<EntityWorker>(manager, new ModelVillager(0F), 0.5F) {
                    private final ResourceLocation texture = new ResourceLocation("minecraft", "textures/entity/villager/villager.png");
                    @Override
                    protected ResourceLocation getEntityTexture(EntityWorker entity) { return texture; }
                });
        for (KeyBinding binding : new KeyBinding[]{TOGGLE, SPAWN, HARVEST, DEPOT, CABIN, ROLE, ROTATE, ROAD, DELIVERY, CLEAR, CANCEL, PEOPLE, ECONOMY})
            ClientRegistry.registerKeyBinding(binding);
        MinecraftForge.EVENT_BUS.register(this);
        MinecraftForge.EVENT_BUS.register(new ClientVisuals());
    }

    private void send(CommandPacket.Action action) {
        VillageCommander.NETWORK.sendToServer(new CommandPacket(action, null, -1));
    }

    @SubscribeEvent
    public void keys(InputEvent.KeyInputEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || mc.currentScreen != null) return;
        if (TOGGLE.isPressed()) {
            commandMode = !commandMode;
            send(CommandPacket.Action.TOGGLE);
        }
        if (!commandMode) return;
        if (PEOPLE.isPressed()) mc.displayGuiScreen(new GuiVillagePanel(GuiVillagePanel.Tab.WORKERS));
        if (ECONOMY.isPressed()) mc.displayGuiScreen(new GuiVillagePanel(GuiVillagePanel.Tab.ECONOMY));
        if (SPAWN.isPressed()) send(CommandPacket.Action.SPAWN);
        if (HARVEST.isPressed()) send(CommandPacket.Action.HARVEST);
        if (DEPOT.isPressed()) send(CommandPacket.Action.DEPOT);
        if (CABIN.isPressed()) send(CommandPacket.Action.CABIN);
        if (ROTATE.isPressed()) send(CommandPacket.Action.ROTATE);
        if (ROAD.isPressed()) send(CommandPacket.Action.ROAD);
        if (ROLE.isPressed()) {
            for (VillageSnapshotPacket.WorkerView worker : snapshot.workers) if (worker.focused) {
                mc.displayGuiScreen(new GuiWorkerInspector(worker.id));
                break;
            }
        }
        if (DELIVERY.isPressed()) send(CommandPacket.Action.DELIVERY);
        if (CLEAR.isPressed()) send(CommandPacket.Action.CLEAR);
        if (CANCEL.isPressed()) send(CommandPacket.Action.CANCEL);
    }

    @SubscribeEvent
    public void mouse(MouseEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!commandMode || mc.currentScreen != null) return;
        if (event.getDwheel() != 0 && snapshot.mode == 3) {
            previewDistance = Math.max(6, Math.min(48, previewDistance + (event.getDwheel() > 0 ? 2 : -2)));
            event.setCanceled(true);
            return;
        }
        if (!event.isButtonstate() || (event.getButton() != 0 && event.getButton() != 1)) return;
        event.setCanceled(true);
        if (event.getButton() != 1) return;
        RayTraceResult hit = CommanderRaycast.trace(mc);
        if (hit != null && hit.typeOfHit == RayTraceResult.Type.ENTITY && hit.entityHit instanceof EntityWorker) {
            boolean alt = Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU);
            VillageCommander.NETWORK.sendToServer(new CommandPacket(alt ? CommandPacket.Action.SELECT_ADD : CommandPacket.Action.SELECT, null,
                    hit.entityHit.getEntityId()));
        } else if (snapshot.mode == 3 || hit != null && hit.typeOfHit == RayTraceResult.Type.BLOCK) {
            BlockPos pos = snapshot.mode == 3 ? ClientVisuals.previewBase() : hit.getBlockPos();
            if (pos == null && snapshot.mode == 3) pos = CommanderRaycast.panorama(mc, previewDistance);
            if (pos == null && hit != null && hit.typeOfHit == RayTraceResult.Type.BLOCK) pos = hit.getBlockPos();
            if (pos != null) VillageCommander.NETWORK.sendToServer(new CommandPacket(CommandPacket.Action.BLOCK, pos, -1));
        }
    }

    @SubscribeEvent
    public void hideHand(RenderHandEvent event) {
        if (commandMode) event.setCanceled(true);
    }

    @SubscribeEvent
    public void hud(RenderGameOverlayEvent.Pre event) {
        if (commandMode && event.getType() == ElementType.HOTBAR)
            event.setCanceled(true);
    }
}
