package ru.rp;

import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

public class Data {
    public static class Account {
        public String name = "?";
        public long money = 10000;
        public boolean police, phoneGiven;
        public int stars, jail, salaryTicks;
    }
    public static class House {
        public String name, dim, owner;
        public int x1, y1, z1, x2, y2, z2, missed, ticks, tx, ty, tz;
        public long price, debt, payment;
        boolean contains(String d, int x, int y, int z) {
            return dim.equals(d) && x >= x1 && x <= x2 && y >= y1 && y <= y2 && z >= z1 && z <= z2;
        }
    }
    public static class Listing {
        public String seller;
        public long price;
        public JsonElement item;
    }
    public static class Jail { public String dim; public double x, y, z; }

    public Map<String, Account> accounts = new HashMap<>();
    public Map<String, House> houses = new LinkedHashMap<>();
    public List<Listing> market = new ArrayList<>();
    public Jail jail;
    public boolean cityBuilt;
    public Map<String, String> mayors = new HashMap<>();
    public List<Area> areas = new ArrayList<>();
    public static class Area { public String dim; public int x1, z1, x2, z2; }

    public static Data I = new Data();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Path file(MinecraftServer s) {
        return s.getWorldPath(LevelResource.ROOT).resolve("rpcity.json");
    }
    static void load(MinecraftServer s) {
        I = new Data();
        if (!Files.exists(file(s))) return;
        try {
            I = GSON.fromJson(Files.readString(file(s)), Data.class);
        } catch (IOException e) {
            throw new RuntimeException("Не удалось прочитать rpcity.json", e);
        }
    }
    static void save(MinecraftServer s) {
        try {
            Files.writeString(file(s), GSON.toJson(I));
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
    static JsonElement encode(MinecraftServer s, ItemStack stack) {
        return ItemStack.CODEC.encodeStart(s.registryAccess().createSerializationContext(JsonOps.INSTANCE), stack).getOrThrow();
    }
    static ItemStack decode(MinecraftServer s, JsonElement json) {
        return ItemStack.CODEC.parse(s.registryAccess().createSerializationContext(JsonOps.INSTANCE), json)
                .result().orElse(ItemStack.EMPTY);
    }
}
