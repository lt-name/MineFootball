package cn.lanink.minefootball.game;

import cn.lanink.minefootball.MineFootball;
import cn.lanink.minefootball.lang.I18n;
import cn.nukkit.Player;
import cn.nukkit.item.Item;
import cn.nukkit.level.Level;
import cn.nukkit.level.Location;
import cn.nukkit.utils.Config;

import java.io.File;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 玩家进入球场前保存背包、游戏模式与位置，退出或重连时还原。
 */
public final class PlayerStateStore {
    private static final String NO_TAG = "none";

    private final MineFootball plugin;
    private final File directory;

    public PlayerStateStore(MineFootball plugin) {
        this.plugin = plugin;
        this.directory = new File(plugin.getDataFolder(), "playerdata");
    }

    public boolean save(Player player) {
        if (!this.directory.exists() && !this.directory.mkdirs()) {
            return false;
        }
        Config config = new Config(this.fileOf(player), Config.JSON);
        config.set("gameMode", player.getGamemode());
        config.set("inventory", this.serialize(this.mainInventory(player)));
        config.set("armor", this.serialize(this.armorInventory(player)));
        config.set("offhand", this.serialize(player.getOffhandInventory().getContents()));
        config.set("ui", this.serialize(player.getUIInventory().getContents()));
        config.set("cursor", this.serialize(player.getCursorInventory().getContents()));
        config.set("heldSlot", player.getInventory().getHeldItemIndex());
        if (player.getLevel() != null) {
            config.set("world", player.getLevel().getName());
            config.set("x", player.x);
            config.set("y", player.y);
            config.set("z", player.z);
            config.set("yaw", player.yaw);
            config.set("pitch", player.pitch);
        }
        return config.save();
    }

    public boolean restore(Player player) {
        return this.restore(player, true, true);
    }

    public boolean restore(Player player, boolean teleportBack) {
        return this.restore(player, teleportBack, true);
    }

    /**
     * 玩家退出时恢复背包与模式，但保留位置存档，等待下次登录时传送回加入前的位置。
     */
    public boolean restoreOnQuit(Player player) {
        return this.restore(player, false, false);
    }

    private boolean restore(Player player, boolean teleportBack, boolean deleteFile) {
        File file = this.fileOf(player);
        if (!file.exists()) {
            return false;
        }
        Config config = new Config(file, Config.JSON);
        if (!config.exists("inventory")) {
            this.plugin.getLogger().warning(I18n.server("minefootball.log.corruptState", file.getName()));
            return false;
        }
        Map<Integer, Item> inventory = this.deserialize(config.get("inventory"));
        Map<Integer, Item> armor = this.deserialize(config.get("armor"));
        Map<Integer, Item> offhand = this.deserialize(config.get("offhand"));
        Map<Integer, Item> ui = this.deserialize(config.get("ui"));
        Map<Integer, Item> cursor = this.deserialize(config.get("cursor"));
        int gameMode = config.getInt("gameMode", player.getGamemode());
        int heldSlot = config.getInt("heldSlot", player.getInventory().getHeldItemIndex());

        player.getInventory().clearAll();
        player.getUIInventory().clearAll();
        player.getCursorInventory().clearAll();
        player.getInventory().setContents(inventory);
        player.getInventory().setArmorContents(armorArray(armor));
        player.getOffhandInventory().setContents(offhand);
        player.getUIInventory().setContents(ui);
        player.getCursorInventory().setContents(cursor);
        player.getInventory().setHeldItemIndex(heldSlot);
        player.setGamemode(gameMode);
        if (teleportBack) {
            this.teleportBack(player, config);
        }
        if (deleteFile && !file.delete()) {
            this.plugin.getLogger().warning(I18n.server("minefootball.log.deleteFailed", file));
        }
        return true;
    }

    private void teleportBack(Player player, Config config) {
        String worldName = config.getString("world");
        if (worldName == null || worldName.isEmpty()) {
            return;
        }
        Level level = this.plugin.getServer().getLevelByName(worldName);
        if (level == null) {
            level = this.plugin.getServer().getDefaultLevel();
            if (level == null) {
                return;
            }
            player.teleport(level.getSafeSpawn());
            return;
        }
        player.teleport(new Location(
                config.getDouble("x", player.x),
                config.getDouble("y", player.y),
                config.getDouble("z", player.z),
                config.getDouble("yaw", player.yaw),
                config.getDouble("pitch", player.pitch),
                level));
    }

    private File fileOf(Player player) {
        return new File(this.directory, player.getUniqueId() + ".json");
    }

    private Map<Integer, Item> mainInventory(Player player) {
        int size = player.getInventory().getSize();
        Map<Integer, Item> main = new LinkedHashMap<>();
        for (Map.Entry<Integer, Item> entry : player.getInventory().getContents().entrySet()) {
            if (entry.getKey() >= 0 && entry.getKey() < size) {
                main.put(entry.getKey(), entry.getValue());
            }
        }
        return main;
    }

    private Map<Integer, Item> armorInventory(Player player) {
        Map<Integer, Item> armor = new LinkedHashMap<>();
        Item[] contents = player.getInventory().getArmorContents();
        for (int i = 0; i < contents.length; i++) {
            armor.put(i, contents[i]);
        }
        return armor;
    }

    private Map<String, List<String>> serialize(Map<Integer, Item> items) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        for (Map.Entry<Integer, Item> entry : items.entrySet()) {
            Item item = entry.getValue();
            if (item == null || item.isNull() || item.getId() == Item.AIR) {
                continue;
            }
            List<String> data = new ArrayList<>(4);
            data.add(item.getNamespaceId());
            data.add(String.valueOf(item.getCount()));
            data.add(item.hasCompoundTag()
                    ? Base64.getEncoder().encodeToString(item.getCompoundTag())
                    : NO_TAG);
            data.add(String.valueOf(item.getDamage()));
            result.put(String.valueOf(entry.getKey()), data);
        }
        return result;
    }

    private Map<Integer, Item> deserialize(Object raw) {
        Map<Integer, Item> result = new LinkedHashMap<>();
        if (!(raw instanceof Map<?, ?> map)) {
            return result;
        }
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!(entry.getValue() instanceof List<?> data) || data.size() < 4) {
                continue;
            }
            try {
                result.put(Integer.parseInt(String.valueOf(entry.getKey())), itemFromData(data));
            } catch (RuntimeException e) {
                this.plugin.getLogger().warning(I18n.server("minefootball.log.skipItem", entry.getKey()));
            }
        }
        return result;
    }

    private static Item itemFromData(List<?> data) {
        Item item = Item.fromString(String.valueOf(data.get(0)));
        if (item.isNull() || item.getId() == Item.AIR) {
            throw new IllegalArgumentException(I18n.server("minefootball.log.unknownItem", data.get(0)));
        }
        item.setCount(Integer.parseInt(String.valueOf(data.get(1))));
        String tag = String.valueOf(data.get(2));
        if (!NO_TAG.equals(tag)) {
            item.setNamedTag(Item.parseCompoundTag(Base64.getDecoder().decode(tag)));
        }
        item.setDamage(Integer.parseInt(String.valueOf(data.get(3))));
        return item;
    }

    private static Item[] armorArray(Map<Integer, Item> armor) {
        Item[] result = new Item[4];
        for (int i = 0; i < result.length; i++) {
            result[i] = armor.getOrDefault(i, Item.AIR_ITEM.clone());
        }
        return result;
    }
}
