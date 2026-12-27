package ru.bankmod;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class Net {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(BankMod.ID, "main"), () -> "1", "1"::equals, "1"::equals);

    public record Action(int action, int amount) {}
    public record State(boolean open, int savings, int debt, int limit, int left) {}
    public record Call(String text) {}

    public static void register() {
        CHANNEL.registerMessage(0, Action.class,
                (m, b) -> {
                    b.writeVarInt(m.action());
                    b.writeVarInt(m.amount());
                },
                b -> new Action(b.readVarInt(), b.readVarInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> {
                        ServerPlayer p = ctx.get().getSender();
                        if (p != null) Bank.handle(p, m.action(), m.amount());
                    });
                    ctx.get().setPacketHandled(true);
                });
        CHANNEL.registerMessage(1, State.class,
                (m, b) -> {
                    b.writeBoolean(m.open());
                    b.writeInt(m.savings());
                    b.writeInt(m.debt());
                    b.writeInt(m.limit());
                    b.writeInt(m.left());
                },
                b -> new State(b.readBoolean(), b.readInt(), b.readInt(), b.readInt(), b.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                            Dist.CLIENT, () -> () -> BankScreen.accept(m)));
                    ctx.get().setPacketHandled(true);
                });
        CHANNEL.registerMessage(2, Call.class,
                (m, b) -> b.writeUtf(m.text()),
                b -> new Call(b.readUtf()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                            Dist.CLIENT, () -> () -> CallScreen.open(m.text())));
                    ctx.get().setPacketHandled(true);
                });
    }

    public static void toPlayer(ServerPlayer p, Object message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), message);
    }

    public static void toServer(int action, int amount) {
        CHANNEL.sendToServer(new Action(action, amount));
    }

    private Net() {}
}
