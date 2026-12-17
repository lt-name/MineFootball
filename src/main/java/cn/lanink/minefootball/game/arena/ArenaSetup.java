package cn.lanink.minefootball.game.arena;
import cn.lanink.minefootball.game.GameManager;
import cn.lanink.minefootball.game.Team;
import cn.lanink.minefootball.game.ball.BallMode;
import cn.lanink.minefootball.game.match.ArenaMatch;
import cn.lanink.minefootball.lang.I18n;
import cn.lanink.minefootball.lang.Localizable;

import cn.lanink.minefootball.MineFootball;
import cn.lanink.minefootball.entity.GoalEntity;
import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.block.BlockID;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.block.BlockBreakEvent;
import cn.nukkit.event.block.BlockPlaceEvent;
import cn.nukkit.event.player.PlayerInteractEvent;
import cn.nukkit.item.Item;
import cn.nukkit.item.ItemID;
import cn.nukkit.lang.LangCode;
import cn.nukkit.level.Level;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.utils.Config;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 可视化球场设置会话：管理员在游戏内放置/破坏标记方块依次选择球场范围、双方球门和双方出生站位，
 * 完成后自动写入 config.yml。
 */
public final class ArenaSetup {
    private static final int NAV_PREV = 1;
    private static final int NAV_NEXT = 2;
    private static final int NAV_SAVE = 3;
    private static final int NAV_CANCEL = 4;
    private static final int NAV_WIDTH_DECREASE = 5;
    private static final int NAV_WIDTH_INCREASE = 6;
    private static final int NAV_HEIGHT_DECREASE = 7;
    private static final int NAV_HEIGHT_INCREASE = 8;
    private static final String NAV_TAG = "MineFootballSetup";
    private static final long NAV_COOLDOWN_MS = 250L;

    private static final int SLOT_PREV = 0;
    private static final int SLOT_WIDTH_DECREASE = 1;
    private static final int SLOT_WIDTH_INCREASE = 2;
    private static final int SLOT_HEIGHT_DECREASE = 3;
    private static final int SLOT_MARKER = 4;
    private static final int SLOT_HEIGHT_INCREASE = 5;
    private static final int SLOT_CANCEL = 7;
    private static final int SLOT_NEXT = 8;

    private static final double GOAL_SIZE_STEP = 1.0;
    private static final double MAX_GOAL_HEIGHT = 8.0;

    private enum Stage implements Localizable {
        BOUNDS("bounds", 4),
        RED_GOAL("red_goal", 1),
        BLUE_GOAL("blue_goal", 1),
        GOAL_SIZE("goal_size", 0),
        RED_SPAWNS("red_spawns", 14),
        BLUE_SPAWNS("blue_spawns", 11);

        private final String key;
        private final int markerMeta;

        Stage(String key, int markerMeta) {
            this.key = key;
            this.markerMeta = markerMeta;
        }

        boolean usesMarkers() {
            return this != GOAL_SIZE;
        }

        boolean isGoalStage() {
            return this == RED_GOAL || this == BLUE_GOAL;
        }

        /**
         * 球门对应的进攻方向：+1 为长轴正方向（红队进攻），-1 为长轴负方向（蓝队进攻）。
         */
        int goalSide() {
            return this == RED_GOAL ? 1 : this == BLUE_GOAL ? -1 : 0;
        }

        int minPoints() {
            if (this == GOAL_SIZE) {
                return 0;
            }
            return this == BOUNDS ? 2 : 1;
        }

        int maxPoints() {
            if (this == GOAL_SIZE) {
                return 0;
            }
            if (this == BOUNDS) {
                return 2;
            }
            return this.isGoalStage() ? 1 : ArenaMatch.MAX_TEAM_SIZE;
        }

        @Override
        public String displayName(LangCode lang) {
            return I18n.tr(lang, "minefootball.setup.stage." + this.key + ".title");
        }

        String markerLabel(LangCode lang) {
            return I18n.tr(lang, "minefootball.setup.stage." + this.key + ".marker");
        }

        String hint(LangCode lang, Bounds bounds) {
            return switch (this) {
                case BOUNDS -> I18n.tr(lang, "minefootball.setup.hint.bounds");
                case RED_GOAL -> I18n.tr(lang, "minefootball.setup.hint.red_goal",
                        goalSideHint(lang, bounds, 1));
                case BLUE_GOAL -> I18n.tr(lang, "minefootball.setup.hint.blue_goal",
                        goalSideHint(lang, bounds, -1));
                case GOAL_SIZE -> I18n.tr(lang, "minefootball.setup.hint.goal_size");
                case RED_SPAWNS -> I18n.tr(lang, "minefootball.setup.hint.red_spawns");
                case BLUE_SPAWNS -> I18n.tr(lang, "minefootball.setup.hint.blue_spawns");
            };
        }
    }

    private record Point(int x, int y, int z) {
    }

