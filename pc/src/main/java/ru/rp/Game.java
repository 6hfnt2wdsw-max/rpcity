package ru.rp;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import java.util.UUID;

public class Game {
    static void msg(ServerPlayer p, String text) { p.sendSystemMessage(Component.literal(text)); }

    static Data.Account acc(ServerPlayer p) {
        Data.Account a = Data.I.accounts.computeIfAbsent(p.getStringUUID(), k -> new Data.Account());
        a.name = p.getScoreboardName();
        return a;
    }
    static ServerPlayer online(MinecraftServer s, String id) {
        return s.getPlayerList().getPlayer(UUID.fromString(id));
    }
    static String dim(ServerPlayer p) { return p.level().dimension().toString(); }

    static ItemStack phone() {
        ItemStack s = new ItemStack(Items.CLOCK);
        s.set(DataComponents.CUSTOM_NAME, Component.literal("📱 Телефон"));
        CompoundTag t = new CompoundTag();
        t.putBoolean("rp_phone", true);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        return s;
    }
    static boolean isPhone(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d != null && d.copyTag().getBooleanOr("rp_phone", false);
    }
    static void give(ServerPlayer p, ItemStack s) {
        if (!p.getInventory().add(s) && !s.isEmpty()) p.drop(s, false);
    }

    static void buyHouse(ServerPlayer p, Data.House h, boolean mortgage) {
        Data.Account a = acc(p);
        if (h.owner != null) { msg(p, "Дом уже продан."); return; }
        long cost = mortgage ? h.price / 5 : h.price;
        if (a.money < cost) { msg(p, "Не хватает денег. Нужно " + cost + "₽"); return; }
        if (mortgage && Data.I.houses.values().stream().anyMatch(o -> p.getStringUUID().equals(o.owner) && o.debt > 0)) {
            msg(p, "У вас уже есть ипотека."); return;
        }
        a.money -= cost;
        h.owner = p.getStringUUID();
        h.debt = mortgage ? (h.price - cost) * 11 / 10 : 0;
        h.payment = (h.debt + 9) / 10;
        h.ticks = 0;
        h.missed = 0;
        msg(p, "Дом «" + h.name + "» ваш!" + (mortgage ? " Долг " + h.debt + "₽, платёж " + h.payment + "₽ каждые 20 минут." : ""));
        Data.save(p.level().getServer());
    }

    static void payOff(ServerPlayer p, Data.House h) {
        Data.Account a = acc(p);
        if (!p.getStringUUID().equals(h.owner) || h.debt <= 0) return;
        long sum = Math.min(h.debt, a.money);
        a.money -= sum;
        h.debt -= sum;
        msg(p, "Внесено " + sum + "₽. Остаток долга: " + h.debt + "₽");
        Data.save(p.level().getServer());
    }

    /** Можно ли игроку трогать блок: чужие и непроданные дома защищены. */
    static boolean canTouch(ServerPlayer p, BlockPos pos, boolean admin) {
        if (admin) return true;
        for (Data.House h : Data.I.houses.values())
            if (h.contains(dim(p), pos.getX(), pos.getY(), pos.getZ()) && !p.getStringUUID().equals(h.owner)) return false;
        return true;
    }

    /** Ломает ли игрок городское имущество (не свой дом). */
    static boolean vandal(ServerPlayer p, BlockPos pos) {
        for (Data.House h : Data.I.houses.values())
            if (h.contains(dim(p), pos.getX(), pos.getY(), pos.getZ()) && p.getStringUUID().equals(h.owner)) return false;
        for (Data.Area c : Data.I.areas)
            if (c.dim.equals(dim(p)) && pos.getX() >= c.x1 && pos.getX() <= c.x2 && pos.getZ() >= c.z1 && pos.getZ() <= c.z2)
                return true;
        return false;
    }

    /** Нарушение: +1 звезда, на трёх приезжает патруль и сажает. */
    static void crime(ServerPlayer p, String what) {
        Data.Account a = acc(p);
        if (a.police || a.jail > 0) return;
        a.stars = Math.min(5, a.stars + 1);
        msg(p, "🚨 " + what + " Розыск: " + a.stars + "★");
        if (a.stars >= 3 && Data.I.jail != null) {
            a.jail = a.stars * 30;
            a.stars = 0;
            toJail(p);
            msg(p, "🚓 Вас забрали на " + a.jail + " сек.");
        }
        Data.save(p.level().getServer());
    }

    static void toJail(ServerPlayer p) {
        Data.Jail j = Data.I.jail;
        for (ServerLevel level : p.level().getServer().getAllLevels()) {
            if (!level.dimension().toString().equals(j.dim)) continue;
            if (p.level() != level || p.distanceToSqr(j.x, j.y, j.z) > 100)
                p.teleportTo(level, j.x, j.y, j.z, java.util.Set.of(), p.getYRot(), p.getXRot(), true);
        }
    }

    static void tick(MinecraftServer s) {
        boolean second = s.getTickCount() % 20 == 0;
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            Data.Account a = acc(p);
            if (++a.salaryTicks >= 12000) {
                a.salaryTicks = 0;
                int pay = a.police ? 1500 : 700;
                pay += 1000 * (int) Data.I.mayors.values().stream().filter(p.getStringUUID()::equals).count();
                a.money += pay;
                msg(p, "💰 Зарплата: +" + pay + "₽");
            }
            if (second) Sellers.courier(p);
            if (a.jail > 0 && second && Data.I.jail != null) {
                a.jail--;
                if (a.jail == 0) msg(p, "Вы свободны. Покиньте участок.");
                else toJail(p);
            }
        }
        // Ипотека: время идёт, только пока владелец в игре
        for (Data.House h : Data.I.houses.values()) {
            if (h.owner == null || h.debt <= 0) continue;
            ServerPlayer p = online(s, h.owner);
            if (p == null || ++h.ticks < 24000) continue;
            h.ticks = 0;
            Data.Account a = acc(p);
            long sum = Math.min(h.payment, h.debt);
            if (a.money >= sum) {
                a.money -= sum;
                h.debt -= sum;
                h.missed = 0;
                msg(p, "🏦 Платёж по ипотеке " + sum + "₽. Остаток " + h.debt + "₽");
            } else if (++h.missed >= 3) {
                h.owner = null;
                h.debt = 0;
                msg(p, "🏦 Банк забрал дом «" + h.name + "» за неуплату.");
            } else {
                msg(p, "🏦 Просрочка " + h.missed + "/3! Пополните счёт.");
            }
        }
        if (s.getTickCount() % 1200 == 0) Data.save(s);
    }
}
