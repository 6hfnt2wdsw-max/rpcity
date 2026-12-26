package ru.rp;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import java.util.*;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public class RpMod implements ModInitializer {
    private final Map<UUID, BlockPos> pos1 = new HashMap<>(), pos2 = new HashMap<>();

    private static boolean admin(CommandSourceStack s) {
        return Commands.<CommandSourceStack>hasPermission(Commands.LEVEL_GAMEMASTERS).test(s);
    }
    private static ServerPlayer self(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return c.getSource().getPlayerOrException();
    }
    private static ServerPlayer target(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return EntityArgument.getPlayer(c, "player");
    }
    private static boolean cop(ServerPlayer p) {
        if (Game.acc(p).police) return true;
        Game.msg(p, "Вы не полицейский.");
        return false;
    }
    private static int done(ServerPlayer p, String text) {
        Game.msg(p, text);
        Data.save(p.level().getServer());
        return 1;
    }

    @Override
    public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(Data::load);
        ServerLifecycleEvents.SERVER_STOPPING.register(Data::save);
        ServerTickEvents.END_SERVER_TICK.register(Game::tick);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            Data.Account a = Game.acc(handler.player);
            if (!a.phoneGiven) {
                a.phoneGiven = true;
                Game.give(handler.player, Game.phone());
            }
        });
        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (!(player instanceof ServerPlayer p) || !Game.isPhone(p.getItemInHand(hand))) return InteractionResult.PASS;
            PhoneMenu.home(p);
            return InteractionResult.SUCCESS;
        });
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!(player instanceof ServerPlayer p) || entity.getCustomName() == null) return InteractionResult.PASS;
            String name = entity.getCustomName().getString();
            if (!Sellers.isSeller(name)) return InteractionResult.PASS;
            if (hand == InteractionHand.MAIN_HAND) Sellers.open(p, name);
            return InteractionResult.SUCCESS;
        });
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!(player instanceof ServerPlayer p)) return InteractionResult.PASS;
            if (entity instanceof ServerPlayer) Game.crime(p, "Нападение на человека.");
            else if (entity.getCustomName() != null && Sellers.isSeller(entity.getCustomName().getString())) {
                Game.crime(p, "Нападение на продавца.");
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!(player instanceof ServerPlayer p)) return InteractionResult.PASS;
            if (Game.isPhone(p.getItemInHand(hand))) {
                PhoneMenu.home(p);
                return InteractionResult.SUCCESS;
            }
            boolean a = admin(p.createCommandSourceStack());
            boolean ok = Game.canTouch(p, hit.getBlockPos(), a)
                    && Game.canTouch(p, hit.getBlockPos().relative(hit.getDirection()), a);
            return ok ? InteractionResult.PASS : InteractionResult.FAIL;
        });
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> {
            if (!(player instanceof ServerPlayer p) || admin(p.createCommandSourceStack())) return true;
            if (Game.vandal(p, pos)) {
                Game.crime(p, "Порча городского имущества.");
                return false;
            }
            return Game.canTouch(p, pos, false);
        });

        CommandRegistrationCallback.EVENT.register((d, registry, env) -> {
            d.register(literal("phone").executes(c -> {
                ServerPlayer p = self(c);
                Game.give(p, Game.phone());
                return 1;
            }));

            d.register(literal("pay").then(argument("player", EntityArgument.player())
                    .then(argument("sum", IntegerArgumentType.integer(1)).executes(c -> {
                        ServerPlayer p = self(c), t = target(c);
                        int sum = IntegerArgumentType.getInteger(c, "sum");
                        if (p == t || Game.acc(p).money < sum) return done(p, "Перевод невозможен.");
                        Game.acc(p).money -= sum;
                        Game.acc(t).money += sum;
                        Game.msg(t, "Перевод от " + p.getScoreboardName() + ": +" + sum + "₽");
                        return done(p, "Переведено " + sum + "₽");
                    }))));

            d.register(literal("market").then(literal("sell")
                    .then(argument("price", IntegerArgumentType.integer(1)).executes(c -> {
                        ServerPlayer p = self(c);
                        ItemStack held = p.getMainHandItem();
                        if (held.isEmpty() || Game.isPhone(held)) return done(p, "Возьмите товар в руку.");
                        Game.acc(p);
                        Data.Listing l = new Data.Listing();
                        l.seller = p.getStringUUID();
                        l.price = IntegerArgumentType.getInteger(c, "price");
                        l.item = Data.encode(c.getSource().getServer(), held.copy());
                        Data.I.market.add(l);
                        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                        return done(p, "Товар выставлен.");
                    }))));

            d.register(literal("house").requires(RpMod::admin)
                    .then(literal("pos1").executes(c -> {
                        ServerPlayer p = self(c);
                        pos1.put(p.getUUID(), p.blockPosition());
                        return done(p, "Точка 1 сохранена.");
                    }))
                    .then(literal("pos2").executes(c -> {
                        ServerPlayer p = self(c);
                        pos2.put(p.getUUID(), p.blockPosition());
                        return done(p, "Точка 2 сохранена.");
                    }))
                    .then(literal("create").then(argument("name", StringArgumentType.word())
                            .then(argument("price", IntegerArgumentType.integer(1)).executes(c -> {
                                ServerPlayer p = self(c);
                                BlockPos a = pos1.get(p.getUUID()), b = pos2.get(p.getUUID());
                                if (a == null || b == null) return done(p, "Сначала /house pos1 и /house pos2");
                                Data.House h = new Data.House();
                                h.name = StringArgumentType.getString(c, "name");
                                if (Data.I.houses.containsKey(h.name)) return done(p, "Такое имя уже есть.");
                                h.price = IntegerArgumentType.getInteger(c, "price");
                                h.dim = Game.dim(p);
                                h.x1 = Math.min(a.getX(), b.getX()); h.x2 = Math.max(a.getX(), b.getX());
                                h.y1 = Math.min(a.getY(), b.getY()); h.y2 = Math.max(a.getY(), b.getY());
                                h.z1 = Math.min(a.getZ(), b.getZ()); h.z2 = Math.max(a.getZ(), b.getZ());
                                Data.I.houses.put(h.name, h);
                                return done(p, "Дом создан и выставлен на продажу.");
                            }))))
                    .then(literal("remove").then(argument("name", StringArgumentType.word()).executes(c -> {
                        Data.I.houses.remove(StringArgumentType.getString(c, "name"));
                        return done(self(c), "Удалено.");
                    }))));

            d.register(literal("police")
                    .then(literal("hire").requires(RpMod::admin).then(argument("player", EntityArgument.player()).executes(c -> {
                        Game.acc(target(c)).police = true;
                        Game.msg(target(c), "Вы приняты в полицию.");
                        return done(self(c), "Принят.");
                    })))
                    .then(literal("fire").requires(RpMod::admin).then(argument("player", EntityArgument.player()).executes(c -> {
                        Game.acc(target(c)).police = false;
                        Game.msg(target(c), "Вы уволены из полиции.");
                        return done(self(c), "Уволен.");
                    })))
                    .then(literal("setjail").requires(RpMod::admin).executes(c -> {
                        ServerPlayer p = self(c);
                        Data.Jail j = new Data.Jail();
                        j.dim = Game.dim(p);
                        j.x = p.getX(); j.y = p.getY(); j.z = p.getZ();
                        Data.I.jail = j;
                        return done(p, "Тюрьма установлена.");
                    }))
                    .then(literal("wanted").then(argument("player", EntityArgument.player())
                            .then(argument("stars", IntegerArgumentType.integer(0, 5)).executes(c -> {
                                ServerPlayer p = self(c);
                                if (!cop(p)) return 0;
                                int stars = IntegerArgumentType.getInteger(c, "stars");
                                Game.acc(target(c)).stars = stars;
                                Game.msg(target(c), "Ваш уровень розыска: " + stars + "★");
                                return done(p, "Готово.");
                            }))))
                    .then(literal("fine").then(argument("player", EntityArgument.player())
                            .then(argument("sum", IntegerArgumentType.integer(1, 10000)).executes(c -> {
                                ServerPlayer p = self(c), t = target(c);
                                if (!cop(p)) return 0;
                                if (p == t || p.level() != t.level() || p.distanceTo(t) > 5) return done(p, "Подойдите к нарушителю.");
                                long sum = Math.min(IntegerArgumentType.getInteger(c, "sum"), Game.acc(t).money);
                                Game.acc(t).money -= sum;
                                Game.msg(t, "Штраф: " + sum + "₽");
                                return done(p, "Оштрафован на " + sum + "₽");
                            }))))
                    .then(literal("arrest").then(argument("player", EntityArgument.player()).executes(c -> {
                        ServerPlayer p = self(c), t = target(c);
                        if (!cop(p)) return 0;
                        Data.Account a = Game.acc(t);
                        if (Data.I.jail == null) return done(p, "Тюрьма не задана: /police setjail");
                        if (p == t || a.stars == 0) return done(p, "Игрок не в розыске.");
                        if (p.level() != t.level() || p.distanceTo(t) > 4) return done(p, "Слишком далеко.");
                        a.jail = a.stars * 60;
                        a.stars = 0;
                        Game.toJail(t);
                        Game.msg(t, "Вы арестованы на " + a.jail + " сек.");
                        return done(p, "Арестован.");
                    }))));
        });
    }
}
