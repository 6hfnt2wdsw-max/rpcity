package ru.rp;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

public class Build {
    public record Type(String name, long price, int w, int d, int h, Block wall, Block floor, boolean island) {}

    static final Type[] TYPES = {
        new Type("Домик", 4000, 7, 7, 4, Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS, false),
        new Type("Коттедж", 12000, 9, 9, 5, Blocks.BRICKS, Blocks.OAK_PLANKS, false),
        new Type("Вилла", 30000, 17, 13, 9, Blocks.QUARTZ_BLOCK, Blocks.DARK_OAK_PLANKS, false),
        new Type("Небесный остров", 20000, 7, 7, 4, Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS, true),
        new Type("Частный остров", 60000, 17, 13, 9, Blocks.QUARTZ_BLOCK, Blocks.DARK_OAK_PLANKS, true),
    };

    /** Координаты относительно игрока: r вправо, y вверх, d вперёд. */
    private record Site(ServerLevel level, BlockPos origin, Direction f) {
        BlockPos at(int r, int y, int d) {
            return origin.relative(f.getClockWise(), r).above(y).relative(f, d);
        }
        void set(int r, int y, int d, BlockState state) {
            level.setBlock(at(r, y, d), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        void fill(int r1, int y1, int d1, int r2, int y2, int d2, Block block) {
            for (int r = r1; r <= r2; r++)
                for (int y = y1; y <= y2; y++)
                    for (int d = d1; d <= d2; d++) set(r, y, d, block.defaultBlockState());
        }
        /** Свободно ли: нет чужих участков, сундуков и печей. */
        boolean free(int r1, int y1, int d1, int r2, int y2, int d2) {
            String dim = level.dimension().toString();
            for (int r = r1; r <= r2; r++)
                for (int y = y1; y <= y2; y++)
                    for (int d = d1; d <= d2; d++) {
                        BlockPos p = at(r, y, d);
                        if (level.getBlockEntity(p) != null) return false;
                        for (Data.House h : Data.I.houses.values())
                            if (h.contains(dim, p.getX(), p.getY(), p.getZ())) return false;
                    }
            return true;
        }
    }

    /** Коробка дома: левый передний угол в (r, 0, d). */
    private static void box(Site s, int r, int d, int w, int len, int h, Block wall, Block floor, Block door) {
        int r2 = r + w - 1, d2 = d + len - 1, mid = r + w / 2;
        s.fill(r, -1, d, r2, -1, d2, floor);
        s.fill(r, 0, d, r2, h - 1, d2, wall);
        s.fill(r + 1, 0, d + 1, r2 - 1, h - 1, d2 - 1, Blocks.AIR);
        s.fill(r, h, d, r2, h, d2, Blocks.STONE_BRICKS);
        s.set(mid, h, d + len / 2, Blocks.SEA_LANTERN.defaultBlockState());
        for (int i = 2; i < len - 2; i += 2) {
            s.set(r, 1, d + i, Blocks.GLASS.defaultBlockState());
            s.set(r2, 1, d + i, Blocks.GLASS.defaultBlockState());
        }
        s.set(mid - 2, 1, d, Blocks.GLASS.defaultBlockState());
        s.set(mid + 2, 1, d, Blocks.GLASS.defaultBlockState());
        BlockState base = door.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, s.f());
        s.set(mid, 0, d, base.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER));
        s.set(mid, 1, d, base.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
    }

    private static void furniture(Site s, int r, int d, int w, int len) {
        BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, s.f());
        s.set(r + 1, 0, d + len - 3, bed.setValue(BlockStateProperties.BED_PART, BedPart.FOOT));
        s.set(r + 1, 0, d + len - 2, bed.setValue(BlockStateProperties.BED_PART, BedPart.HEAD));
        s.set(r + w - 2, 0, d + len - 2, Blocks.CHEST.defaultBlockState());
        s.set(r + w - 3, 0, d + len - 2, Blocks.CRAFTING_TABLE.defaultBlockState());
        s.set(r + w - 4, 0, d + len - 2, Blocks.FURNACE.defaultBlockState());
    }

