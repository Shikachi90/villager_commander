package br.com.fabiano.villagecommander;

import br.com.fabiano.villagecommander.entity.EntityWorker;
import br.com.fabiano.villagecommander.network.CommandPacket;
import br.com.fabiano.villagecommander.network.VillageSnapshotPacket;
import br.com.fabiano.villagecommander.world.CommandSessions;
import br.com.fabiano.villagecommander.world.MineConfig;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.Mod.EventHandler;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.common.registry.EntityRegistry;
import net.minecraftforge.fml.relauncher.Side;

@Mod(modid = VillageCommander.ID, name = VillageCommander.NAME, version = VillageCommander.VERSION,
        acceptedMinecraftVersions = "[1.12.2]")
public class VillageCommander {
    public static final String ID = "villagecommander";
    public static final String NAME = "Village Commander";
    public static final String VERSION = "0.6.2";

    @Mod.Instance(ID)
    public static VillageCommander INSTANCE;
    public static final SimpleNetworkWrapper NETWORK = NetworkRegistry.INSTANCE.newSimpleChannel(ID);

    @SidedProxy(clientSide = "br.com.fabiano.villagecommander.client.ClientControls",
            serverSide = "br.com.fabiano.villagecommander.world.ServerProxy")
    public static br.com.fabiano.villagecommander.world.ServerProxy proxy;

    @EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        MineConfig.load(event.getModConfigurationDirectory());
        EntityRegistry.registerModEntity(new ResourceLocation(ID, "worker"), EntityWorker.class,
                "worker", 1, this, 64, 3, true, 0xA88760, 0x317845);
        NETWORK.registerMessage(CommandPacket.Handler.class, CommandPacket.class, 0, Side.SERVER);
        NETWORK.registerMessage(VillageSnapshotPacket.Handler.class, VillageSnapshotPacket.class, 1, Side.CLIENT);
        proxy.preInit();
    }

    @EventHandler
    public void init(FMLInitializationEvent event) {
        MinecraftForge.EVENT_BUS.register(new CommandSessions());
    }
}