    private record Bounds(int minX, int maxX, int minZ, int maxZ, int y) {
        private Bounds(Point a, Point b) {
            this(Math.min(a.x(), b.x()), Math.max(a.x(), b.x()),
                    Math.min(a.z(), b.z()), Math.max(a.z(), b.z()), a.y());
        }

        int spanX() {
            return this.maxX - this.minX + 1;
        }

        int spanZ() {
            return this.maxZ - this.minZ + 1;
        }

        int longSide() {
            return Math.max(this.spanX(), this.spanZ());
        }

        int shortSide() {
            return Math.min(this.spanX(), this.spanZ());
        }

        boolean axisX() {
            return this.spanX() >= this.spanZ();
        }

        double centerX() {
            return (this.minX + this.maxX + 1) / 2.0;
        }

        double centerZ() {
            return (this.minZ + this.maxZ + 1) / 2.0;
        }

        double halfLength() {
            return this.longSide() / 2.0;
        }

        double halfWidth() {
            return this.shortSide() / 2.0;
        }

        double along(double x, double z) {
            return this.axisX() ? x - this.centerX() : z - this.centerZ();
        }

        double across(double x, double z) {
            return this.axisX() ? z - this.centerZ() : x - this.centerX();
        }
    }

    private final GameManager game;
    private final MineFootball plugin;
    private final Player player;
    private final String arenaId;
    private final Level level;
    private final ArenaMatch existingMatch;
    private final BallMode mode;
    private final Map<Integer, Item> playerInventory;
    private final Map<Integer, Item> uiInventory;
    private final Map<Integer, Item> cursorInventory;
    private final Item offHandItem;
    private final int beforeGameMode;
    private final int beforeHeldItemIndex;

    private final Map<Point, Stage> markers = new LinkedHashMap<>();
    private final Map<Stage, List<Point>> stagePoints = new EnumMap<>(Stage.class);
    private final Map<Stage, List<Point>> initialStagePoints = new EnumMap<>(Stage.class);
    private final Map<Point, Block> replacedBlocks = new LinkedHashMap<>();
    private final List<GoalEntity> previewGoals = new ArrayList<>();

    private Stage stage = Stage.BOUNDS;
    private double goalWidth;
    private double goalHeight;
    private boolean finished;
    private long lastNavMillis;
    private int hudTicks;

    public ArenaSetup(GameManager game, MineFootball plugin, Player player, String arenaId, ArenaMatch existingMatch) {
        this.game = game;
        this.plugin = plugin;
        this.player = player;
        this.arenaId = arenaId;
        this.level = player.getLevel();
        this.existingMatch = existingMatch;
        Arena existingArena = existingMatch == null ? null : existingMatch.getArena();
        Config config = plugin.getConfig();
        String base = "arenas." + arenaId;
        BallMode configuredMode = existingArena != null ? existingArena.getMode()
                : BallMode.parse(config.getString(base + ".mode", BallMode.KICK.getConfigName()));
        this.mode = configuredMode == null ? BallMode.KICK : configuredMode;
        this.goalWidth = Math.max(Arena.minGoalWidth(this.mode),
                config.getDouble(base + ".goal-width", Arena.DEFAULT_GOAL_WIDTH));
        this.goalHeight = Math.max(Arena.minGoalHeight(this.mode),
                config.getDouble(base + ".goal-height", Arena.DEFAULT_GOAL_HEIGHT));
        this.playerInventory = new LinkedHashMap<>(player.getInventory().getContents());
        this.uiInventory = new LinkedHashMap<>(player.getUIInventory().getContents());
        this.cursorInventory = new LinkedHashMap<>(player.getCursorInventory().getContents());
        this.offHandItem = player.getOffhandInventory().getItem(0);
        this.beforeGameMode = player.getGamemode();
        this.beforeHeldItemIndex = player.getInventory().getHeldItemIndex();
        for (Stage value : Stage.values()) {
            this.stagePoints.put(value, new ArrayList<>());
        }
        if (existingArena != null) {
            existingMatch.hideGoalsFrom(player);
            this.restoreExistingArena(existingArena);
            this.refreshGoalPreview();
        }
        for (Stage value : Stage.values()) {
            this.initialStagePoints.put(value, new ArrayList<>(this.stagePoints.get(value)));
        }

        player.getInventory().clearAll();
        player.getUIInventory().clearAll();
        player.getCursorInventory().clearAll();
        player.setGamemode(Player.CREATIVE);
        this.updateHotbar();
        player.getInventory().setHeldItemIndex(SLOT_MARKER);
        this.updateHud();

        LangCode lang = I18n.lang(player);
        player.sendMessage(I18n.tr(lang, existingArena == null
                ? "minefootball.setup.title.create" : "minefootball.setup.title.edit",
                existingArena == null ? this.arenaId : existingArena.getName()));
        player.sendMessage(I18n.tr(lang, "minefootball.setup.intro.markers"));
        player.sendMessage(I18n.tr(lang, "minefootball.setup.intro.controls"));
        player.sendMessage(I18n.tr(lang, "minefootball.setup.intro.cleanup"));
        if (existingArena != null) {
            player.sendMessage(I18n.tr(lang, "minefootball.setup.intro.loaded"));
        }
        this.announceStage();
    }

