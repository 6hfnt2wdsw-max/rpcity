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
        new Type("Вилла", 30000, 13, 11, 6, Blocks.QUARTZ_BLOCK, Blocks.DARK_OAK_PLANKS, false),
        new Type("Небесный остров", 20000, 7, 7, 4, Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS, true),
        new Type("Элитный остров", 50000, 11, 11, 5, Blocks.SMOOTH_QUARTZ, Blocks.DARK_OAK_PLANKS, true),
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
        int left = -t.w() / 2, right = left + t.w() - 1, pad = t.island() ? 4 : 0;
        Site s = new Site(p.level(), p.blockPosition().relative(p.getDirection(), 3), p.getDirection());
        if (t.island()) {
            boolean found = false;
            for (int k = 1; k <= 20 && !found; k++) {
                BlockPos sky = new BlockPos(p.getBlockX() + 48 * k, 180, p.getBlockZ());
                s = new Site(p.level(), sky, p.getDirection());
                found = s.free(left - pad, -4, -pad, right + pad, t.h(), t.d() - 1 + pad);
            }
            if (!found) { Game.msg(p, "Свободных островов рядом нет."); return; }
            for (int y = 1; y <= 3; y++)
                s.fill(left - pad + y, -1 - y, -pad + y, right + pad - y, -1 - y, t.d() - 1 + pad - y, Blocks.DIRT);
            s.fill(left - pad, -1, -pad, right + pad, -1, t.d() - 1 + pad, Blocks.GRASS_BLOCK);
        } else if (!s.free(left, -1, 0, right, t.h(), t.d() - 1)) {
            Game.msg(p, "Здесь нет места: рядом участок, сундук или печь. Отойдите на пустое место.");
            return;
        }
        box(s, left, 0, t.w(), t.d(), t.h(), t.wall(), t.floor(), Blocks.OAK_DOOR);
        furniture(s, left, 0, t.w(), t.d());
        Data.House h = register(s, t.name().replace(' ', '_'), t.price(),
                left - pad, -1 - (t.island() ? 3 : 0), -pad, right + pad, t.island() ? 20 : t.h(), t.d() - 1 + pad, 0, -1);
        if (!t.island()) { h.tx = s.at(0, 0, -1).getX(); h.tz = s.at(0, 0, -1).getZ(); }
        Game.buyHouse(p, h, mortgage);
        if (t.island()) teleport(p, h);
    }

    static void teleport(ServerPlayer p, Data.House h) {
        if (Game.acc(p).jail > 0) { Game.msg(p, "Из тюрьмы телепорт не работает."); return; }
        for (ServerLevel level : p.level().getServer().getAllLevels())
            if (level.dimension().toString().equals(h.dim))
                p.teleportTo(level, h.tx + 0.5, h.ty, h.tz + 0.5, java.util.Set.of(), p.getYRot(), p.getXRot(), true);
    }

    static void city(ServerPlayer p) {
        if (Data.I.cityBuilt) { Game.msg(p, "Город уже построен."); return; }
        Site s = new Site(p.level(), p.blockPosition().relative(p.getDirection(), 3), p.getDirection());
        if (!s.free(-18, -1, 0, 18, 8, 48)) { Game.msg(p, "Мешают участок, сундук или печь. Отойдите дальше."); return; }
        s.fill(-18, -2, 0, 18, -2, 48, Blocks.DIRT);
        s.fill(-18, -1, 0, 18, -1, 48, Blocks.GRASS_BLOCK);
        s.fill(-18, 0, 0, 18, 8, 48, Blocks.AIR);
        s.fill(-3, -1, 0, 3, -1, 48, Blocks.GRAY_CONCRETE);
        for (int d = 2; d <= 46; d += 4) s.set(0, -1, d, Blocks.YELLOW_CONCRETE.defaultBlockState());
        for (int d = 4; d <= 44; d += 10)
            for (int r : new int[] {-4, 4}) {
                s.fill(r, 0, d, r, 2, d, Blocks.STONE_BRICKS);
                s.set(r, 3, d, Blocks.SEA_LANTERN.defaultBlockState());
            }
        // Полицейский участок с камерой
        box(s, -16, 2, 11, 11, 5, Blocks.BLUE_CONCRETE, Blocks.STONE_BRICKS, Blocks.OAK_DOOR);
        box(s, -13, 7, 5, 5, 3, Blocks.GLASS, Blocks.STONE_BRICKS, Blocks.IRON_DOOR);
        BlockPos cell = s.at(-11, 0, 9);
        Data.Jail j = new Data.Jail();
        j.dim = s.level().dimension().toString();
        j.x = cell.getX() + 0.5; j.y = cell.getY(); j.z = cell.getZ() + 0.5;
        Data.I.jail = j;
        // Банк и магазин (покупки и счёт — в телефоне)
        box(s, 6, 2, 11, 11, 5, Blocks.SMOOTH_QUARTZ, Blocks.YELLOW_CONCRETE, Blocks.OAK_DOOR);
        box(s, -16, 17, 11, 9, 5, Blocks.LIME_CONCRETE, Blocks.OAK_PLANKS, Blocks.OAK_DOOR);
        // Четыре готовых дома на продажу
        int[][] spots = {{6, 17}, {6, 29}, {-16, 30}, {6, 40}};
        for (int[] spot : spots) {
            box(s, spot[0], spot[1], 9, 8, 4, Blocks.BRICKS, Blocks.SPRUCE_PLANKS, Blocks.OAK_DOOR);
            furniture(s, spot[0], spot[1], 9, 8);
            register(s, "Городской_дом", 8000, spot[0], -1, spot[1], spot[0] + 8, 4, spot[1] + 7, spot[0] + 4, spot[1] - 1);
        }
        Data.I.cityBuilt = true;
        Data.save(p.level().getServer());
        Game.msg(p, "🏙 Город построен! Участок, тюрьма, банк, магазин и 4 дома на продажу.");
    }
}
