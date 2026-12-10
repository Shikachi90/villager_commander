package br.com.fabiano.villagecommander.entity;

import net.minecraft.init.Items;
import net.minecraft.item.Item;

/** Stable ordinals used only by the 0.4 packet; NBT saves role names. */
public enum WorkerRole {
    BUILDER("Construtor", Items.IRON_PICKAXE),
    LUMBERJACK("Lenhador", Items.IRON_AXE),
    FARMER("Agricultor", Items.IRON_HOE),
    BLACKSMITH("Ferreiro", null),
    MINER("Minerador", Items.IRON_PICKAXE);

    public final String title;
    public final Item tool;
    WorkerRole(String title, Item tool) { this.title = title; this.tool = tool; }
    public WorkerRole next() { return values()[(ordinal() + 1) % values().length]; }
}
