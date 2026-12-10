package br.com.fabiano.villagecommander.client;

import br.com.fabiano.villagecommander.entity.EntityWorker;
import br.com.fabiano.villagecommander.entity.WorkerRole;
import br.com.fabiano.villagecommander.world.BuildingPlan;
import br.com.fabiano.villagecommander.world.MineController;
import br.com.fabiano.villagecommander.world.StructureBlueprint;
import br.com.fabiano.villagecommander.entity.WorkerTask;
import br.com.fabiano.villagecommander.network.VillageSnapshotPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.opengl.GL11;

import java.util.List;

/** The server validates every command; these guides show what a click would mean before it is sent. */
public class ClientVisuals {
    private static final int HARVEST = 1, DEPOT = 2, BUILD = 3, ROAD = 4;
    private static final net.minecraft.item.ItemStack POPULATION_ICON = new net.minecraft.item.ItemStack(net.minecraft.init.Items.SPAWN_EGG);
    private static final net.minecraft.item.ItemStack FOOD_ICON = new net.minecraft.item.ItemStack(net.minecraft.init.Items.BREAD);
    private static final net.minecraft.item.ItemStack WOOD_ICON = new net.minecraft.item.ItemStack(Blocks.LOG);
    private static BlockPos previewBase;
    public static BlockPos previewBase() { return previewBase; }
    private BlockPos aimed;
    private boolean buildingClear;
    private BlockPos cachedBase;
    private BuildingPlan cachedPlan;
    private int cachedRotation = -1;
    private List<WorkerTask> ghostJobs = java.util.Collections.emptyList();

    private boolean active(Minecraft mc, VillageSnapshotPacket view) {
        return mc.player != null && mc.world != null && view.enabled;
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        VillageSnapshotPacket view = ClientControls.snapshot();
        aimed = null;
        previewBase = null;
        if (!active(mc, view) || mc.currentScreen != null) return;
        RayTraceResult hit = CommanderRaycast.trace(mc);
        if (view.mode == BUILD) aimed = CommanderRaycast.panorama(mc, ClientControls.previewDistance());
        if (aimed == null && hit != null && hit.typeOfHit == RayTraceResult.Type.BLOCK)
            aimed = hit.getBlockPos();
        if (aimed == null) return;
        if (view.mode == BUILD) {
            previewBase = aimed;
            BuildingPlan plan = blueprint(view);
            buildingClear = clearBuilding(mc, aimed, plan, view.rotation);
            if (!aimed.equals(cachedBase) || plan != cachedPlan || cachedRotation != view.rotation) {
                cachedBase = aimed; cachedPlan = plan; cachedRotation = view.rotation;
                ghostJobs = plan.jobs(aimed, view.rotation);
            }
        }
    }

    @SubscribeEvent
    public void overlay(RenderGameOverlayEvent.Post event) {
        if (event.getType() != RenderGameOverlayEvent.ElementType.ALL) return;
        Minecraft mc = Minecraft.getMinecraft();
        VillageSnapshotPacket view = ClientControls.snapshot();
        if (!active(mc, view) || mc.currentScreen != null) return;
        ScaledResolution screen = new ScaledResolution(mc);
        int width = Math.min(384, screen.getScaledWidth() - 12);
        int x = (screen.getScaledWidth() - width) / 2, y = 6;
        Gui.drawRect(x, y, x + width, y + 41, 0xD61A252B);
        Gui.drawRect(x, y, x + width, y + 2, 0xFFBFA474);
        item(mc, POPULATION_ICON, x + 7, y + 6);
        item(mc, FOOD_ICON, x + width / 3, y + 6);
        item(mc, WOOD_ICON, x + width * 2 / 3, y + 6);
        line(mc, view.population + "/" + view.housing, x + 25, y + 10, 0xFFFFFF);
        line(mc, Integer.toString(view.stockFood), x + width / 3 + 19, y + 10,
                view.stockFood < Math.max(3, view.population) ? 0xFF9E88 : 0xF3DDA6);
        line(mc, Integer.toString(view.stockLogs), x + width * 2 / 3 + 19, y + 10, 0xD5B98C);
        meter(x + width / 3 + 20, y + 26, Math.max(30, width / 3 - 33),
                view.stockFood, Math.max(16, view.population * 12), 0xFFDAAE72);
        meter(x + width * 2 / 3 + 20, y + 26, Math.max(30, width / 3 - 33),
                view.stockLogs, 64, 0xFF9BCE9F);
        line(mc, modeName(view.mode) + (view.mode == BUILD ? "  " + ClientControls.previewDistance() + "m" : ""),
                x + 8, y + 27, 0xA9D7E5);
        int hintsY = y + 44;
        String hint = view.mode == BUILD ? "B planta  •  V gira  •  roda afasta/aproxima  •  clique confirma"
                : view.mode == HARVEST ? "H floresta  •  escolha os dois cantos"
                : view.mode == DEPOT ? "G depósito  •  clique no chão"
                : view.mode == ROAD ? "P caminhos  •  clique no chão"
                : "J trabalhadores  •  K recursos  •  R profissão  •  Alt+clique grupo";
        if (view.mode == HARVEST && view.corner != null && aimed != null)
            hint = "Área " + (Math.abs(aimed.getX() - view.corner.getX()) + 1) + " × "
                    + (Math.abs(aimed.getZ() - view.corner.getZ()) + 1)
                    + (validForest(view.corner, aimed) ? "  •  clique confirma" : "  •  máximo 32 × 32");
        hint = mc.fontRenderer.trimStringToWidth(hint, screen.getScaledWidth() - 28);
        int hintWidth = Math.min(screen.getScaledWidth() - 12, mc.fontRenderer.getStringWidth(hint) + 16);
        int hx = (screen.getScaledWidth() - hintWidth) / 2;
        Gui.drawRect(hx, hintsY, hx + hintWidth, hintsY + 18, 0xB21A252B);
        line(mc, hint, hx + 8, hintsY + 5, 0xCCD8DA);
        int alerts = 0;
        for (VillageSnapshotPacket.WorkerView worker : view.workers)
            if (worker.hunger <= 25 || worker.status.toLowerCase(java.util.Locale.ROOT).contains("caminho bloqueado")
                    || worker.toolHealth == 0 && worker.role != WorkerRole.BLACKSMITH.ordinal()) alerts++;
        if (alerts > 0) line(mc, "! " + alerts, x + width - 34, y + 27, 0xFF9985);
    }