    private void restoreExistingArena(Arena arena) {
        Vector3 center = arena.ballSpawnPoint();
        int y = center.getFloorY();
        int length = (int) Math.round(arena.getHalfLength() * 2.0);
        int width = (int) Math.round(arena.getHalfWidth() * 2.0);
        int minX = (int) Math.round(center.x - (arena.isAxisX() ? arena.getHalfLength() : arena.getHalfWidth()));
        int minZ = (int) Math.round(center.z - (arena.isAxisX() ? arena.getHalfWidth() : arena.getHalfLength()));
        this.restoreMarker(Stage.BOUNDS, new Point(minX, y, minZ));
        this.restoreMarker(Stage.BOUNDS, new Point(
                minX + (arena.isAxisX() ? length : width) - 1,
                y,
                minZ + (arena.isAxisX() ? width : length) - 1));

        Bounds bounds = this.currentBounds();
        if (bounds == null) {
            return;
        }
        double restoredGoalWidth = this.effectiveGoalWidth(bounds);
        for (Stage goalStage : List.of(Stage.RED_GOAL, Stage.BLUE_GOAL)) {
            int side = goalStage.goalSide();
            Point point = toPoint(arena.goalPosition(side));
            if (this.validatePointInBounds(goalStage, point, bounds, restoredGoalWidth) != null) {
                point = defaultGoalPoint(bounds, side);
            }
            this.restoreMarker(goalStage, point);
        }
        this.restoreSpawns(Stage.RED_SPAWNS, Team.RED, arena);
        this.restoreSpawns(Stage.BLUE_SPAWNS, Team.BLUE, arena);
    }

    private void restoreSpawns(Stage stage, Team team, Arena arena) {
        List<Vector3> spawns = arena.spawns(team);
        if (spawns.isEmpty()) {
            for (int i = 0; i < ArenaMatch.MAX_TEAM_SIZE; i++) {
                this.restoreMarker(stage, toPoint(arena.kickoffPosition(team, i, ArenaMatch.MAX_TEAM_SIZE)));
            }
            return;
        }
        for (Vector3 spawn : spawns) {
            this.restoreMarker(stage, toPoint(spawn));
        }
    }

    private void restoreMarker(Stage stage, Point point) {
        if (this.markers.containsKey(point)) {
            return;
        }
        this.stagePoints.get(stage).add(point);
        this.markers.put(point, stage);
        this.replacedBlocks.put(point, this.level.getBlock(point.x(), point.y(), point.z()));
        this.level.setBlock(new Vector3(point.x(), point.y(), point.z()),
                Block.get(BlockID.CONCRETE, stage.markerMeta));
    }

    private static Point toPoint(Vector3 vector) {
        return new Point(vector.getFloorX(), vector.getFloorY(), vector.getFloorZ());
    }

    private static Point defaultGoalPoint(Bounds bounds, int side) {
        int x = bounds.axisX() ? (side > 0 ? bounds.maxX() : bounds.minX())
                : (bounds.minX() + bounds.maxX()) / 2;
        int z = bounds.axisX() ? (bounds.minZ() + bounds.maxZ()) / 2
                : (side > 0 ? bounds.maxZ() : bounds.minZ());
        return new Point(x, bounds.y(), z);
    }

    public boolean isOwner(Player player) {
        return this.player.getUniqueId().equals(player.getUniqueId());
    }

    public String ownerName() {
        return this.player.getName();
    }

    public void tick() {
        if (this.finished) {
            return;
        }
        if (!this.player.isOnline() || this.player.getLevel() != this.level) {
            this.cancel("minefootball.setup.cancelled.leftWorld");
            return;
        }
        if (++this.hudTicks >= 10) {
            this.hudTicks = 0;
            this.updateHud();
        }
    }