    private static Data.House register(Site s, String prefix, long price, int r1, int y1, int d1, int r2, int y2, int d2, int mid, int front) {
        int n = 1;
        while (Data.I.houses.containsKey(prefix + "-" + n)) n++;
        BlockPos a = s.at(r1, y1, d1), b = s.at(r2, y2, d2), t = s.at(mid, 0, front);
        Data.House h = new Data.House();
        h.name = prefix + "-" + n;
        h.price = price;
        h.dim = s.level().dimension().toString();
        h.x1 = Math.min(a.getX(), b.getX()); h.x2 = Math.max(a.getX(), b.getX());
        h.y1 = Math.min(a.getY(), b.getY()); h.y2 = Math.max(a.getY(), b.getY());
        h.z1 = Math.min(a.getZ(), b.getZ()); h.z2 = Math.max(a.getZ(), b.getZ());
        h.tx = t.getX(); h.ty = t.getY(); h.tz = t.getZ();
        Data.I.houses.put(h.name, h);
        return h;
    }

    /** Покупка: сначала деньги и место, потом стройка. */
    static void buy(ServerPlayer p, Type t, boolean mortgage) {
        Data.Account a = Game.acc(p);
        long first = mortgage ? t.price() / 5 : t.price();
        if (a.money < first) { Game.msg(p, "Не хватает денег. Нужно " + first + "₽"); return; }
        if (mortgage && Data.I.houses.values().stream().anyMatch(o -> p.getStringUUID().equals(o.owner) && o.debt > 0)) {
            Game.msg(p, "У вас уже есть ипотека."); return;
        }
        int left = -t.w() / 2, right = left + t.w() - 1, pad = t.island() ? 9 : 0;
        boolean villa = t.w() == 17, sand = villa && t.island();
        int front = villa && !t.island() ? -8 : -pad;
        Site s = new Site(p.level(), p.blockPosition().relative(p.getDirection(), 3), p.getDirection());
        if (t.island()) {
            boolean found = false;
            for (int k = 1; k <= 20 && !found; k++) {
                BlockPos sky = new BlockPos(p.getBlockX() + 48 * k, 180, p.getBlockZ());
                s = new Site(p.level(), sky, p.getDirection());
                found = s.free(left - pad, -4, -pad, right + pad, t.h(), t.d() - 1 + pad);
            }
            if (!found) { Game.msg(p, "Свободных островов рядом нет."); return; }
            Block top = sand ? Blocks.SAND : Blocks.GRASS_BLOCK;
            Block under = sand ? Blocks.SANDSTONE : Blocks.DIRT;
            for (int y = 1; y <= 4; y++)
                s.fill(left - pad + y * 2, -1 - y, -pad + y * 2, right + pad - y * 2, -1 - y, t.d() - 1 + pad - y * 2, under);
            s.fill(left - pad, -1, -pad, right + pad, -1, t.d() - 1 + pad, top);
        } else if (!s.free(left, -2, front, right, t.h() + 2, t.d() - 1)) {
            Game.msg(p, "Здесь нет места. Отойдите на пустое ровное место.");
            return;
        }
        if (villa) villa(s, left, t.wall(), t.floor());
        else {
            box(s, left, 0, t.w(), t.d(), t.h(), t.wall(), t.floor(), Blocks.OAK_DOOR);
            furniture(s, left, 0, t.w(), t.d());
            decorate(s, left, 0, t.w(), t.d(), t.h());
        }
        if (t.island()) {
            palm(s, left - 5, -4);
            palm(s, right + 5, -3);
            palm(s, left - 5, t.d() + 3);
            palm(s, right + 5, t.d() + 2);
            if (sand) s.fill(right + 3, -1, -pad, right + 4, -1, 0, Blocks.SPRUCE_PLANKS);
        }
        Data.House h = register(s, t.name().replace(' ', '_'), t.price(), left - pad, t.island() ? -5 : -2,
                Math.min(front, -pad), right + pad, t.island() ? 24 : t.h() + 2, t.d() - 1 + pad, 0, -1);
        Game.buyHouse(p, h, mortgage);
        if (t.island()) teleport(p, h);
    }

    private static void decorate(Site s, int r, int d, int w, int len, int h) {
        int r2 = r + w - 1, d2 = d + len - 1;
        for (int cr : new int[] {r, r2})
            for (int cd : new int[] {d, d2}) s.fill(cr, 0, cd, cr, h - 1, cd, Blocks.STRIPPED_OAK_LOG);
        for (int k = 1; k <= 2; k++) s.fill(r + k, h + k, d + k, r2 - k, h + k, d2 - k, Blocks.DARK_OAK_PLANKS);
    }