    private void item(Minecraft mc, net.minecraft.item.ItemStack stack, int x, int y) {
        GlStateManager.enableDepth();
        mc.getRenderItem().renderItemIntoGUI(stack, x, y);
        GlStateManager.disableDepth();
    }
    private void meter(int x, int y, int width, int value, int scale, int color) {
        Gui.drawRect(x, y, x + width, y + 3, 0xFF35434A);
        Gui.drawRect(x, y, x + Math.min(width, width * Math.max(0, value) / Math.max(1, scale)), y + 3, color);
    }

    @SubscribeEvent
    public void world(RenderWorldLastEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        VillageSnapshotPacket view = ClientControls.snapshot();
        if (!active(mc, view)) return;
        RenderManager render = mc.getRenderManager();
        GlStateManager.pushMatrix();
        GlStateManager.translate(-render.viewerPosX, -render.viewerPosY, -render.viewerPosZ);
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GlStateManager.depthMask(false);
        GL11.glLineWidth(2.5F);

        if (aimed != null) {
            AxisAlignedBB box = null;
            float red = 0.29F, green = 0.88F, blue = 0.54F;
            if (view.mode == HARVEST) {
                BlockPos first = view.corner == null ? aimed : view.corner;
                red = validForest(first, aimed) ? 0.29F : 1F;
                green = validForest(first, aimed) ? 0.88F : 0.28F;
                blue = validForest(first, aimed) ? 0.54F : 0.24F;
                int y = first.getY() + 1;
                box = new AxisAlignedBB(Math.min(first.getX(), aimed.getX()), y,
                        Math.min(first.getZ(), aimed.getZ()), Math.max(first.getX(), aimed.getX()) + 1,
                        y + 2, Math.max(first.getZ(), aimed.getZ()) + 1);
            } else if (view.mode == BUILD) {
                red = buildingClear ? 0.29F : 1F;
                green = buildingClear ? 0.88F : 0.28F;
                blue = buildingClear ? 0.54F : 0.24F;
                BlockPos base = aimed;
                BuildingPlan type = blueprint(view);
                StructureBlueprint model = StructureBlueprint.of(type);
                box = new AxisAlignedBB(base.getX(), base.getY() - model.surfaceY, base.getZ(),
                        base.getX() + model.rotatedWidth(view.rotation), base.getY() - model.surfaceY + model.height,
                        base.getZ() + model.rotatedDepth(view.rotation));
                for (WorkerTask block : ghostJobs) {
                    net.minecraft.block.Block material = block.blockState.getBlock();
                    float r = buildingClear ? (material == Blocks.LOG || material == Blocks.LOG2 ? 0.9F : 0.25F) : 1F;
                    float g = buildingClear ? (material == Blocks.LOG || material == Blocks.LOG2 ? 0.7F : 0.8F) : 0.2F;
                    float b = buildingClear ? (material == Blocks.CHEST || material == Blocks.FURNACE ? 1F : 0.45F) : 0.2F;
                    RenderGlobal.renderFilledBox(new AxisAlignedBB(block.target).grow(-0.02D), r, g, b, 0.30F);
                }
                if (type != BuildingPlan.FIELD) {
                    BlockPos doorway = model.at(base, new BlockPos(0, model.surfaceY + 1, model.depth / 2), view.rotation);
                    RenderGlobal.drawSelectionBoundingBox(new AxisAlignedBB(doorway), 1F, 0.76F, 0.25F, 1F);
                }
                if (type == BuildingPlan.MINE) {
                    BlockPos mine = MineController.entry(base, view.rotation, true);
                    RenderGlobal.drawSelectionBoundingBox(new AxisAlignedBB(mine).grow(0.06D), 0.5F, 0.8F, 1F, 0.9F);
                }
            } else if (view.mode == DEPOT) {
                BlockPos pos = aimed.up();
                box = new AxisAlignedBB(pos, pos.add(1, 1, 1));
            } else if (view.mode == ROAD) {
                box = new AxisAlignedBB(aimed).grow(0.01D);
            }
            if (box != null) {
                RenderGlobal.renderFilledBox(box, red, green, blue, 0.09F);
                RenderGlobal.drawSelectionBoundingBox(box, red, green, blue, 0.95F);
            }
        }

        if (view.forestMin != null && view.forestMax != null) {
            BlockPos a = view.forestMin, b = view.forestMax;
            AxisAlignedBB forest = new AxisAlignedBB(a.getX(), a.getY() + 1, a.getZ(),
                    b.getX() + 1, a.getY() + 3, b.getZ() + 1);
            RenderGlobal.drawSelectionBoundingBox(forest, 0.25F, 0.85F, 0.75F, 0.5F);
        }
        for (VillageSnapshotPacket.WorkerView worker : view.workers) {
            net.minecraft.entity.Entity entity = mc.world.getEntityByID(worker.id);
            if (!(entity instanceof EntityWorker)) continue;
            if (entity.getDistanceSq(mc.player) <= 64 * 64) {
                int alert = worker.status.toLowerCase(java.util.Locale.ROOT).contains("caminho bloqueado") ? 0
                        : worker.hunger <= 25 ? 1 : worker.toolHealth == 0
                        && worker.role != WorkerRole.BLACKSMITH.ordinal() ? 2 : -1;
                if (alert >= 0) {
                    float[][] colors = {{1F, 0.26F, 0.26F}, {1F, 0.65F, 0.22F}, {1F, 0.9F, 0.34F}};
                    double cx = entity.posX, cy = entity.posY + entity.height + 0.35D, cz = entity.posZ;
                    RenderGlobal.renderFilledBox(new AxisAlignedBB(cx - 0.15D, cy, cz - 0.15D,
                            cx + 0.15D, cy + 0.3D, cz + 0.15D), colors[alert][0], colors[alert][1], colors[alert][2], 0.8F);
                }
            }
            if (!worker.selected && !worker.focused) continue;
            AxisAlignedBB bounds = entity.getEntityBoundingBox().grow(0.15D);
            if (worker.focused) RenderGlobal.drawSelectionBoundingBox(bounds, 0.40F, 0.86F, 1F, 1F);
            else RenderGlobal.drawSelectionBoundingBox(bounds, 0.43F, 1F, 0.49F, 1F);
            if (worker.focused && !worker.task.isEmpty()) {
                BlockPos pos = new BlockPos(worker.targetX, worker.targetY, worker.targetZ);
                RenderGlobal.drawSelectionBoundingBox(new AxisAlignedBB(pos).grow(0.05D), 1F, 0.76F, 0.34F, 0.9F);
            }
        }
        GL11.glLineWidth(1F);
        GlStateManager.depthMask(true);
        GlStateManager.disableBlend();
        GlStateManager.enableDepth();
        GlStateManager.enableLighting();
        GlStateManager.enableTexture2D();
        GlStateManager.popMatrix();
    }

