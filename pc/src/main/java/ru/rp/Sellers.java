package ru.rp;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import java.util.*;

public class Sellers {
    record Offer(ItemStack stack, int price) {}

    static final String[] NAMES = {"Продавец Галя", "Продавец Ванёк", "Шаурма у Ашота", "Баба Зина",
            "Бариста Лиза", "Пиццерия Марио", "Рыбак Петрович", "Кузнец Семён"};

    private static Offer item(Item item, int count, String name, int price) {
        ItemStack s = new ItemStack(item, count);
        if (name != null) s.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return new Offer(s, price);
    }
    private static Offer wear(Item item, String name, int color, int price) {
        Offer o = item(item, 1, name, price);
        o.stack().set(DataComponents.DYED_COLOR, new DyedItemColor(color));
        return o;
    }

    static List<Offer> brands() {
        ItemStack iphone = Game.phone();
        iphone.set(DataComponents.CUSTOM_NAME, Component.literal("📱 iPhone"));
        return List.of(new Offer(iphone, 15000),
                wear(Items.LEATHER_BOOTS, "Кроссовки Nike", 0xFFFFFF, 1200),
                wear(Items.LEATHER_CHESTPLATE, "Худи Nike", 0x202020, 2000),
                wear(Items.LEATHER_LEGGINGS, "Штаны Adidas", 0x1A1A1A, 1500),
                wear(Items.LEATHER_CHESTPLATE, "Олимпийка Adidas", 0x1F4FBF, 2200),
                wear(Items.LEATHER_BOOTS, "Кроссовки Adidas", 0x202020, 1100),
                wear(Items.LEATHER_HELMET, "Кепка Puma", 0xB02020, 600));
    }

    private static List<Offer> goods(String name) {
        return switch (name) {
            case "Продавец Галя" -> List.of(item(Items.BREAD, 8, null, 60), item(Items.APPLE, 8, null, 50), item(Items.CAKE, 1, null, 150));
            case "Продавец Ванёк" -> List.of(item(Items.TORCH, 32, null, 90), item(Items.SHEARS, 1, null, 120), item(Items.COMPASS, 1, null, 300));
            case "Шаурма у Ашота" -> List.of(item(Items.BREAD, 1, "Шаурма вокзальная", 150), item(Items.COOKED_CHICKEN, 4, "Курица гриль", 200));
            case "Баба Зина" -> List.of(item(Items.COOKIE, 8, "Бабушкины печенья", 60), item(Items.MUSHROOM_STEW, 1, "Домашний суп", 100));
            case "Бариста Лиза" -> List.of(item(Items.HONEY_BOTTLE, 1, "Кофе", 120), item(Items.COOKIE, 4, "Печенька к кофе", 40));
            case "Пиццерия Марио" -> List.of(item(Items.PUMPKIN_PIE, 2, "Пицца", 250));
            case "Рыбак Петрович" -> List.of(item(Items.FISHING_ROD, 1, null, 150), item(Items.COOKED_SALMON, 8, null, 180));
            default -> List.of(item(Items.IRON_PICKAXE, 1, null, 500), item(Items.IRON_SWORD, 1, null, 500), item(Items.SHIELD, 1, null, 250));
        };
    }

    static boolean isSeller(String name) { return Arrays.asList(NAMES).contains(name); }
    static void open(ServerPlayer p, String name) { PhoneMenu.offers(p, name, goods(name)); }

    static void spawn(ServerLevel level, BlockPos pos, String name) {
        var v = EntityType.VILLAGER.create(level, EntitySpawnReason.COMMAND);
        if (v == null) return;
        v.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        v.setCustomName(Component.literal(name));
        v.setCustomNameVisible(true);
        v.setNoAi(true);
        v.setInvulnerable(true);
        v.setPersistenceRequired();
        level.addFreshEntity(v);
    }

    private static final Map<UUID, BlockPos> ORDERS = new HashMap<>();

    static void order(ServerPlayer p) {
        BlockPos t = ORDERS.computeIfAbsent(p.getUUID(), k -> {
            Random r = new Random();
            return p.blockPosition().offset((r.nextBoolean() ? 1 : -1) * (60 + r.nextInt(60)), 0,
                    (r.nextBoolean() ? 1 : -1) * (60 + r.nextInt(60)));
        });
        Game.msg(p, "📦 Доставьте заказ: X " + t.getX() + ", Z " + t.getZ() + " (координаты на F3). Оплата 1500₽");
    }
    static void courier(ServerPlayer p) {
        BlockPos t = ORDERS.get(p.getUUID());
        if (t == null || Math.abs(p.getBlockX() - t.getX()) > 5 || Math.abs(p.getBlockZ() - t.getZ()) > 5) return;
        ORDERS.remove(p.getUUID());
        Game.acc(p).money += 1500;
        Game.msg(p, "📦 Заказ доставлен: +1500₽");
    }
}
