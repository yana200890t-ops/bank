package ru.bankmod;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

/** Счета всех игроков, сохраняются вместе с миром. */
public final class BankData extends SavedData {
    private final CompoundTag players;

    private BankData(CompoundTag players) {
        this.players = players;
    }

    public static CompoundTag account(ServerPlayer p) {
        BankData data = p.server.overworld().getDataStorage().computeIfAbsent(
                tag -> new BankData(tag.getCompound("players")),
                () -> new BankData(new CompoundTag()),
                "bankmod");
        CompoundTag account = data.players.getCompound(p.getStringUUID());
        data.players.put(p.getStringUUID(), account);
        data.setDirty();
        return account;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.put("players", players);
        return tag;
    }
}
