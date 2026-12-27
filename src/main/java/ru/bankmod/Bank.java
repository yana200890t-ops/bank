package ru.bankmod;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.monster.Vindicator;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.List;

/** Правила банка. Всё считается на сервере, время идёт только пока игрок в игре. */
public final class Bank {
    public static final int OPEN = 0, LOAN = 1, REPAY = 2, DEPOSIT = 3, WITHDRAW = 4, ANSWER = 5;
    private static final int DAY = 1200;          // игровые сутки в секундах
    private static final int TERM = 2 * DAY;      // срок кредита
    private static final int CALL_GAP = 120;      // между звонками
    private static final int VISIT_GAP = 600;     // между визитами
    private static final String OWNER = "bankOwner";

    private static int limit(CompoundTag a) {
        return Math.min(256, 64 + a.getInt("repaid") * 64);
    }

    private static void say(ServerPlayer p, String text, ChatFormatting color) {
        p.sendSystemMessage(Component.literal("[Банк] " + text).withStyle(color));
    }

    public static void send(ServerPlayer p, boolean open) {
        CompoundTag a = BankData.account(p);
        Net.toPlayer(p, new Net.State(open, a.getInt("savings"), a.getInt("debt"), limit(a), a.getInt("left")));
    }

    private static int emeralds(ServerPlayer p, int max) {
        return p.getInventory().clearOrCountMatchingItems(
                s -> s.is(Items.EMERALD), max, p.inventoryMenu.getCraftSlots());
    }

    private static int take(ServerPlayer p, int want) {
        int n = Math.min(want, emeralds(p, 0));
        if (n > 0) emeralds(p, n);
        return Math.max(n, 0);
    }

    private static void give(ServerPlayer p, int amount) {
        while (amount > 0) {
            int n = Math.min(64, amount);
            ItemHandlerHelper.giveItemToPlayer(p, new ItemStack(Items.EMERALD, n));
            amount -= n;
        }
    }

    public static void handle(ServerPlayer p, int action, int amount) {
        if (!p.isAlive() || amount < 0 || amount > 2304) return;
        CompoundTag a = BankData.account(p);
        int debt = a.getInt("debt");
        if (action == LOAN) {
            if (debt > 0) {
                say(p, "Сначала закройте старый кредит.", ChatFormatting.RED);
            } else if (amount > 0 && amount <= limit(a)) {
                a.putInt("debt", amount);
                a.putInt("principal", amount);
                a.putInt("left", TERM);
                a.putInt("age", 0);
                a.putInt("calls", 0);
                a.putInt("timer", 0);
                give(p, amount);
                say(p, "Кредит одобрен: " + amount + ". Срок: 40 минут, ставка 10% за 20 минут.", ChatFormatting.GREEN);
            }
        } else if (action == REPAY && debt > 0) {
            int paid = take(p, Math.min(amount, debt));
            a.putInt("debt", debt - paid);
            if (paid == debt) {
                // кредит поднимает лимит, только если был не меньше 64 и закрыт в срок
                if (a.getInt("left") > 0 && a.getInt("principal") >= 64) a.putInt("repaid", a.getInt("repaid") + 1);
                a.putInt("left", 0);
                removeCollectors(p);
                say(p, "Кредит закрыт. Коллекторы отозваны.", ChatFormatting.GREEN);
            }
        } else if (action == DEPOSIT) {
            a.putInt("savings", a.getInt("savings") + take(p, amount));
        } else if (action == WITHDRAW) {
            int n = Math.min(amount, a.getInt("savings"));
            a.putInt("savings", a.getInt("savings") - n);
            give(p, n);
        } else if (action == ANSWER) {
            say(p, "Коллектор: «Время пошло. Не заплатите, приедем в гости».", ChatFormatting.RED);
        }
        p.inventoryMenu.broadcastChanges();
        send(p, false);
    }

