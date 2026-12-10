package br.com.fabiano.villagecommander.network;

import br.com.fabiano.villagecommander.world.CommandSessions;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

public class CommandPacket implements IMessage {
    public enum Action { TOGGLE, SPAWN, HARVEST, DEPOT, CABIN, DELIVERY, CLEAR, SELECT, BLOCK, CANCEL, SET_ROLE, ROTATE, ROAD, SELECT_ADD, SELECT_MENU, SELECT_ADD_MENU }

    public Action action;
    public BlockPos pos;
    public int entityId;
    public int roleId = -1;

    public CommandPacket() { }

    public CommandPacket(Action action, BlockPos pos, int entityId) {
        this.action = action;
        this.pos = pos;
        this.entityId = entityId;
    }

    public CommandPacket(Action action, BlockPos pos, int entityId, int roleId) {
        this(action, pos, entityId);
        this.roleId = roleId;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        int ordinal = buf.readUnsignedByte();
        action = ordinal < Action.values().length ? Action.values()[ordinal] : Action.CLEAR;
        pos = BlockPos.fromLong(buf.readLong());
        entityId = buf.readInt();
        roleId = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeByte(action.ordinal());
        buf.writeLong(pos == null ? BlockPos.ORIGIN.toLong() : pos.toLong());
        buf.writeInt(entityId);
        buf.writeInt(roleId);
    }

    public static class Handler implements IMessageHandler<CommandPacket, IMessage> {
        @Override
        public IMessage onMessage(CommandPacket message, MessageContext context) {
            EntityPlayerMP player = context.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> CommandSessions.execute(player, message));
            return null;
        }
    }
}
