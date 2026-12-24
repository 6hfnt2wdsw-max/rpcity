package ru.rp;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import java.util.*;
import java.util.function.IntConsumer;

public class PhoneMenu extends ChestMenu {
    private final Map<Integer, IntConsumer> actions;

    private PhoneMenu(int id, Inventory inv, SimpleContainer box, Map<Integer, IntConsumer> actions) {
        super(MenuType.GENERIC_9x6, id, inv, box, 6);
        this.actions = actions;
    }

    // Предметы из меню забрать нельзя: клики только запускают действия
    @Override
    public void clicked(int slot, int button, ClickType type, Player player) {
        IntConsumer action = actions.get(slot);
        if (action != null && type == ClickType.PICKUP)
            ((ServerPlayer) player).level().getServer().execute(() -> action.accept(button));
        sendAllDataToRemote();
    }
    @Override
    public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

    private static class Screen {
        final SimpleContainer box = new SimpleContainer(54);
        final Map<Integer, IntConsumer> actions = new HashMap<>();
        void put(int slot, ItemStack icon, IntConsumer action) {
            box.setItem(slot, icon);
            if (action != null) actions.put(slot, action);
        }
        void show(ServerPlayer p, String title) {
            p.openMenu(new SimpleMenuProvider((id, inv, pl) -> new PhoneMenu(id, inv, box, actions), Component.literal(title)));
        }
    }

    private static ItemStack icon(Item item, String name, String... lore) {
        ItemStack s = new ItemStack(item);
        s.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        s.set(DataComponents.LORE, new ItemLore(Arrays.stream(lore).<Component>map(Component::literal).toList()));
        return s;
    }

    static void home(ServerPlayer p) {
        Data.Account a = Game.acc(p);
        Screen s = new Screen();
        s.put(11, icon(Items.CHEST, "🛒 Маркетплейс", "Продать: /market sell <цена>"), b -> market(p, 0));
        s.put(13, icon(Items.OAK_DOOR, "🏠 Недвижимость"), b -> houses(p, 0));
        s.put(15, icon(Items.GOLD_INGOT, "🏦 Банк", "Баланс: " + a.money + "₽", "Перевод: /pay <игрок> <сумма>"), null);
        s.put(29, icon(Items.EMERALD, "🏪 Магазин и скупка"), b -> shop(p));
        s.put(33, icon(Items.BRICKS, "🏗 Построить дом или остров"), b -> catalog(p));
        if (!Data.I.cityBuilt) s.put(40, icon(Items.MAP, "🏙 Построить город", "Встаньте на ровном пустом месте,", "город появится перед вами"), b -> {
            p.closeContainer();
            Build.city(p);
        });
        s.put(31, icon(Items.BELL, "🚓 Вызвать полицию"), b -> {
            int count = 0;
            for (ServerPlayer o : p.level().getServer().getPlayerList().getPlayers()) {
                if (!Game.acc(o).police) continue;
                Game.msg(o, "🚨 Вызов от " + p.getScoreboardName() + ": " + p.blockPosition().toShortString());
                count++;
            }
            Game.msg(p, count > 0 ? "Вызов отправлен." : "Полицейских нет в сети.");
            p.closeContainer();
        });
        s.put(49, icon(Items.PAPER, "🪪 Паспорт", a.name, "Розыск: " + a.stars + "★", a.police ? "Полицейский" : "Гражданин", "Клик — сменить профессию"), b -> {
            if (a.jail > 0 || a.stars > 0) { Game.msg(p, "Преступников в полицию не берут."); return; }
            a.police = !a.police;
            Data.save(p.level().getServer());
            home(p);
        });
        s.show(p, "📱 Телефон | " + a.money + "₽");
    }

    private static void catalog(ServerPlayer p) {
        Screen s = new Screen();
        for (int i = 0; i < Build.TYPES.length; i++) {
            Build.Type t = Build.TYPES[i];
            s.put(20 + i, icon(t.island() ? Items.GRASS_BLOCK : Items.OAK_DOOR, t.name(), "Цена: " + t.price() + "₽",
                    t.island() ? "Появится в небе, вас перенесёт" : "Появится прямо перед вами",
                    "ЛКМ — купить, ПКМ — ипотека"), button -> {
                p.closeContainer();
                Build.buy(p, t, button == 1);
            });
        }
        s.put(45, icon(Items.ARROW, "Назад"), b -> home(p));
        s.show(p, "🏗 Стройка");
    }

