package br.com.fabiano.villagecommander.client;

import br.com.fabiano.villagecommander.VillageCommander;
import br.com.fabiano.villagecommander.entity.WorkerRole;
import br.com.fabiano.villagecommander.network.CommandPacket;
import br.com.fabiano.villagecommander.network.VillageSnapshotPacket;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

import java.io.IOException;

/** The mouse is released by GuiScreen; the HUD remains a compact inspection preview. */
public class GuiWorkerInspector extends GuiScreen {
    private final int workerId;
    private int left, top;

    public GuiWorkerInspector(int workerId) { this.workerId = workerId; }

    @Override public void initGui() {
        buttonList.clear();
        left = width / 2 - 142; top = height / 2 - 100;
        for (WorkerRole role : WorkerRole.values()) {
            int col = role.ordinal() % 2, row = role.ordinal() / 2;
            buttonList.add(new GuiButton(100 + role.ordinal(), left + 12 + col * 136,
                    top + 103 + row * 27, 128, 21, role.title));
        }
        buttonList.add(new GuiButton(200, left + 87, top + 183, 110, 20, "Voltar à vila"));
    }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        Gui.drawRect(left, top, left + 284, top + 210, 0xEE182027);
        Gui.drawRect(left, top, left + 4, top + 210, 0xFFBB965E);
        drawCenteredString(fontRenderer, "INSPEÇÃO DO TRABALHADOR #" + workerId, width / 2, top + 12, 0xEECF8A);
        VillageSnapshotPacket.WorkerView worker = null;
        for (VillageSnapshotPacket.WorkerView view : ClientControls.snapshot().workers)
            if (view.id == workerId) { worker = view; break; }
        if (worker == null) {
            drawCenteredString(fontRenderer, "Trabalhador não está carregado nesta região.", width / 2, top + 41, 0xFFB980);
        } else {
            WorkerRole role = worker.role < WorkerRole.values().length ? WorkerRole.values()[worker.role] : WorkerRole.BUILDER;
            drawString(fontRenderer, "Cargo: " + role.title + "  |  Energia: " + worker.hunger + "/100", left + 12, top + 35, 0xFFFFFF);
            drawString(fontRenderer, "Ferramenta: " + worker.toolHealth + "%  |  Tarefas: " + worker.jobs, left + 12, top + 49, 0xA8DFBB);
            drawString(fontRenderer, "Estado: " + worker.status, left + 12, top + 63, 0xC5CBD0);
            drawString(fontRenderer, worker.workplace == null ? "Posto: aguardando construção"
                    : "Posto: " + worker.workplace.getX() + ", " + worker.workplace.getY() + ", " + worker.workplace.getZ(),
                    left + 12, top + 78, 0xA9D7E5);
        }
        for (GuiButton button : buttonList) if (button.id >= 100 && button.id < 100 + WorkerRole.values().length)
            button.enabled = worker != null && worker.role != button.id - 100;
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override protected void actionPerformed(GuiButton button) throws IOException {
        if (button.id == 200) { mc.displayGuiScreen(null); return; }
        if (button.id >= 100 && button.id < 100 + WorkerRole.values().length)
            VillageCommander.NETWORK.sendToServer(new CommandPacket(CommandPacket.Action.SET_ROLE,
                    null, workerId, button.id - 100));
    }

    @Override public boolean doesGuiPauseGame() { return false; }
}
