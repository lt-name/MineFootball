package cn.lanink.minefootball.game;
import cn.lanink.minefootball.game.arena.Arena;
import cn.lanink.minefootball.game.arena.ArenaSetup;
import cn.lanink.minefootball.game.ball.BallMode;
import cn.lanink.minefootball.game.match.ArenaMatch;
import cn.lanink.minefootball.game.match.MatchRules;

import cn.lanink.minefootball.MineFootball;
import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.level.Level;
import cn.nukkit.level.Location;
import cn.nukkit.math.AxisAlignedBB;
import cn.nukkit.math.SimpleAxisAlignedBB;
import cn.nukkit.math.Vector3;
import cn.nukkit.utils.Config;
import cn.nukkit.utils.ConfigSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 多球场注册表：从配置加载 arenas.<id> 下的所有球场，
 * 并把指令分发到对应球场的 ArenaMatch。
 */
public final class GameManager {
    private static final String ARENA_ID_PATTERN = "[A-Za-z0-9_-]+";

    private final MineFootball plugin;
    private final Map<String, ArenaMatch> matches = new LinkedHashMap<>();
    private ArenaSetup setup;
    private Runnable arenasChangedListener;

    public GameManager(MineFootball plugin) {
        this.plugin = plugin;
    }

    public ArenaSetup getSetup() {
        return this.setup;
    }

    public void setArenasChangedListener(Runnable listener) {
        this.arenasChangedListener = listener;
    }

    public void clearSetup() {
        this.setup = null;
    }

    public void loadConfig() {
        this.plugin.reloadConfig();
        Config config = this.plugin.getConfig();
        MatchRules rules = MatchRules.fromConfig(config);
        ConfigSection arenas = config.getSection("arenas");

        List<String> loadedIds = new ArrayList<>();
        for (Map.Entry<String, Object> entry : arenas.entrySet()) {
            if (!(entry.getValue() instanceof ConfigSection section)) {
                continue;
            }
            String id = entry.getKey();
            ArenaMatch match = this.matches.get(id);
            if (match != null && match.isRunning()) {
                loadedIds.add(id);
                continue;
            }
            Arena arena = Arena.fromSection(id, section);
            if (match != null) {
                match.reconfigure(arena, rules);
            } else {
                match = new ArenaMatch(this.plugin, arena, rules);
                this.matches.put(id, match);
            }
            match.syncDisplayGoals();
            loadedIds.add(id);
        }
        List<String> removedIds = new ArrayList<>();
        for (String id : this.matches.keySet()) {
            if (!loadedIds.contains(id) && !this.matches.get(id).isRunning()) {
                removedIds.add(id);
            }
        }
        for (String id : removedIds) {
            this.matches.remove(id).shutdown();
        }
        if (this.arenasChangedListener != null) {
            this.arenasChangedListener.run();
        }
    }

    /**
     * 按球场 ID 或显示名称查找球场（忽略大小写）。
     */
    public ArenaMatch match(String key) {
        if (key == null || key.isEmpty()) {
            return null;
        }
        ArenaMatch exact = this.matches.get(key);
        if (exact != null) {
            return exact;
        }
        for (ArenaMatch match : this.matches.values()) {
            Arena arena = match.getArena();
            if (arena.getId().equalsIgnoreCase(key) || arena.getName().equalsIgnoreCase(key)) {
                return match;
            }
        }
        return null;
    }

    /**
     * 命令补全候选项：所有球场的 ID 与显示名称，按配置顺序去重。
     */
    public List<String> arenaChoices() {
        Map<String, String> choices = new LinkedHashMap<>();
        for (ArenaMatch match : this.matches.values()) {
            Arena arena = match.getArena();
            choices.putIfAbsent(arena.getId().toLowerCase(Locale.ROOT), arena.getId());
            choices.putIfAbsent(arena.getName().toLowerCase(Locale.ROOT), arena.getName());
        }
        return new ArrayList<>(choices.values());
    }

    public String arenaHint() {
        if (this.matches.isEmpty()) {
            return "尚未配置球场";
        }
        List<String> names = new ArrayList<>();
        for (ArenaMatch match : this.matches.values()) {
            Arena arena = match.getArena();
            names.add(arena.getName() + "(" + arena.getId() + ")");
        }
        return "可用球场：" + String.join("、", names);
    }