    public void handleInteract(PlayerInteractEvent event) {
        if (this.finished) {
            return;
        }
        if (event.getAction() != PlayerInteractEvent.Action.RIGHT_CLICK_AIR
                && event.getAction() != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Item item = event.getItem();
        if (item == null || !item.hasCompoundTag()) {
            return;
        }
        CompoundTag tag = item.getNamedTag();
        if (tag == null) {
            return;
        }
        int action = tag.getInt(NAV_TAG);
        if (action == 0) {
            return;
        }
        event.setCancelled(true);

        long now = System.currentTimeMillis();
        if (now - this.lastNavMillis < NAV_COOLDOWN_MS) {
            return;
        }
        this.lastNavMillis = now;
        switch (action) {
            case NAV_PREV -> this.previousStage();
            case NAV_NEXT -> this.nextStage();
            case NAV_SAVE -> this.saveAndFinish();
            case NAV_CANCEL -> this.cancel("minefootball.setup.cancelled");
            case NAV_WIDTH_DECREASE -> this.adjustGoalSize(true, -GOAL_SIZE_STEP);
            case NAV_WIDTH_INCREASE -> this.adjustGoalSize(true, GOAL_SIZE_STEP);
            case NAV_HEIGHT_DECREASE -> this.adjustGoalSize(false, -GOAL_SIZE_STEP);
            case NAV_HEIGHT_INCREASE -> this.adjustGoalSize(false, GOAL_SIZE_STEP);
            default -> {
            }
        }
    }

    public void handlePlace(BlockPlaceEvent event) {
        if (this.finished) {
            return;
        }
        if (!this.stage.usesMarkers()) {
            event.setCancelled(true);
            this.player.sendMessage(this.tr("minefootball.setup.error.useSizeItems"));
            return;
        }
        Block block = event.getBlock();
        if (block.getId() != BlockID.CONCRETE || block.getDamage() != this.stage.markerMeta) {
            event.setCancelled(true);
            this.player.sendMessage(this.tr("minefootball.setup.error.useMarker",
                    this.stage.markerLabel(this.lang())));
            return;
        }
        Point point = new Point(block.getFloorX(), block.getFloorY(), block.getFloorZ());
        String error = this.validatePointForAdd(this.stage, point);
        if (error != null) {
            event.setCancelled(true);
            this.player.sendMessage(error);
            return;
        }
        this.markers.put(point, this.stage);
        this.stagePoints.get(this.stage).add(point);
        Block replaced = event.getBlockReplace();
        this.replacedBlocks.put(point, replaced != null ? replaced
                : this.level.getBlock(point.x(), point.y(), point.z()));
        this.player.sendMessage(this.tr("minefootball.setup.recorded",
                this.stage, this.stagePoints.get(this.stage).size(), this.stage.maxPoints()));
        if (this.stage == Stage.BOUNDS || this.stage.isGoalStage()) {
            this.refreshGoalPreview();
        }
        this.updateHotbar();
        this.updateHud();
    }

    public void handleBreak(BlockBreakEvent event) {
        if (this.finished) {
            return;
        }
        Block block = event.getBlock();
        Point point = new Point(block.getFloorX(), block.getFloorY(), block.getFloorZ());
        Stage markerStage = this.markers.remove(point);
        if (markerStage == null) {
            event.setCancelled(true);
            this.player.sendMessage(this.tr("minefootball.setup.error.breakOther"));
            return;
        }
        Block replacedBlock = this.replacedBlocks.remove(point);
        if (replacedBlock != null) {
            event.setCancelled(true);
            this.level.setBlock(new Vector3(point.x(), point.y(), point.z()), replacedBlock);
        } else {
            event.setDrops(new Item[0]);
            event.setDropExp(0);
        }
        this.stagePoints.get(markerStage).remove(point);
        this.player.sendMessage(this.tr("minefootball.setup.removed",
                markerStage, this.stagePoints.get(markerStage).size()));
        if (markerStage == Stage.BOUNDS || markerStage.isGoalStage()) {
            this.refreshGoalPreview();
        }
        if (this.stage.ordinal() > markerStage.ordinal()) {
            this.stage = markerStage;
            this.updateHotbar();
            this.updateHud();
            this.announceStage();
        } else {
            this.updateHotbar();
            this.updateHud();
        }
    }

    public void cancel(String messageKey) {
        if (this.finished) {
            return;
        }
        this.finished = true;
        try {
            this.closePreviewGoals();
            if (this.existingMatch != null && this.player.isOnline()) {
                this.existingMatch.showGoalsTo(this.player);
            }
        } finally {
            try {
                this.cleanupMarkers();
                if (!this.player.isClosed()) {
                    this.restorePlayer();
                }
            } finally {
                this.game.clearSetup();
            }
        }
        if (messageKey != null && this.player.isOnline()) {
            this.player.sendMessage(this.tr(messageKey));
        }
    }

    private void previousStage() {
        if (this.stage.ordinal() == 0) {
            this.player.sendMessage(this.tr("minefootball.setup.error.alreadyFirst"));
            return;
        }
        this.stage = Stage.values()[this.stage.ordinal() - 1];
        this.updateHotbar();
        this.updateHud();
        this.announceStage();
    }

    private void nextStage() {
        String error = validateSelection(this.stage, this.stagePoints.get(this.stage), true);
        if (error != null) {
            this.player.sendMessage(error);
            return;
        }
        int next = this.stage.ordinal() + 1;
        if (next >= Stage.values().length) {
            this.saveAndFinish();
            return;
        }
        this.stage = Stage.values()[next];
        this.updateHotbar();
        this.updateHud();
        this.announceStage();
    }

    private void saveAndFinish() {
        for (Stage value : Stage.values()) {
            String error = validateSelection(value, this.stagePoints.get(value), true);
            if (error != null) {
                this.player.sendMessage(error);
                return;
            }
        }
        Bounds bounds = this.currentBounds();
        if (bounds == null) {
            this.player.sendMessage(this.tr("minefootball.setup.error.boundsInvalid"));
            return;
        }
        Config config = this.plugin.getConfig();
        String base = "arenas." + this.arenaId;
        if (!config.exists(base + ".name")) {
            config.set(base + ".name", this.arenaId);
        }
        config.set(base + ".world", this.level.getName());
        if (!this.initialStagePoints.get(Stage.BOUNDS).equals(this.stagePoints.get(Stage.BOUNDS))) {
            config.set(base + ".center.x", bounds.centerX());
            config.set(base + ".center.y", (double) bounds.y());
            config.set(base + ".center.z", bounds.centerZ());
            config.set(base + ".axis", bounds.axisX() ? "x" : "z");
            config.set(base + ".length", (double) bounds.longSide());
            config.set(base + ".width", (double) bounds.shortSide());
        }
        config.set(base + ".goal-width", this.effectiveGoalWidth(bounds));
        config.set(base + ".goal-height", this.effectiveGoalHeight());
        if (!this.initialStagePoints.get(Stage.RED_GOAL).equals(this.stagePoints.get(Stage.RED_GOAL))
                || !this.initialStagePoints.get(Stage.BLUE_GOAL).equals(this.stagePoints.get(Stage.BLUE_GOAL))) {
            config.set(base + ".goals", toConfigPoints(this.goalPoints()));
        }
        if (!this.initialStagePoints.get(Stage.RED_SPAWNS).equals(this.stagePoints.get(Stage.RED_SPAWNS))) {
            config.set(base + ".spawns.red", toConfigPoints(this.stagePoints.get(Stage.RED_SPAWNS)));
        }
        if (!this.initialStagePoints.get(Stage.BLUE_SPAWNS).equals(this.stagePoints.get(Stage.BLUE_SPAWNS))) {
            config.set(base + ".spawns.blue", toConfigPoints(this.stagePoints.get(Stage.BLUE_SPAWNS)));
        }
        this.plugin.saveConfig();

        this.finished = true;
        try {
            this.closePreviewGoals();
            this.cleanupMarkers();
            if (!this.player.isClosed()) {
                this.restorePlayer();
            }
        } finally {
            this.game.clearSetup();
        }
        this.game.loadConfig();
        this.player.sendMessage(this.tr("minefootball.setup.saved", this.arenaId, this.level.getName(),
                bounds.axisX() ? "X" : "Z", bounds.longSide(), bounds.shortSide()));
    }

    private void updateHotbar() {
        if (this.stage.ordinal() > 0) {
            this.player.getInventory().setItem(SLOT_PREV,
                    this.navItem(ItemID.BOOK, this.tr("minefootball.setup.item.prev"), NAV_PREV));
        } else {
            this.player.getInventory().setItem(SLOT_PREV, Item.get(0));
        }

        this.clearSizeItems();
        if (this.stage.usesMarkers()) {
            Item marker = Item.get(BlockID.CONCRETE, this.stage.markerMeta, 64);
            marker.setCustomName(this.tr("minefootball.setup.item.marker",
                    this.stage.markerLabel(this.lang())));
            this.player.getInventory().setItem(SLOT_MARKER, marker);
        } else {
            this.player.getInventory().setItem(SLOT_MARKER, Item.get(0));
            this.updateSizeItems();
        }

        this.player.getInventory().setItem(SLOT_CANCEL,
                this.navItem(ItemID.STICK, this.tr("minefootball.setup.item.cancel"), NAV_CANCEL));

        if (this.canAdvance()) {
            boolean last = this.stage == Stage.BLUE_SPAWNS;
            Item next = this.navItem(ItemID.EMERALD,
                    this.tr(last ? "minefootball.setup.item.save" : "minefootball.setup.item.next"),
                    last ? NAV_SAVE : NAV_NEXT);
            this.player.getInventory().setItem(SLOT_NEXT, next);
        } else {
            this.player.getInventory().setItem(SLOT_NEXT, Item.get(0));
        }
    }

    private void clearSizeItems() {
        this.player.getInventory().setItem(SLOT_WIDTH_DECREASE, Item.get(0));
        this.player.getInventory().setItem(SLOT_WIDTH_INCREASE, Item.get(0));
        this.player.getInventory().setItem(SLOT_HEIGHT_DECREASE, Item.get(0));
        this.player.getInventory().setItem(SLOT_HEIGHT_INCREASE, Item.get(0));
    }

    private void updateSizeItems() {
        Bounds bounds = this.currentBounds();
        double width = bounds == null ? this.goalWidth : this.effectiveGoalWidth(bounds);
        double height = this.effectiveGoalHeight();
        this.player.getInventory().setItem(SLOT_WIDTH_DECREASE,
                this.navItem(Item.get(BlockID.WOOL, 14, 1),
                        this.tr("minefootball.setup.item.widthDec", formatNumber(width)), NAV_WIDTH_DECREASE));
        this.player.getInventory().setItem(SLOT_WIDTH_INCREASE,
                this.navItem(Item.get(BlockID.WOOL, 5, 1),
                        this.tr("minefootball.setup.item.widthInc", formatNumber(width)), NAV_WIDTH_INCREASE));
        this.player.getInventory().setItem(SLOT_HEIGHT_DECREASE,
                this.navItem(Item.get(BlockID.WOOL, 1, 1),
                        this.tr("minefootball.setup.item.heightDec", formatNumber(height)), NAV_HEIGHT_DECREASE));
        this.player.getInventory().setItem(SLOT_HEIGHT_INCREASE,
                this.navItem(Item.get(BlockID.WOOL, 3, 1),
                        this.tr("minefootball.setup.item.heightInc", formatNumber(height)), NAV_HEIGHT_INCREASE));
    }

    private Item navItem(int id, String name, int action) {
        return this.navItem(Item.get(id), name, action);
    }

    private Item navItem(Item item, String name, int action) {
        // 先写入导航标签，再设置自定义名称，否则 setNamedTag 会覆盖 display.Name 导致名称不生效。
        item.setNamedTag(new CompoundTag().putInt(NAV_TAG, action));
        item.setCustomName(name);
        return item;
    }

    private void updateHud() {
        if (!this.player.isOnline()) {
            return;
        }
        if (this.stage == Stage.GOAL_SIZE) {
            Bounds bounds = this.currentBounds();
            double width = bounds == null ? this.goalWidth : this.effectiveGoalWidth(bounds);
            this.player.sendActionBar(this.tr("minefootball.setup.hud.goalSize",
                    this.stage.ordinal() + 1, Stage.values().length, this.stage,
                    formatNumber(width), formatNumber(this.effectiveGoalHeight())));
            return;
        }
        StringBuilder builder = new StringBuilder(this.tr("minefootball.setup.hud.markers",
                this.stage.ordinal() + 1, Stage.values().length, this.stage,
                this.stagePoints.get(this.stage).size(), this.stage.maxPoints()));
        if (this.stage.minPoints() != this.stage.maxPoints()) {
            builder.append(this.tr("minefootball.setup.hud.atLeast", this.stage.minPoints()));
        }
        if (this.canAdvance()) {
            builder.append(this.tr(this.stage == Stage.BLUE_SPAWNS
                    ? "minefootball.setup.hud.save" : "minefootball.setup.hud.next"));
        }
        this.player.sendActionBar(builder.toString());
    }

    private void announceStage() {
        LangCode lang = this.lang();
        this.player.sendMessage(this.tr("minefootball.setup.announce.header",
                this.stage.ordinal() + 1, Stage.values().length, this.stage));
        this.player.sendMessage(this.stage.hint(lang, this.currentBounds()));
        if (this.stage == Stage.GOAL_SIZE) {
            Bounds bounds = this.currentBounds();
            double width = bounds == null ? this.goalWidth : this.effectiveGoalWidth(bounds);
            this.player.sendMessage(this.tr("minefootball.setup.announce.goalSize",
                    formatNumber(width), formatNumber(this.effectiveGoalHeight())));
        }
        List<Point> existing = this.stagePoints.get(this.stage);
        if (!existing.isEmpty()) {
            String error = validateSelection(this.stage, existing, true);
            if (error != null) {
                this.player.sendMessage(error);
            }
        }
    }

    private boolean canAdvance() {
        return validateSelection(this.stage, this.stagePoints.get(this.stage), true) == null;
    }

    private String validatePointForAdd(Stage targetStage, Point point) {
        List<Point> candidate = new ArrayList<>(this.stagePoints.get(targetStage));
        candidate.add(point);
        return validateSelection(targetStage, candidate, false);
    }

    private String validateSelection(Stage targetStage, List<Point> points, boolean requireComplete) {
        String countError = validateCount(targetStage, points.size(), requireComplete);
        if (countError != null) {
            return countError;
        }
        if (points.isEmpty()) {
            return null;
        }
        if (targetStage == Stage.BOUNDS) {
            return validateBounds(points);
        }
        Bounds bounds = this.currentBounds();
        if (bounds == null) {
            return this.tr("minefootball.setup.error.boundsStep");
        }
        return validatePointsInBounds(targetStage, points, bounds);
    }

    private String validateCount(Stage targetStage, int count, boolean requireComplete) {
        if (count > targetStage.maxPoints()) {
            return this.tr("minefootball.setup.error.tooManyMarkers", targetStage, targetStage.maxPoints());
        }
        if (!requireComplete) {
            return null;
        }
        if (targetStage.minPoints() == targetStage.maxPoints()) {
            if (count != targetStage.minPoints()) {
                return this.tr("minefootball.setup.error.needExactMarkers",
                        targetStage, targetStage.minPoints(), count);
            }
        } else if (count < targetStage.minPoints()) {
            return this.tr("minefootball.setup.error.needMinMarkers",
                    targetStage, targetStage.minPoints(), count);
        }
        return null;
    }

    private String validatePointsInBounds(Stage targetStage, List<Point> points, Bounds bounds) {
        double goalWidth = this.effectiveGoalWidth(bounds);
        for (Point point : points) {
            String error = validatePointInBounds(targetStage, point, bounds, goalWidth);
            if (error != null) {
                return error;
            }
        }
        return null;
    }

    private String validateBounds(List<Point> points) {
        if (points.size() != 2) {
            return null;
        }
        Point a = points.get(0);
        Point b = points.get(1);
        if (a.y() != b.y()) {
            return this.tr("minefootball.setup.error.cornerHeight", a.y(), b.y());
        }
        Bounds bounds = new Bounds(a, b);
        if (bounds.longSide() < Arena.MIN_LENGTH || bounds.shortSide() < Arena.MIN_WIDTH) {
            return this.tr("minefootball.setup.error.tooSmall",
                    (int) Arena.MIN_LENGTH, (int) Arena.MIN_WIDTH, bounds.longSide(), bounds.shortSide());
        }
        return null;
    }

    private String validatePointInBounds(Stage targetStage, Point point, Bounds bounds, double goalWidth) {
        LangCode lang = this.lang();
        if (point.y() != bounds.y()) {
            return this.tr("minefootball.setup.error.markerHeight",
                    targetStage.markerLabel(lang), bounds.y());
        }
        double x = point.x() + 0.5;
        double z = point.z() + 0.5;
        double along = bounds.along(x, z);
        double across = bounds.across(x, z);
        if (Math.abs(along) > bounds.halfLength() - 0.5 + 1e-6
                || Math.abs(across) > bounds.halfWidth() - 0.5 + 1e-6) {
            return this.tr("minefootball.setup.error.markerOutside", targetStage.markerLabel(lang));
        }
        if (!targetStage.isGoalStage()) {
            return null;
        }
        if (Math.abs(along) < 1e-6) {
            return this.tr("minefootball.setup.error.goalOnCenterLine", targetStage);
        }
        int side = targetStage.goalSide();
        if ((along > 0) != (side > 0)) {
            return this.tr("minefootball.setup.error.goalWrongSide",
                    targetStage, goalSideHint(lang, bounds, side));
        }
        if (Math.abs(across) + goalWidth / 2.0 > bounds.halfWidth() + 1e-6) {
            return this.tr("minefootball.setup.error.goalNearSideline", formatNumber(goalWidth));
        }
        return null;
    }

    private Bounds currentBounds() {
        List<Point> corners = this.stagePoints.get(Stage.BOUNDS);
        if (corners.size() != 2) {
            return null;
        }
        Point a = corners.get(0);
        Point b = corners.get(1);
        if (a.y() != b.y()) {
            return null;
        }
        Bounds bounds = new Bounds(a, b);
        if (bounds.longSide() < Arena.MIN_LENGTH || bounds.shortSide() < Arena.MIN_WIDTH) {
            return null;
        }
        return bounds;
    }

    private void adjustGoalSize(boolean width, double delta) {
        if (this.stage != Stage.GOAL_SIZE) {
            return;
        }
        Bounds bounds = this.currentBounds();
        if (bounds == null) {
            this.player.sendMessage(this.tr("minefootball.setup.error.boundsStep"));
            return;
        }
        if (width) {
            double current = this.effectiveGoalWidth(bounds);
            double next = Math.max(Arena.minGoalWidth(this.mode),
                    Math.min(this.maxGoalWidth(bounds), current + delta));
            if (Math.abs(next - current) < 1e-9) {
                this.player.sendMessage(this.tr(delta < 0
                        ? "minefootball.setup.error.widthMin" : "minefootball.setup.error.widthMax"));
                return;
            }
            this.goalWidth = next;
        } else {
            double current = this.effectiveGoalHeight();
            double next = Math.max(Arena.minGoalHeight(this.mode),
                    Math.min(MAX_GOAL_HEIGHT, current + delta));
            if (Math.abs(next - current) < 1e-9) {
                this.player.sendMessage(this.tr(delta < 0
                        ? "minefootball.setup.error.heightMin" : "minefootball.setup.error.heightMax"));
                return;
            }
            this.goalHeight = next;
        }
        this.refreshGoalPreview();
        this.updateHotbar();
        this.updateHud();
        this.player.sendMessage(this.tr("minefootball.setup.goalSize.adjusted",
                formatNumber(this.effectiveGoalWidth(bounds)), formatNumber(this.effectiveGoalHeight())));
    }

    private double maxGoalWidth(Bounds bounds) {
        double max = bounds.shortSide();
        for (Point point : this.goalPoints()) {
            double across = Math.abs(bounds.across(point.x() + 0.5, point.z() + 0.5));
            max = Math.min(max, 2.0 * (bounds.halfWidth() - across));
        }
        return Math.max(Arena.minGoalWidth(this.mode), max);
    }

    private void refreshGoalPreview() {
        this.closePreviewGoals();
        Bounds bounds = this.currentBounds();
        if (bounds == null) {
            return;
        }
        double width = this.effectiveGoalWidth(bounds);
        double height = this.effectiveGoalHeight();
        for (Stage goalStage : List.of(Stage.RED_GOAL, Stage.BLUE_GOAL)) {
            int side = goalStage.goalSide();
            for (Point point : this.stagePoints.get(goalStage)) {
                double x = point.x() + 0.5;
                double z = point.z() + 0.5;
                if (Math.abs(bounds.along(x, z)) < 1e-6) {
                    continue;
                }
                Vector3 pos = new Vector3(x, point.y(), z);
                FullChunk chunk = this.level.getChunk(pos.getChunkX(), pos.getChunkZ(), true);
                if (chunk == null || chunk.getProvider() == null) {
                    continue;
                }
                Entity entity = Entity.createEntity(GoalEntity.DEF.getIdentifier(), chunk, Entity.getDefaultNBT(pos));
                if (!(entity instanceof GoalEntity goal)) {
                    continue;
                }
                goal.setGoalSize((float) width, (float) height);
                // 设置步骤按进攻方命名，预览也使用进攻方颜色；常驻球门仍按防守方着色。
                goal.setTeam(goalStage == Stage.RED_GOAL ? Team.RED : Team.BLUE);
                goal.setRotation(Arena.goalYawFor(bounds.axisX(), side), 0);
                goal.spawnTo(this.player);
                this.previewGoals.add(goal);
            }
        }
    }

    private List<Point> goalPoints() {
        List<Point> points = new ArrayList<>(2);
        points.addAll(this.stagePoints.get(Stage.RED_GOAL));
        points.addAll(this.stagePoints.get(Stage.BLUE_GOAL));
        return points;
    }

    private void closePreviewGoals() {
        for (GoalEntity goal : this.previewGoals) {
            if (!goal.closed) {
                goal.close();
            }
        }
        this.previewGoals.clear();
    }

    private double effectiveGoalWidth(Bounds bounds) {
        return Math.min(bounds.shortSide(), Math.max(Arena.minGoalWidth(this.mode), this.goalWidth));
    }

    private double effectiveGoalHeight() {
        return Math.min(MAX_GOAL_HEIGHT, Math.max(Arena.minGoalHeight(this.mode), this.goalHeight));
    }

    private void cleanupMarkers() {
        for (Map.Entry<Point, Stage> entry : this.markers.entrySet()) {
            Point point = entry.getKey();
            Block current = this.level.getBlock(point.x(), point.y(), point.z());
            if (current.getId() == BlockID.CONCRETE && current.getDamage() == entry.getValue().markerMeta) {
                Block original = this.replacedBlocks.get(point);
                this.level.setBlock(new Vector3(point.x(), point.y(), point.z()),
                        original == null ? Block.get(BlockID.AIR) : original);
            }
        }
        this.markers.clear();
        this.replacedBlocks.clear();
        for (List<Point> points : this.stagePoints.values()) {
            points.clear();
        }
    }

    private void restorePlayer() {
        this.player.setGamemode(this.beforeGameMode);
        this.player.getInventory().clearAll();
        this.player.getUIInventory().clearAll();
        this.player.getCursorInventory().clearAll();
        this.player.getInventory().setContents(this.playerInventory);
        this.player.getOffhandInventory().setItem(0, this.offHandItem);
        this.player.getUIInventory().setContents(this.uiInventory);
        this.player.getCursorInventory().setContents(this.cursorInventory);
        this.player.getInventory().setHeldItemIndex(this.beforeHeldItemIndex);
    }

    private static List<Map<String, Object>> toConfigPoints(List<Point> points) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Point point : points) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("x", point.x() + 0.5);
            entry.put("y", (double) point.y());
            entry.put("z", point.z() + 0.5);
            result.add(entry);
        }
        return result;
    }

    private LangCode lang() {
        return I18n.lang(this.player);
    }

    private String tr(String key, Object... args) {
        return I18n.tr(this.player, key, args);
    }

    private static String formatNumber(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }

    private static String goalSideHint(LangCode lang, Bounds bounds, int side) {
        String direction = I18n.tr(lang, side > 0
                ? "minefootball.setup.goalSide.positive" : "minefootball.setup.goalSide.negative");
        if (bounds == null) {
            return I18n.tr(lang, "minefootball.setup.goalSide.axis", direction);
        }
        String axis = bounds.axisX() ? "X" : "Z";
        String coordinate = I18n.tr(lang, side > 0
                ? "minefootball.setup.goalSide.larger" : "minefootball.setup.goalSide.smaller");
        return I18n.tr(lang, "minefootball.setup.goalSide.axis.coord", direction, axis, coordinate);
    }
}
