package br.com.fabiano.villagecommander.client;

import br.com.fabiano.villagecommander.VillageCommander;
import br.com.fabiano.villagecommander.entity.WorkerRole;
import br.com.fabiano.villagecommander.network.CommandPacket;
import br.com.fabiano.villagecommander.network.VillageSnapshotPacket;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Two small, non-pausing management views; data is read from the existing server snapshot. */
public class GuiVillagePanel extends GuiScreen {
    private static final ItemStack BREAD = new ItemStack(Items.BREAD);
    private static final ItemStack CHEST = new ItemStack(Blocks.CHEST);
    private static final ItemStack WHEAT = new ItemStack(Items.WHEAT);
    private static final ItemStack PICKAXE = new ItemStack(Items.IRON_PICKAXE);
    private static final ItemStack[] ROLES = {new ItemStack(Items.BRICK), new ItemStack(Items.IRON_AXE),
            new ItemStack(Items.IRON_HOE), new ItemStack(Blocks.FURNACE), PICKAXE};
    public enum Tab { WORKERS, ECONOMY }
    private Tab tab;
    private long transition;
    private boolean closing;
    private int scroll;
    private int left, top, paneWidth, paneHeight;

    public GuiVillagePanel(Tab tab) { this.tab = tab; }

    @Override public void initGui() {
        paneWidth = Math.min(494, width - 20);
        paneHeight = Math.min(362, height - 24);
        left = (width - paneWidth) / 2;
        top = (height - paneHeight) / 2;
        transition = nowMillis();
    }
    private long nowMillis() { return net.minecraft.client.Minecraft.getSystemTime(); }
    private float progress() {
        float value = Math.min(1F, (nowMillis() - transition) / 160F);
        return closing ? 1F - value : value;
    }
    private int tint(int rgb, float opacity) {
        return ((int)(Math.max(0F, Math.min(1F, opacity)) * 255) << 24) | (rgb & 0xFFFFFF);
    }
    private void label(String text, int x, int y, int color, float fade) {
        fontRenderer.drawStringWithShadow(text, x, y, tint(color, fade));
    }
    private void icon(ItemStack stack, int x, int y) {
        mc.getRenderItem().renderItemIntoGUI(stack, x, y);
    }
    private boolean inside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && my >= y && mx < x + w && my < y + h;
    }
    private void tooltip(String message, int mouseX, int mouseY) {
        drawHoveringText(Arrays.asList(message), mouseX, mouseY);
    }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (closing && progress() <= 0F) { mc.displayGuiScreen(null); return; }
        float fade = progress();
        int alpha = (int)(fade * 228);
        Gui.drawRect(left, top, left + paneWidth, top + paneHeight, (alpha << 24) | 0x19262D);
        Gui.drawRect(left, top, left + paneWidth, top + 2, tint(0xB9A079, fade));
        label("CENTRO DE COMANDO", left + 13, top + 12, 0xF3DCA8, fade);
        int tabsY = top + 33;
        Gui.drawRect(left + 12, tabsY, left + 119, tabsY + 23,
                tint(tab == Tab.WORKERS ? 0x426A70 : 0x263B42, fade));
        Gui.drawRect(left + 123, tabsY, left + 228, tabsY + 23,
                tint(tab == Tab.ECONOMY ? 0x426A70 : 0x263B42, fade));
        label("J  Trabalhadores", left + 20, tabsY + 7, 0xFFFFFF, fade);
        label("K  Recursos", left + 133, tabsY + 7, 0xFFFFFF, fade);
        label("×", left + paneWidth - 21, top + 12, 0xFFBBA4, fade);
        VillageSnapshotPacket view = ClientControls.snapshot();
        if (tab == Tab.WORKERS) drawWorkers(view, mouseX, mouseY, fade);
        else drawEconomy(view, mouseX, mouseY, fade);
        label("Clique: focar  •  Alt+clique: grupo  •  R: profissão  •  Esc: fechar",
                left + 13, top + paneHeight - 18, 0xA9BDC1, fade);
    }

    private int visibleRows() { return Math.max(1, (paneHeight - 91) / 28); }
    private void drawWorkers(VillageSnapshotPacket view, int mouseX, int mouseY, float fade) {
        int y = top + 65;
        String hover = null;
        label("ATIVOS  " + view.population + "/" + view.housing + "    VISÍVEIS  " + view.workers.size()
                + "    GRUPO  " + view.selectedCount, left + 14, y, 0xA9D7E5, fade);
        int max = Math.max(0, view.workers.size() - visibleRows());
        scroll = Math.min(scroll, max);
        for (int n = 0; n < visibleRows() && n + scroll < view.workers.size(); n++) {
            VillageSnapshotPacket.WorkerView worker = view.workers.get(n + scroll);
            int row = top + 82 + 28 * n;
            int highlight = worker.focused ? 0x375963 : worker.selected ? 0x304C43 : 0x26373D;
            if (inside(mouseX, mouseY, left + 12, row, paneWidth - 24, 26)) highlight = 0x456167;
            Gui.drawRect(left + 12, row, left + paneWidth - 12, row + 26, tint(highlight, fade));
            icon(roleIcon(worker.role), left + 18, row + 5);
            label("#" + worker.id + "  " + roleName(worker.role), left + 39, row + 4, 0xF4E5CF, fade);
            label(fontRenderer.trimStringToWidth(worker.status, Math.max(70, paneWidth - 235)),
                    left + 39, row + 15, alertColor(worker), fade);
            int rx = left + paneWidth - 115;
            icon(BREAD, rx, row + 4);
            label(worker.hunger + "%", rx + 18, row + 8, worker.hunger <= 25 ? 0xFFAD7F : 0xC9DFCC, fade);
            if (inside(mouseX, mouseY, rx, row + 3, 16, 18)) hover = "Energia: " + worker.hunger + "/100";
            if (inside(mouseX, mouseY, left + 17, row + 3, 18, 20))
                hover = roleName(worker.role) + " • ferramenta " + worker.toolHealth + "%";
            if (inside(mouseX, mouseY, left + 38, row + 14, paneWidth - 165, 12))
                hover = worker.status + (worker.task.isEmpty() ? "" : " • Próxima: " + worker.task);
        }
        if (view.workers.size() > visibleRows())
            label((scroll + 1) + "–" + Math.min(view.workers.size(), scroll + visibleRows()) + "/" + view.workers.size(),
                    left + paneWidth - 70, top + 67, 0xA9BDC1, fade);
        if (hover != null) tooltip(hover, mouseX, mouseY);
    }
    private void drawEconomy(VillageSnapshotPacket view, int mouseX, int mouseY, float fade) {
        label("ESTOQUE POR SETOR", left + 14, top + 65, 0xB8D8DA, fade);
        String[] titles = {"DEPÓSITO", "CELEIROS  " + view.barns, "MINAS  " + view.mines,
                "MATERIAIS", "COLHEITA", "CONSUMO"};
        String[] details = {"Alimento " + view.depotFood + "  •  Madeira " + view.depotLogs,
                "Alimento " + view.barnFood + "  •  Madeira " + view.barnLogs,
                "Pedra " + view.mineStoneProduced + "  •  Minérios " + view.mineOreProduced + " produzidos",
                "Tábuas " + view.stockPlanks + "  •  Carvão " + view.coal + "  •  Ferro " + view.ironOre,
                "Sementes " + view.seeds + "  •  Cenouras " + view.carrots + "  •  Batatas " + view.potatoes,
                view.mealsLastDay + " itens/dia  •  " + view.fields + " campos agrícolas"};
        ItemStack[] icons = {CHEST, WHEAT, PICKAXE, ROLES[0], WHEAT, BREAD};
        String[] tips = {"Recursos no baú central.", "Recursos nos baús dos celeiros concluídos.",
                "Produção acumulada; os itens atuais ficam nos baús da vila.",
                "Materiais somados em todo o armazenamento da vila.",
                "Sementes e alimentos disponíveis nos baús.", "Itens consumidos nas últimas 24 mil atualizações do mundo."};
        String hover = null;
        scroll = Math.min(scroll, Math.max(0, titles.length - visibleRows()));
        for (int n = 0; n < visibleRows() && n + scroll < titles.length; n++) {
            int index = n + scroll, row = top + 82 + n * 28;
            Gui.drawRect(left + 12, row, left + paneWidth - 12, row + 26, tint(0x263B42, fade));
            icon(icons[index], left + 18, row + 5);
            label(titles[index], left + 40, row + 3, 0xF1DCA9, fade);
            label(fontRenderer.trimStringToWidth(details[index], paneWidth - 55),
                    left + 40, row + 15, 0xD7E0DA, fade);
            if (inside(mouseX, mouseY, left + 17, row + 4, 19, 18)) hover = tips[index];
        }
        if (hover != null) tooltip(hover, mouseX, mouseY);
    }
    private String roleName(int role) {
        return role >= 0 && role < WorkerRole.values().length ? WorkerRole.values()[role].title : "Trabalhador";
    }
    private ItemStack roleIcon(int role) {
        return role >= 0 && role < ROLES.length ? ROLES[role] : ROLES[0];
    }
    private int alertColor(VillageSnapshotPacket.WorkerView worker) {
        if (worker.status.toLowerCase(Locale.ROOT).contains("caminho bloqueado")) return 0xFF8D86;
        if (worker.hunger <= 25) return 0xFFAD7F;
        if (worker.toolHealth == 0 && worker.role != WorkerRole.BLACKSMITH.ordinal()) return 0xF3D480;
        return 0xB7D1CA;
    }

    @Override protected void mouseClicked(int mouseX, int mouseY, int button) throws IOException {
        if (button != 0) return;
        if (inside(mouseX, mouseY, left + paneWidth - 30, top + 5, 27, 27)) { close(); return; }
        int y = top + 33;
        if (inside(mouseX, mouseY, left + 12, y, 107, 23)) { tab = Tab.WORKERS; scroll = 0; return; }
        if (inside(mouseX, mouseY, left + 123, y, 105, 23)) { tab = Tab.ECONOMY; return; }
        if (tab == Tab.WORKERS) {
            List<VillageSnapshotPacket.WorkerView> workers = ClientControls.snapshot().workers;
            for (int n = 0; n < visibleRows() && n + scroll < workers.size(); n++) {
                if (inside(mouseX, mouseY, left + 12, top + 82 + n * 28, paneWidth - 24, 26)) {
                    boolean alt = Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU);
                    VillageCommander.NETWORK.sendToServer(new CommandPacket(
                            alt ? CommandPacket.Action.SELECT_ADD_MENU : CommandPacket.Action.SELECT_MENU,
                            null, workers.get(n + scroll).id));
                    return;
                }
            }
        }
    }
    @Override protected void keyTyped(char typed, int code) throws IOException {
        if (code == Keyboard.KEY_ESCAPE || code == Keyboard.KEY_J && tab == Tab.WORKERS
                || code == Keyboard.KEY_K && tab == Tab.ECONOMY) { close(); return; }
        if (code == Keyboard.KEY_J) { tab = Tab.WORKERS; scroll = 0; return; }
        if (code == Keyboard.KEY_K) { tab = Tab.ECONOMY; return; }
        if (code == Keyboard.KEY_R && tab == Tab.WORKERS) {
            for (VillageSnapshotPacket.WorkerView worker : ClientControls.snapshot().workers)
                if (worker.focused) { mc.displayGuiScreen(new GuiWorkerInspector(worker.id)); return; }
        }
    }
    private void close() { if (!closing) { closing = true; transition = nowMillis(); } }
    @Override public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int total = tab == Tab.WORKERS ? ClientControls.snapshot().workers.size() : 6;
            int max = Math.max(0, total - visibleRows());
            scroll = Math.max(0, Math.min(max, scroll + (wheel < 0 ? 2 : -2)));
        }
    }
    @Override public boolean doesGuiPauseGame() { return false; }
}