    public String arenasText() {
        if (this.matches.isEmpty()) {
            return "§c尚未配置任何球场，请管理员使用 /football setup <球场ID> 创建";
        }
        StringBuilder builder = new StringBuilder("§e===== 球场列表 =====");
        for (ArenaMatch match : this.matches.values()) {
            Arena arena = match.getArena();
            builder.append('\n')
                    .append("§f").append(arena.getName())
                    .append(" §7(").append(arena.getId()).append(") §f- 世界 ")
                    .append(arena.getWorldName())
                    .append(" - ").append(match.isRunning() ? "§a进行中" : "§7未开始")
                    .append(" §f- ").append(arena.getMode().getDisplayName())
                    .append(" §f- 队伍人数 ").append(match.memberCount());
        }
        return builder.toString();
    }

    public String startOrCancelSetup(Player player, String arenaKey) {
        if (this.setup != null) {
            if (!this.setup.isOwner(player)) {
                return "§c" + this.setup.ownerName() + " 正在编辑球场，请等待其完成或取消";
            }
            this.setup.cancel("§e已取消球场设置");
            return null;
        }
        if (this.matchOf(player) != null) {
            return "§c请先使用 /football leave 离开当前队伍再编辑球场";
        }
        ArenaMatch match = this.match(arenaKey);
        String arenaId = match != null ? match.getArena().getId() : arenaKey;
        if (!isValidArenaId(arenaId)) {
            return "§c球场 ID 只能包含字母、数字、下划线和连字符";
        }
        if (match != null && match.isRunning()) {
            return "§c球场 " + match.getArena().getName() + " 比赛进行中，无法编辑球场";
        }
        if (match != null && match.memberCount() > 0) {
            return "§c球场 " + match.getArena().getName()
                    + " 内还有玩家或机器人，请先清空队伍再编辑球场";
        }
        Arena existingArena = null;
        if (match != null) {
            existingArena = match.getArena();
            Level level = this.plugin.getServer().getLevelByName(existingArena.getWorldName());
            if (level == null) {
                return "§c找不到球场世界：" + existingArena.getWorldName() + "，无法进入编辑模式";
            }
            Vector3 center = existingArena.ballSpawnPoint();
            Location target = new Location(center.x, center.y, center.z,
                    player.getYaw(), player.getPitch(), level);
            if (!player.teleport(target)) {
                return "§c传送到球场 " + existingArena.getName() + " 失败，未进入编辑模式";
            }
        }
        this.setup = new ArenaSetup(this, this.plugin, player, arenaId, match);
        return null;
    }

    public String setCenter(Player player, String arenaKey) {
        if (this.setup != null) {
            return "§c管理员正在编辑球场，无法修改球场中心";
        }
        ArenaMatch match = this.match(arenaKey);
        String arenaId = match != null ? match.getArena().getId() : arenaKey;
        if (!isValidArenaId(arenaId)) {
            return "§c球场 ID 只能包含字母、数字、下划线和连字符";
        }
        if (match != null && match.isRunning()) {
            return "§c球场 " + match.getArena().getName() + " 比赛进行中，无法修改球场中心";
        }
        Config config = this.plugin.getConfig();
        String base = "arenas." + arenaId;
        if (!config.exists(base + ".name")) {
            config.set(base + ".name", arenaId);
        }
        config.set(base + ".world", player.getLevel().getName());
        config.set(base + ".center.x", player.getFloorX() + 0.5);
        config.set(base + ".center.y", player.getY());
        config.set(base + ".center.z", player.getFloorZ() + 0.5);
        config.set(base + ".goals", new ArrayList<>());
        config.set(base + ".spawns.red", new ArrayList<>());
        config.set(base + ".spawns.blue", new ArrayList<>());
        this.plugin.saveConfig();
        this.loadConfig();
        return null;
    }

    public String setMode(String arenaKey, BallMode mode) {
        if (this.setup != null) {
            return "§c管理员正在编辑球场，无法修改玩法模式";
        }
        ArenaMatch match = this.match(arenaKey);
        if (match == null) {
            return "§c找不到球场：" + arenaKey + "（" + this.arenaHint() + "）";
        }
        if (match.isRunning()) {
            return "§c球场 " + match.getArena().getName() + " 比赛进行中，无法修改玩法模式";
        }
        Config config = this.plugin.getConfig();
        config.set("arenas." + match.getArena().getId() + ".mode", mode.getConfigName());
        this.plugin.saveConfig();
        this.loadConfig();
        return null;
    }