    private static void shop(ServerPlayer p) {
        Screen s = new Screen();
        Object[][] buy = {{Items.BREAD, 16, 100}, {Items.COOKED_BEEF, 16, 200}, {Items.GOLDEN_APPLE, 2, 800},
                {Items.IRON_PICKAXE, 1, 500}, {Items.IRON_SWORD, 1, 500}, {Items.IRON_CHESTPLATE, 1, 900},
                {Items.BOW, 1, 400}, {Items.ARROW, 32, 200}, {Items.OAK_BOAT, 1, 100},
                {Items.DIAMOND, 1, 1000}, {Items.FIREWORK_ROCKET, 32, 600}, {Items.ELYTRA, 1, 25000}};
        for (int i = 0; i < buy.length; i++) {
            Item item = (Item) buy[i][0];
            int count = (int) buy[i][1], price = (int) buy[i][2];
            s.put(i, new ItemStack(item, count), b -> {
                Data.Account a = Game.acc(p);
                if (a.money < price) { Game.msg(p, "Не хватает денег."); return; }
                a.money -= price;
                Game.give(p, new ItemStack(item, count));
                Game.msg(p, "Куплено за " + price + "₽. Баланс: " + a.money + "₽");
                Data.save(p.level().getServer());
            });
            s.box.getItem(i).set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Купить: " + price + "₽"))));
        }
        Object[][] sell = {{Items.OAK_LOG, 16, 150}, {Items.WHEAT, 16, 150}, {Items.COAL, 16, 200},
                {Items.IRON_INGOT, 8, 300}, {Items.DIAMOND, 1, 500}};
        for (int i = 0; i < sell.length; i++) {
            Item item = (Item) sell[i][0];
            int count = (int) sell[i][1], price = (int) sell[i][2];
            ItemStack view = new ItemStack(item, count);
            view.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("СДАТЬ и получить " + price + "₽"))));
            s.put(27 + i, view, b -> {
                Inventory inv = p.getInventory();
                int have = 0;
                for (int j = 0; j < inv.getContainerSize(); j++)
                    if (inv.getItem(j).is(item)) have += inv.getItem(j).getCount();
                if (have < count) { Game.msg(p, "Нужно " + count + " шт."); return; }
                int left = count;
                for (int j = 0; j < inv.getContainerSize() && left > 0; j++) {
                    if (!inv.getItem(j).is(item)) continue;
                    int take = Math.min(left, inv.getItem(j).getCount());
                    inv.getItem(j).shrink(take);
                    left -= take;
                }
                Game.acc(p).money += price;
                Game.msg(p, "Сдано: +" + price + "₽");
                Data.save(p.level().getServer());
            });
        }
        s.put(45, icon(Items.ARROW, "Назад"), b -> home(p));
        s.show(p, "🏪 Сверху покупка, снизу скупка");
    }

    private static void market(ServerPlayer p, int page) {
        var server = p.level().getServer();
        Screen s = new Screen();
        List<Data.Listing> list = Data.I.market;
        for (int i = 0; i < 45 && page * 45 + i < list.size(); i++) {
            Data.Listing l = list.get(page * 45 + i);
            ItemStack item = Data.decode(server, l.item);
            boolean own = l.seller.equals(p.getStringUUID());
            ItemStack view = item.copy();
            view.set(DataComponents.LORE, new ItemLore(List.of(
                    Component.literal("Цена: " + l.price + "₽"),
                    Component.literal("Продавец: " + Data.I.accounts.get(l.seller).name),
                    Component.literal(own ? "Клик — снять с продажи" : "Клик — купить"))));
            s.put(i, view, b -> {
                if (!Data.I.market.contains(l)) { market(p, 0); return; }
                if (!own) {
                    Data.Account buyer = Game.acc(p);
                    if (buyer.money < l.price) { Game.msg(p, "Не хватает денег."); return; }
                    buyer.money -= l.price;
                    Data.I.accounts.get(l.seller).money += l.price;
                    ServerPlayer seller = Game.online(server, l.seller);
                    if (seller != null) Game.msg(seller, "🛒 Ваш товар купили: +" + l.price + "₽");
                }
                Data.I.market.remove(l);
                Game.give(p, Data.decode(server, l.item));
                Data.save(server);
                market(p, 0);
            });
        }
        s.put(45, icon(Items.ARROW, "Назад"), b -> { if (page > 0) market(p, page - 1); else home(p); });
        if (list.size() > (page + 1) * 45) s.put(53, icon(Items.ARROW, "Дальше"), b -> market(p, page + 1));
        s.show(p, "🛒 Маркетплейс");
    }

    private static void houses(ServerPlayer p, int page) {
        Screen s = new Screen();
        List<Data.House> list = new ArrayList<>(Data.I.houses.values());
        for (int i = 0; i < 45 && page * 45 + i < list.size(); i++) {
            Data.House h = list.get(page * 45 + i);
            boolean own = p.getStringUUID().equals(h.owner);
            String status = h.owner == null ? "ЛКМ — купить, ПКМ — ипотека (20% взнос)"
                    : own ? (h.debt > 0 ? "Долг " + h.debt + "₽. ЛКМ — погасить, ПКМ — домой" : "Ваш дом. ПКМ — домой") : "Продан";
            s.put(i, icon(own ? Items.LIME_BED : h.owner == null ? Items.OAK_DOOR : Items.IRON_DOOR, h.name,
                    "Цена: " + h.price + "₽", "Где: " + h.x1 + " " + h.y1 + " " + h.z1, status), button -> {
                if (Data.I.houses.get(h.name) != h) return;
                if (h.owner == null) Game.buyHouse(p, h, button == 1);
                else if (own && button == 1 && h.ty != 0) { p.closeContainer(); Build.teleport(p, h); return; }
                else Game.payOff(p, h);
                houses(p, page);
            });
        }
        s.put(45, icon(Items.ARROW, "Назад"), b -> { if (page > 0) houses(p, page - 1); else home(p); });
        if (list.size() > (page + 1) * 45) s.put(53, icon(Items.ARROW, "Дальше"), b -> houses(p, page + 1));
        s.show(p, "🏠 Недвижимость");
    }
}