    public static void second(ServerPlayer p) {
        CompoundTag a = BankData.account(p);
        int debt = a.getInt("debt");
        if (debt <= 0 || !p.isAlive()) return;

        int age = a.getInt("age") + 1;
        a.putInt("age", age);
        if (age % DAY == 0) {
            int principal = a.getInt("principal");
            debt = Math.min(principal * 3, debt + (principal + 9) / 10);
            a.putInt("debt", debt);
            say(p, "Начислены проценты. Долг: " + debt, ChatFormatting.YELLOW);
        }

        int left = a.getInt("left");
        if (left > 0) {
            a.putInt("left", left - 1);
            if (left == 300) say(p, "До платежа осталось 5 минут.", ChatFormatting.YELLOW);
            return;
        }

        int timer = a.getInt("timer") - 1;
        a.putInt("timer", timer);
        if (timer > 0) return;
        int calls = a.getInt("calls");
        if (calls < 3) {
            call(p, calls, debt);
            a.putInt("calls", calls + 1);
            a.putInt("timer", CALL_GAP);
        } else if (!p.isCreative() && !p.isSpectator()) {
            visit(p, debt);
            a.putInt("timer", VISIT_GAP);
        }
    }

    private static void call(ServerPlayer p, int stage, int debt) {
        String[] threats = {
                "Здравствуйте! Это служба взыскания. Вы просрочили платёж: " + debt + " изумрудов. Оплатите сегодня.",
                "Опять мы. Мы знаем, где стоит ваша кровать. Долг: " + debt + ". Не тяните!",
                "Последнее предупреждение! Лошади уже запряжены. Готовьте " + debt + " изумрудов!"};
        p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 1F, 1.4F);
        say(p, "Звонок коллектора: " + threats[stage], ChatFormatting.RED);
        Net.toPlayer(p, new Net.Call(threats[stage]));
    }

    private static void visit(ServerPlayer p, int debt) {
        ServerLevel level = p.serverLevel();
        if (level.getDifficulty() == Difficulty.PEACEFUL) {
            say(p, "Коллекторы не приезжают на мирной сложности, но долг остаётся.", ChatFormatting.YELLOW);
            return;
        }
        removeCollectors(p);
        say(p, "Коллекторы приехали!", ChatFormatting.DARK_RED);
        p.playNotifySound(SoundEvents.HORSE_GALLOP, SoundSource.HOSTILE, 1F, 1F);
        int count = Math.min(3, 1 + debt / 100);
        for (int i = 0; i < count; i++) {
            BlockPos pos = arrival(p, level);
            Horse horse = EntityType.HORSE.create(level);
            Vindicator collector = EntityType.VINDICATOR.create(level);
            if (horse == null || collector == null) return;
            horse.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
            horse.setTamed(true);
            horse.getPersistentData().putUUID(OWNER, p.getUUID());
            collector.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
            collector.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.EVENT, null, null);
            collector.setCustomName(Component.literal("Коллектор"));
            collector.setPersistenceRequired();
            collector.getPersistentData().putUUID(OWNER, p.getUUID());
            collector.setTarget(p);
            level.addFreshEntity(horse);
            level.addFreshEntity(collector);
            collector.startRiding(horse);
        }
    }

    /** Точка в 8-14 блоках на поверхности, а под крышей или в пещере рядом с игроком. */
    private static BlockPos arrival(ServerPlayer p, ServerLevel level) {
        double angle = level.random.nextDouble() * Math.PI * 2;
        int distance = 8 + level.random.nextInt(7);
        BlockPos near = p.blockPosition().offset(
                (int) (Math.cos(angle) * distance), 0, (int) (Math.sin(angle) * distance));
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, near);
        return Math.abs(top.getY() - p.getBlockY()) <= 6 ? top : p.blockPosition();
    }

    private static void removeCollectors(ServerPlayer p) {
        for (ServerLevel level : p.server.getAllLevels()) {
            List<Entity> found = new ArrayList<>();
            for (Entity e : level.getAllEntities()) {
                if (e.getPersistentData().hasUUID(OWNER)
                        && e.getPersistentData().getUUID(OWNER).equals(p.getUUID())) {
                    found.add(e);
                }
            }
            found.forEach(Entity::discard);
        }
    }

    private Bank() {}
}
