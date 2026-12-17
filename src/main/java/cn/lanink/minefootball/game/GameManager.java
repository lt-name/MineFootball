package cn.lanink.minefootball.game;
import cn.lanink.minefootball.game.arena.Arena;
import cn.lanink.minefootball.game.arena.ArenaSetup;
import cn.lanink.minefootball.game.ball.BallMode;
import cn.lanink.minefootball.game.match.ArenaMatch;
import cn.lanink.minefootball.game.match.MatchRules;
import cn.lanink.minefootball.lang.I18n;

import cn.lanink.minefootball.MineFootball;
import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.lang.LangCode;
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

    public String arenaHint(LangCode lang) {
        if (this.matches.isEmpty()) {
            return I18n.tr(lang, "minefootball.arena.hint.empty");
        }
        List<String> names = new ArrayList<>();
        for (ArenaMatch match : this.matches.values()) {
            Arena arena = match.getArena();
            names.add(I18n.tr(lang, "minefootball.arena.hint.item", arena.getName(), arena.getId()));
        }
        return I18n.tr(lang, "minefootball.arena.hint",
                String.join(I18n.tr(lang, "minefootball.list.separator"), names));
    }

    public String arenasText(LangCode lang) {
        if (this.matches.isEmpty()) {
            return I18n.tr(lang, "minefootball.arena.none");
        }
        StringBuilder builder = new StringBuilder(I18n.tr(lang, "minefootball.arena.list.title"));
        for (ArenaMatch match : this.matches.values()) {
            Arena arena = match.getArena();
            String status = I18n.tr(lang, match.isRunning()
                    ? "minefootball.arena.status.running" : "minefootball.arena.status.idle");
            builder.append('\n')
                    .append(I18n.tr(lang, "minefootball.arena.list.entry",
                            arena.getName(), arena.getId(), arena.getWorldName(),
                            status, arena.getMode(), match.memberCount()));
        }
        return builder.toString();
    }

    private String arenaNotFound(LangCode lang, String key) {
        return I18n.tr(lang, "minefootball.arena.error.notFound", key, this.arenaHint(lang));
    }

    public String startOrCancelSetup(Player player, String arenaKey) {
        LangCode lang = I18n.lang(player);
        if (this.setup != null) {
            if (!this.setup.isOwner(player)) {
                return I18n.tr(lang, "minefootball.setup.busy", this.setup.ownerName());
            }
            this.setup.cancel("minefootball.setup.cancelled");
            return null;
        }
        if (this.matchOf(player) != null) {
            return I18n.tr(lang, "minefootball.setup.error.inTeam");
        }
        ArenaMatch match = this.match(arenaKey);
        String arenaId = match != null ? match.getArena().getId() : arenaKey;
        if (!isValidArenaId(arenaId)) {
            return I18n.tr(lang, "minefootball.arena.error.invalidId");
        }
        if (match != null && match.isRunning()) {
            return I18n.tr(lang, "minefootball.setup.error.running", match.getArena().getName());
        }
        if (match != null && match.memberCount() > 0) {
            return I18n.tr(lang, "minefootball.setup.error.occupied", match.getArena().getName());
        }
        Arena existingArena = null;
        if (match != null) {
            existingArena = match.getArena();
            Level level = this.plugin.getServer().getLevelByName(existingArena.getWorldName());
            if (level == null) {
                return I18n.tr(lang, "minefootball.setup.error.worldMissing", existingArena.getWorldName());
            }
            Vector3 center = existingArena.ballSpawnPoint();
            Location target = new Location(center.x, center.y, center.z,
                    player.getYaw(), player.getPitch(), level);
            if (!player.teleport(target)) {
                return I18n.tr(lang, "minefootball.setup.error.teleport", existingArena.getName());
            }
        }
        this.setup = new ArenaSetup(this, this.plugin, player, arenaId, match);
        return null;
    }

    public String setCenter(Player player, String arenaKey) {
        LangCode lang = I18n.lang(player);
        if (this.setup != null) {
            return I18n.tr(lang, "minefootball.setup.error.editingCenter");
        }
        ArenaMatch match = this.match(arenaKey);
        String arenaId = match != null ? match.getArena().getId() : arenaKey;
        if (!isValidArenaId(arenaId)) {
            return I18n.tr(lang, "minefootball.arena.error.invalidId");
        }
        if (match != null && match.isRunning()) {
            return I18n.tr(lang, "minefootball.arena.setCenter.running", match.getArena().getName());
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

    public String setMode(LangCode lang, String arenaKey, BallMode mode) {
        if (this.setup != null) {
            return I18n.tr(lang, "minefootball.setup.error.editingMode");
        }
        ArenaMatch match = this.match(arenaKey);
        if (match == null) {
            return this.arenaNotFound(lang, arenaKey);
        }
        if (match.isRunning()) {
            return I18n.tr(lang, "minefootball.arena.setMode.running", match.getArena().getName());
        }
        Config config = this.plugin.getConfig();
        config.set("arenas." + match.getArena().getId() + ".mode", mode.getConfigName());
        this.plugin.saveConfig();
        this.loadConfig();
        return null;
    }

    public String reload(LangCode lang) {
        if (this.matches.values().stream().anyMatch(ArenaMatch::isRunning)) {
            return I18n.tr(lang, "minefootball.reload.error.running");
        }
        if (this.setup != null) {
            return I18n.tr(lang, "minefootball.setup.error.editingReload");
        }
        this.loadConfig();
        return null;
    }

    public String join(Player player, String arenaKey, Team team) {
        LangCode lang = I18n.lang(player);
        if (this.setup != null) {
            return I18n.tr(lang, "minefootball.setup.error.wait");
        }
        ArenaMatch target;
        if (arenaKey == null) {
            target = this.randomJoinableArena();
            if (target == null) {
                return I18n.tr(lang, this.matches.isEmpty()
                        ? "minefootball.join.error.noArena" : "minefootball.join.error.noJoinable");
            }
        } else {
            target = this.match(arenaKey);
            if (target == null) {
                return this.arenaNotFound(lang, arenaKey);
            }
        }
        ArenaMatch current = this.matchOf(player);
        if (current != null && current != target) {
            return I18n.tr(lang, "minefootball.join.error.otherArena",
                    current.getArena().getName(), current.teamOf(player));
        }
        if (team == null) {
            team = target.randomOpenTeam();
            if (team == null) {
                return I18n.tr(lang, "minefootball.join.error.full");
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
            return I18n.tr(player, "minefootball.leave.error.notInArenaTeam");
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