    private BuildingPlan blueprint(VillageSnapshotPacket view) {
        return view.blueprint < BuildingPlan.values().length ? BuildingPlan.values()[view.blueprint] : BuildingPlan.CABIN;
    }

    private boolean clearBuilding(Minecraft mc, BlockPos base, BuildingPlan type, int rotation) {
        return mc.player.getDistanceSq(base) <= CommanderRaycast.REACH * CommanderRaycast.REACH
                && StructureBlueprint.of(type).valid(mc.world, base, rotation, type == BuildingPlan.FIELD)
                && (type != BuildingPlan.MINE || MineController.clear(mc.world, base, rotation, true));
    }

    private boolean validForest(BlockPos a, BlockPos b) {
        return Math.abs(a.getX() - b.getX()) <= 31 && Math.abs(a.getZ() - b.getZ()) <= 31;
    }

    private String modeName(int mode) {
        switch (mode) {
            case HARVEST: return "Marcar floresta";
            case DEPOT: return "Colocar depósito";
            case BUILD: return "Planejar construção";
            case ROAD: return "Pintar caminhos";
            default: return "Selecionar";
        }
    }

    private String roleName(int ordinal) {
        return ordinal >= 0 && ordinal < WorkerRole.values().length
                ? WorkerRole.values()[ordinal].title : "Construtor";
    }
    private String trim(String input, int max) {
        return input.length() <= max ? input : input.substring(0, max - 1) + "…";
    }

    private void line(Minecraft mc, String text, int x, int y, int color) {
        mc.fontRenderer.drawStringWithShadow(text, x, y, color);
    }

    private void panel(int x, int y, int width, int height) {
        Gui.drawRect(x, y, x + width, y + height, 0xD9182027);
        Gui.drawRect(x, y, x + 3, y + height, 0xFFBB965E);
    }
}