    public String reload() {
        if (this.matches.values().stream().anyMatch(ArenaMatch::isRunning)) {
            return "§c有球场比赛进行中，无法重载配置";
        }
        if (this.setup != null) {
            return "§c管理员正在编辑球场，无法重载配置";
        }
        this.loadConfig();
        return null;
    }

    public String join(Player player, String arenaKey, Team team) {
        if (this.setup != null) {
            return "§c管理员正在编辑球场，请等待设置完成或取消";
        }
        ArenaMatch target;
        if (arenaKey == null) {
            target = this.randomJoinableArena();
            if (target == null) {
                return this.matches.isEmpty() ? "§c尚未配置球场"
                        : "§c当前没有可加入的球场（已满员或正在比赛）";
            }
        } else {
            target = this.match(arenaKey);
            if (target == null) {
                return "§c找不到球场：" + arenaKey + "（" + this.arenaHint() + "）";
            }
        }
        ArenaMatch current = this.matchOf(player);
        if (current != null && current != target) {
            return "§c你已在球场 " + current.getArena().getName() + " 的"
                    + current.teamOf(player).coloredName() + "§c，请先使用 /football leave 退出";
        }
        if (team == null) {
            team = target.randomOpenTeam();
            if (team == null) {
                return "§c该球场两队都已满员，无法加入";
            }
        }
        return target.join(player, team);
    }

    private ArenaMatch randomJoinableArena() {
        List<ArenaMatch> candidates = new ArrayList<>();
        for (ArenaMatch match : this.matches.values()) {
            if (!match.isRunning() && !match.isFull()) {
                candidates.add(match);
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }
        return candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
    }

    public String leave(Player player) {
        ArenaMatch match = this.matchOf(player);
        if (match == null) {
            return "§c你不在任何球场的队伍中";
        }
        return match.leave(player);
    }

    public void handleQuit(Player player) {
        for (ArenaMatch match : this.matches.values()) {
            match.handleQuit(player);
        }
    }

    public ArenaMatch matchOf(Entity entity) {
        if (!(entity instanceof Player player)) {
            return null;
        }
        for (ArenaMatch match : this.matches.values()) {
            if (match.isParticipant(player)) {
                return match;
            }
        }
        return null;
    }

    public boolean shouldCancelDamage(Entity victim, Entity damager) {
        for (ArenaMatch match : this.matches.values()) {
            if (match.isBotEntity(victim) || match.isBotEntity(damager)
                    || match.isParticipant(victim) || match.isParticipant(damager)) {
                return true;
            }
        }
        return false;
    }

    public boolean isArenaProtectedBlock(String worldName, int x, int z) {
        for (ArenaMatch match : this.matches.values()) {
            Arena arena = match.getArena();
            if (arena.getWorldName().equals(worldName) && arena.containsBlockPosition(x, z)) {
                return true;
            }
        }
        return false;
    }

    public boolean blocksGoalFrame(Player player, Location from, Location to) {
        AxisAlignedBB fromBox = playerBox(player, from);
        AxisAlignedBB toBox = playerBox(player, to);
        for (ArenaMatch match : this.matches.values()) {
            Arena arena = match.getArena();
            if (!arena.getWorldName().equals(player.getLevel().getName())) {
                continue;
            }
            if (arena.blocksGoalFrame(fromBox, toBox)) {
                return true;
            }
        }
        return false;
    }

    private static AxisAlignedBB playerBox(Player player, Location location) {
        double half = player.getWidth() / 2.0;
        return new SimpleAxisAlignedBB(
                location.x - half, location.y, location.z - half,
                location.x + half, location.y + player.getHeight(), location.z + half);
    }

    public void shutdown() {
        if (this.setup != null) {
            this.setup.cancel(null);
        }
        for (ArenaMatch match : this.matches.values()) {
            match.shutdown();
        }
    }

    public void tick() {
        if (this.setup != null) {
            this.setup.tick();
        }
        for (ArenaMatch match : this.matches.values()) {
            match.tick();
        }
    }

    private static boolean isValidArenaId(String arenaId) {
        return arenaId != null && arenaId.matches(ARENA_ID_PATTERN);
    }
}