    private static void palm(Site s, int r, int d) {
        s.fill(r, 0, d, r, 4, d, Blocks.JUNGLE_LOG);
        BlockState leaf = Blocks.JUNGLE_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true);
        s.set(r, 5, d, leaf);
        for (int k = 1; k <= 2; k++) {
            s.set(r + k, 6 - k, d, leaf);
            s.set(r - k, 6 - k, d, leaf);
            s.set(r, 6 - k, d + k, leaf);
            s.set(r, 6 - k, d - k, leaf);
        }
    }

    /** Двухэтажная вилла 17x13 с бассейном и террасой. */
    private static void villa(Site s, int r, Block wall, Block floor) {
        int r2 = r + 16, mid = r + 8;
        box(s, r, 0, 17, 13, 4, wall, floor, Blocks.OAK_DOOR);
        s.fill(r, 4, 0, r2, 4, 12, floor);
        s.fill(r, 5, 0, r2, 7, 12, wall);
        s.fill(r + 1, 5, 1, r2 - 1, 7, 11, Blocks.AIR);
        s.fill(r, 8, 0, r2, 8, 12, Blocks.SMOOTH_QUARTZ);
        for (int k = 2; k <= 14; k += 3) {
            s.fill(r + k, 5, 0, r + k + 1, 6, 0, Blocks.GLASS);
            s.fill(r + k, 5, 12, r + k + 1, 6, 12, Blocks.GLASS);
        }
        s.fill(r, 1, 3, r, 2, 9, Blocks.GLASS);
        s.fill(r2, 1, 3, r2, 2, 9, Blocks.GLASS);
        s.set(mid, 8, 6, Blocks.SEA_LANTERN.defaultBlockState());
        s.set(r + 4, 4, 6, Blocks.SEA_LANTERN.defaultBlockState());
        s.set(r2 - 4, 4, 6, Blocks.SEA_LANTERN.defaultBlockState());
        s.fill(r + 1, 4, 3, r + 1, 4, 6, Blocks.AIR);
        BlockState stair = Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, s.f());
        for (int k = 0; k <= 4; k++) s.set(r + 1, k, 3 + k, stair);
        BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, s.f());
        for (int br : new int[] {r2 - 3, r2 - 2}) {
            s.set(br, 5, 9, bed.setValue(BlockStateProperties.BED_PART, BedPart.FOOT));
            s.set(br, 5, 10, bed.setValue(BlockStateProperties.BED_PART, BedPart.HEAD));
        }
        s.fill(r + 4, 5, 11, r + 8, 6, 11, Blocks.BOOKSHELF);
        furniture(s, r, 0, 17, 13);
        s.fill(r2 - 4, 0, 3, r2 - 2, 0, 3, Blocks.DARK_OAK_PLANKS);
        // терраса и бассейн
        s.fill(r, -1, -8, r2, -1, -1, Blocks.SMOOTH_QUARTZ);
        s.fill(r + 1, -2, -7, r + 6, -2, -3, Blocks.LIGHT_BLUE_CONCRETE);
        s.fill(r + 1, -1, -7, r + 6, -1, -3, Blocks.WATER);
    }

    static void teleport(ServerPlayer p, Data.House h) {
        if (Game.acc(p).jail > 0) { Game.msg(p, "Из тюрьмы телепорт не работает."); return; }
        for (ServerLevel level : p.level().getServer().getAllLevels())
            if (level.dimension().toString().equals(h.dim))
                p.teleportTo(level, h.tx + 0.5, h.ty, h.tz + 0.5, java.util.Set.of(), p.getYRot(), p.getXRot(), true);
    }

    record City(String name, long price, int length, Block wall) {}

    static final City[] CITIES = {
        new City("Тула", 0, 48, Blocks.BRICKS),
        new City("Питер", 20000, 72, Blocks.SANDSTONE),
        new City("Москва", 50000, 96, Blocks.RED_CONCRETE),
    };

    static void city(ServerPlayer p, City c) {
        Data.Account a = Game.acc(p);
        if (Data.I.mayors.containsKey(c.name())) { Game.msg(p, "Этот город уже построен."); return; }
        if (a.money < c.price()) { Game.msg(p, "Нужно " + c.price() + "₽"); return; }
        Site s = new Site(p.level(), p.blockPosition().relative(p.getDirection(), 3), p.getDirection());
        int len = c.length();
        if (!s.free(-18, -2, 0, 18, 10, len)) { Game.msg(p, "Мешают участок, сундук или печь. Отойдите дальше."); return; }
        s.fill(-18, -2, 0, 18, -2, len, Blocks.DIRT);
        s.fill(-18, -1, 0, 18, -1, len, Blocks.GRASS_BLOCK);
        s.fill(-18, 0, 0, 18, 10, len, Blocks.AIR);
        s.fill(-3, -1, 0, 3, -1, len, Blocks.GRAY_CONCRETE);
        for (int d = 2; d < len; d += 4) s.set(0, -1, d, Blocks.YELLOW_CONCRETE.defaultBlockState());
        for (int d = 4; d < len; d += 10)
            for (int r : new int[] {-4, 4}) {
                s.fill(r, 0, d, r, 2, d, Blocks.STONE_BRICKS);
                s.set(r, 3, d, Blocks.SEA_LANTERN.defaultBlockState());
            }
        box(s, -16, 2, 11, 11, 5, Blocks.BLUE_CONCRETE, Blocks.STONE_BRICKS, Blocks.OAK_DOOR);
        box(s, -13, 7, 5, 5, 3, Blocks.GLASS, Blocks.STONE_BRICKS, Blocks.IRON_DOOR);
        BlockPos cell = s.at(-11, 0, 9);
        Data.Jail j = new Data.Jail();
        j.dim = s.level().dimension().toString();
        j.x = cell.getX() + 0.5; j.y = cell.getY(); j.z = cell.getZ() + 0.5;
        Data.I.jail = j;
        // мэрия
        box(s, 6, 2, 11, 11, 7, Blocks.SMOOTH_QUARTZ, Blocks.YELLOW_CONCRETE, Blocks.OAK_DOOR);
        decorate(s, 6, 2, 11, 11, 7);
        // торговый ряд с продавцами
        s.fill(-16, -1, 16, -5, -1, 36, Blocks.STONE_BRICKS);
        for (int i = 0; i < Sellers.NAMES.length; i++) {
            int d = 18 + (i % 4) * 5, r = i < 4 ? -7 : -13;
            s.fill(r - 1, 0, d - 1, r - 1, 2, d - 1, Blocks.STRIPPED_OAK_LOG);
            s.fill(r - 1, 0, d + 1, r - 1, 2, d + 1, Blocks.STRIPPED_OAK_LOG);
            s.fill(r - 1, 3, d - 1, r + 1, 3, d + 1, i % 2 == 0 ? Blocks.RED_CONCRETE : Blocks.WHITE_CONCRETE);
            Sellers.spawn(s.level(), s.at(r, 0, d), Sellers.NAMES[i]);
        }
        // жилые дома: чем больше город, тем их больше
        for (int d = 16; d + 10 <= len; d += 12) house(s, c, 6, d);
        for (int d = 40; d + 10 <= len; d += 12) house(s, c, -16, d);
        BlockPos from = s.at(-18, 0, 0), to = s.at(18, 0, len);
        Data.Area area = new Data.Area();
        area.dim = s.level().dimension().toString();
        area.x1 = Math.min(from.getX(), to.getX()); area.x2 = Math.max(from.getX(), to.getX());
        area.z1 = Math.min(from.getZ(), to.getZ()); area.z2 = Math.max(from.getZ(), to.getZ());
        Data.I.areas.add(area);
        a.money -= c.price();
        Data.I.mayors.put(c.name(), p.getStringUUID());
        Data.save(p.level().getServer());
        Game.msg(p, "🏙 " + c.name() + " построен! Вы мэр: +1000₽ к зарплате за этот город.");
    }

    private static void house(Site s, City c, int r, int d) {
        box(s, r, d, 9, 8, 4, c.wall(), Blocks.SPRUCE_PLANKS, Blocks.OAK_DOOR);
        furniture(s, r, d, 9, 8);
        decorate(s, r, d, 9, 8, 4);
        register(s, c.name(), 8000, r, -1, d, r + 8, 7, d + 7, r + 4, d - 1);
    }
}
