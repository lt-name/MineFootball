package cn.lanink.minefootball.game.match;
import cn.lanink.minefootball.game.Team;
import cn.lanink.minefootball.game.arena.Arena;
import cn.lanink.minefootball.game.ball.BallMode;
import cn.lanink.minefootball.game.ball.BallPhysics;
import cn.lanink.minefootball.lang.I18n;
import cn.lanink.minefootball.lang.Text;

import cn.lanink.minefootball.MineFootball;
import cn.lanink.minefootball.ai.AiSnapshot;
import cn.lanink.minefootball.ai.BotAI;
import cn.lanink.minefootball.ai.BotDifficulty;
import cn.lanink.minefootball.ai.TeamAI;
import cn.lanink.minefootball.entity.FootballEntity;
import cn.lanink.minefootball.entity.GoalEntity;
import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.inventory.PlayerInventory;
import cn.nukkit.item.Item;
import cn.nukkit.level.ChunkLoader;
import cn.nukkit.level.Level;
import cn.nukkit.level.Location;
import cn.nukkit.lang.LangCode;
import cn.nukkit.level.Position;
import cn.nukkit.level.Sound;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 单个球场的比赛运行时状态：队伍成员、比分、倒计时以及场上的足球与球门实体。
 */
public final class ArenaMatch {
    public static final int MAX_TEAM_SIZE = 5;
    private static final int EXIT_ITEM_SLOT = 8;
    private static final String EXIT_ITEM_TAG = "MineFootballExitItem";

    private final MineFootball plugin;
    private final Map<UUID, MatchParticipant> members = new LinkedHashMap<>();
    private final Map<Team, Integer> scores = new EnumMap<>(Team.class);
    private final TeamAI redTeamAI = new TeamAI(Team.RED);
    private final TeamAI blueTeamAI = new TeamAI(Team.BLUE);
    private final MatchSkills skills = new MatchSkills(this);

    private Arena arena;
    private MatchRules rules;

    private boolean running;
    private boolean botOnly;
    private int ticksLeft;
    private int goalPauseTicks;
    private int actionBarTick;
    private int waitingTick;
    private int startCountdownTicks;
    private boolean autoStartBlocked;
    private int botSequence;
    private Level arenaLevel;
    private ArenaChunkKeeper arenaChunkKeeper;
    private final List<long[]> keptChunks = new ArrayList<>();
    private FootballEntity ball;
    private final List<GoalEntity> goals = new ArrayList<>();
    private int displayGoalCheckTicks;

    public ArenaMatch(MineFootball plugin, Arena arena, MatchRules rules) {
        this.plugin = plugin;
        this.arena = arena;
        this.rules = rules;
        this.scores.put(Team.RED, 0);
        this.scores.put(Team.BLUE, 0);
    }

    public void reconfigure(Arena arena, MatchRules rules) {
        if (this.running) {
            return;
        }
        this.arena = arena;
        this.rules = rules;
        this.autoStartBlocked = false;
        this.startCountdownTicks = 0;
        this.waitingTick = 0;
        this.resetTeamAis();
        this.despawnBots();
        this.spawnPreviewBots();
    }

    public Arena getArena() {
        return this.arena;
    }

    /**
     * 按当前球场配置重建常驻显示的球门实体（仅在非比赛状态下调用）。
     */
    public void syncDisplayGoals() {
        if (this.running) {
            return;
        }
        this.closeGoals();
        this.spawnGoalPair(true);
    }

    public void hideGoalsFrom(Player player) {
        for (GoalEntity goal : this.goals) {
            if (!goal.closed) {
                goal.despawnFrom(player);
            }
        }
    }

    public void showGoalsTo(Player player) {
        for (GoalEntity goal : this.goals) {
            if (!goal.closed) {
                goal.spawnTo(player);
            }
        }
    }

    public String join(Player player, Team team) {
        LangCode lang = I18n.lang(player);
        UUID id = player.getUniqueId();
        MatchParticipant existing = this.members.get(id);
        if (existing != null) {
            if (existing.getTeam() == team) {
                return I18n.tr(lang, "minefootball.match.join.alreadyInTeam", team);
            }
            return I18n.tr(lang, "minefootball.match.join.otherTeam", existing.getTeam());
        }
        if (this.running) {
            return I18n.tr(lang, "minefootball.match.join.error.running");
        }
        if (this.isTeamFull(team)) {
            return I18n.tr(lang, "minefootball.match.join.error.teamFull", team, MAX_TEAM_SIZE, MAX_TEAM_SIZE);
        }
        Level level = this.plugin.getServer().getLevelByName(this.arena.getWorldName());
        if (level == null) {
            return I18n.tr(lang, "minefootball.match.error.worldMissing", this.arena.getWorldName());
        }
        if (!this.plugin.getPlayerStates().save(player)) {
            return I18n.tr(lang, "minefootball.match.join.error.saveFailed");
        }
        player.getInventory().clearAll();
        player.getUIInventory().clearAll();
        player.getCursorInventory().clearAll();
        TeamArmor.equip(player, team);
        this.giveExitItem(player);
        player.setGamemode(Player.ADVENTURE);
        HumanParticipant participant = new HumanParticipant(player, team);
        participant.ensureFullVitals();
        this.members.put(id, participant);
        this.teleportToSpawn(participant, level);
        this.broadcast("§e", new Text("minefootball.match.join.broadcast",
                player.getName(), team, this.teamCountsText()));
        this.send(player, "§e", new Text("minefootball.match.join.self", this.teamCountsText()));
        this.notifyMembersChanged();
        return null;
    }

    public String leave(Player player) {
        return this.leave(player, true);
    }

    public String leave(Player player, boolean teleportBack) {
        LangCode lang = I18n.lang(player);
        MatchParticipant removed = this.members.remove(player.getUniqueId());
        if (removed == null) {
            return I18n.tr(lang, "minefootball.match.leave.notInTeam");
        }
        this.skills.clear(player);
        this.plugin.getPlayerStates().restore(player, teleportBack);
        if (teleportBack) {
            player.clearTitle();
        }
        this.broadcast("§e", new Text("minefootball.match.leave.broadcast",
                player.getName(), removed.getTeam(), this.teamCountsText()));
        this.send(player, "§e", new Text("minefootball.match.leave.self", removed.getTeam()));
        this.notifyMembersChanged();
        return null;
    }

    public void handleQuit(Player player) {
        MatchParticipant removed = this.members.remove(player.getUniqueId());
        if (removed == null) {
            return;
        }
        this.skills.clear(player);
        this.plugin.getPlayerStates().restoreOnQuit(player);
        this.broadcast("§e", new Text("minefootball.match.leave.broadcast",
                player.getName(), removed.getTeam(), this.teamCountsText()));
        this.notifyMembersChanged();
    }

    public boolean isRunning() {
        return this.running;
    }

    boolean canUseSkills() {
        return this.running && this.goalPauseTicks == 0;
    }

    public boolean useSkill(Player player, Item item) {
        return this.skills.use(player, item);
    }

    public boolean trySkillShot(MatchParticipant participant, FootballEntity targetBall) {
        if (targetBall != this.ball || !(participant instanceof HumanParticipant human)) {
            return false;
        }
        return this.skills.tryShot(human.getPlayer(), targetBall);
    }

    public boolean tryBotShot(MatchParticipant participant, FootballEntity targetBall) {
        if (!this.running || this.goalPauseTicks > 0 || this.mode() != BallMode.KICK
                || targetBall != this.ball || !(participant instanceof BotParticipant bot)
                || bot.getAI() == null) {
            return false;
        }
        Vector3 velocity = bot.getAI().shotVelocity();
        if (velocity == null) {
            return false;
        }
        if (this.botOnly) {
            this.plugin.getLogger().info("[TEST] shot=" + bot.getName()
                    + " ball=" + String.format("%.1f/%.1f",
                            this.arena.alongOf(targetBall.x, targetBall.z),
                            this.arena.acrossOf(targetBall.x, targetBall.z))
                    + " v=" + String.format("%.1f", Math.hypot(velocity.x, velocity.z)));
        }
        targetBall.shoot(velocity);
        bot.getAI().markShot();
        return true;
    }

    BallMode mode() {
        return this.arena.getMode();
    }

    /**
     * 手打模式下处理玩家左键攻击足球；非手打模式、暂停开球或非参赛者均忽略。
     */
    public void handleBallAttack(Player player, FootballEntity targetBall) {
        if (!this.running || this.goalPauseTicks > 0 || this.mode() != BallMode.HAND) {
            return;
        }
        if (targetBall != this.ball || !this.isParticipant(player)
                || !player.isOnline() || player.isSpectator()) {
            return;
        }
        targetBall.punchFrom(player);
    }

    public boolean isParticipant(Entity entity) {
        return entity instanceof Player player && this.members.get(player.getUniqueId()) instanceof HumanParticipant;
    }

    public boolean isBotEntity(Entity entity) {
        for (MatchParticipant member : this.members.values()) {
            if (member instanceof BotParticipant bot && bot.isEntity(entity)) {
                return true;
            }
        }
        return false;
    }

    public Team teamOf(Player player) {
        MatchParticipant member = this.members.get(player.getUniqueId());
        return member == null ? null : member.getTeam();
    }

    public int memberCount() {
        return this.members.size();
    }

    public int botCount(Team team) {
        int count = 0;
        for (MatchParticipant member : this.members.values()) {
            if (member instanceof BotParticipant && member.getTeam() == team) {
                count++;
            }
        }
        return count;
    }

    public int totalBotCount() {
        int count = 0;
        for (MatchParticipant member : this.members.values()) {
            if (member instanceof BotParticipant) {
                count++;
            }
        }
        return count;
    }

    public Text addBots(Team team, BotDifficulty difficulty, int count) {
        if (this.running) {
            return new Text("minefootball.match.error.runningBotEdit");
        }
        if (count <= 0) {
            return new Text("minefootball.match.error.botCount");
        }
        if (this.teamSize(team) + count > MAX_TEAM_SIZE) {
            return new Text("minefootball.match.bot.add.error.capacity", team, MAX_TEAM_SIZE);
        }
        Level level = this.resolveArenaLevel();
        if (level == null) {
            return new Text("minefootball.match.error.worldMissing", this.arena.getWorldName());
        }
        int baseIndex = this.teamSize(team);
        int teamCount = baseIndex + count;
        List<BotParticipant> added = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String name = this.nextBotName();
            UUID id = UUID.randomUUID();
            BotParticipant bot = new BotParticipant(id, name, team, difficulty);
            this.members.put(id, bot);
            added.add(bot);
            Location location = this.spawnLocation(team, baseIndex + i, teamCount, level);
            if (!bot.spawn(level, location, (float) location.yaw, this.arena)) {
                this.removeBots(added);
                return new Text("minefootball.match.bot.add.error.spawn");
            }
        }
        this.notifyMembersChanged();
        return null;
    }

    public Text removeBots(Team team, int count) {
        if (this.running) {
            return new Text("minefootball.match.error.runningBotEdit");
        }
        if (count <= 0) {
            return new Text("minefootball.match.error.botCount");
        }
        List<BotParticipant> bots = this.botsOf(team);
        if (bots.size() < count) {
            return new Text("minefootball.match.bot.remove.error.tooFew", team, bots.size());
        }
        List<BotParticipant> removed = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            removed.add(bots.get(bots.size() - 1 - i));
        }
        this.removeBots(removed);
        this.notifyMembersChanged();
        return null;
    }

    private void removeBots(List<BotParticipant> bots) {
        for (BotParticipant bot : bots) {
            bot.despawn();
            this.members.remove(bot.getUniqueId());
        }
    }

    public Text clearBots() {
        if (this.running) {
            return new Text("minefootball.match.error.runningBotEdit");
        }
        List<BotParticipant> removed = new ArrayList<>();
        for (MatchParticipant member : this.members.values()) {
            if (member instanceof BotParticipant bot) {
                removed.add(bot);
            }
        }
        this.removeBots(removed);
        if (!removed.isEmpty()) {
            this.notifyMembersChanged();
        }
        return null;
    }

    private List<BotParticipant> botsOf(Team team) {
        List<BotParticipant> bots = new ArrayList<>();
        for (MatchParticipant member : this.members.values()) {
            if (member instanceof BotParticipant bot && bot.getTeam() == team) {
                bots.add(bot);
            }
        }
        return bots;
    }

    private String nextBotName() {
        String candidate;
        do {
            candidate = "AI-" + (++this.botSequence);
        } while (this.hasMemberName(candidate));
        return candidate;
    }

    private boolean hasMemberName(String name) {
        for (MatchParticipant member : this.members.values()) {
            if (member.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    public List<Player> onlinePlayers() {
        List<Player> players = new ArrayList<>();
        for (MatchParticipant member : this.members.values()) {
            if (member instanceof HumanParticipant human) {
                Player player = human.getPlayer();
                if (player.isOnline()) {
                    players.add(player);
                }
            }
        }
        return players;
    }

    public List<MatchParticipant> activeParticipants() {
        List<MatchParticipant> active = new ArrayList<>();
        for (MatchParticipant member : this.members.values()) {
            if (member.isActive()) {
                active.add(member);
            }
        }
        return active;
    }

    private int teamSize(Team team) {
        int count = 0;
        for (MatchParticipant member : this.members.values()) {
            if (member.getTeam() == team) {
                count++;
            }
        }
        return count;
    }

    private boolean isTeamFull(Team team) {
        return this.teamSize(team) >= MAX_TEAM_SIZE;
    }

    public boolean isFull() {
        for (Team team : Team.values()) {
            if (!this.isTeamFull(team)) {
                return false;
            }
        }
        return true;
    }

    public Team randomOpenTeam() {
        List<Team> open = new ArrayList<>();
        for (Team team : Team.values()) {
            if (!this.isTeamFull(team)) {
                open.add(team);
            }
        }
        if (open.isEmpty()) {
            return null;
        }
        return open.get(ThreadLocalRandom.current().nextInt(open.size()));
    }

    public String teamsText(LangCode lang) {
        StringBuilder builder = new StringBuilder();
        for (Team team : Team.values()) {
            if (builder.length() > 0) {
                builder.append('\n');
            }
            List<String> names = new ArrayList<>();
            for (MatchParticipant member : this.members.values()) {
                if (member.getTeam() == team) {
                    names.add(member.rosterLabel(lang));
                }
            }
            String namesText = names.isEmpty()
                    ? I18n.tr(lang, "minefootball.match.teams.empty")
                    : "§f" + String.join("§7, §f", names);
            builder.append(I18n.tr(lang, "minefootball.match.teams.line",
                    team, this.teamSize(team), MAX_TEAM_SIZE, namesText));
        }
        return builder.toString();
    }

    public String statusText(LangCode lang) {
        StringBuilder builder = new StringBuilder("§e").append(this.prefix(lang))
                .append(I18n.tr(lang, "minefootball.match.status",
                        I18n.tr(lang, this.running ? "minefootball.match.status.running" : "minefootball.match.status.idle"),
                        this.mode(), this.scoreText()));
        if (this.running && this.rules.durationSeconds() > 0) {
            builder.append(I18n.tr(lang, "minefootball.match.status.remaining",
                    this.formatTime(Math.max(0, this.ticksLeft / 20))));
        }
        return builder.toString();
    }

    public Text start() {
        if (this.running) {
            return new Text("minefootball.match.start.error.running");
        }
        if (this.onlinePlayers().isEmpty()) {
            return new Text("minefootball.match.start.error.needPlayer", this.arena.getId());
        }
        return this.launch(false, this.rules.durationSeconds());
    }

    /**
     * 机器人对打测试入口：要求两队都有机器人，不依赖真人玩家，可指定测试时长。
     */
    public Text startBotTest(int durationSeconds) {
        if (this.running) {
            return new Text("minefootball.match.start.error.running");
        }
        if (this.botCount(Team.RED) == 0 || this.botCount(Team.BLUE) == 0) {
            return new Text("minefootball.match.test.error.needBots");
        }
        return this.launch(this.onlinePlayers().isEmpty(), durationSeconds);
    }

    private Text launch(boolean botOnlyMatch, int durationSeconds) {
        Level level = this.resolveArenaLevel();
        if (level == null) {
            return new Text("minefootball.match.error.worldMissing", this.arena.getWorldName());
        }
        this.arenaLevel = level;
        this.keepArenaChunksLoaded(level);
        if (!this.ensureDisplayGoals(true)) {
            this.releaseArenaChunks();
            return new Text("minefootball.match.start.error.goals");
        }
        this.scores.put(Team.RED, 0);
        this.scores.put(Team.BLUE, 0);
        if (!this.spawnBots()) {
            this.releaseArenaChunks();
            this.spawnPreviewBots();
            return new Text("minefootball.match.start.error.bots");
        }
        this.running = true;
        this.botOnly = botOnlyMatch;
        this.ticksLeft = durationSeconds * 20;
        this.goalPauseTicks = 0;
        this.actionBarTick = 0;
        this.startCountdownTicks = 0;
        this.autoStartBlocked = false;
        for (Player player : this.onlinePlayers()) {
            player.clearTitle();
        }
        this.skills.start();
        this.teleportToKickoff();
        if (!this.spawnBall()) {
            this.running = false;
            this.botOnly = false;
            this.skills.stop();
            this.despawnBots();
            this.releaseArenaChunks();
            this.spawnPreviewBots();
            return new Text("minefootball.match.start.error.ball");
        }
        this.removeExitItems();
        this.broadcast("§a", new Text("minefootball.match.start.broadcast", this.scoreText()));
        if (this.botOnly) {
            this.plugin.getLogger().info("[TEST] arena=" + this.arena.getId()
                    + " duration=" + durationSeconds + "s bots=" + this.teamCountsPlainText());
        }
        if (this.mode() == BallMode.HAND) {
            this.broadcast("§b", new Text("minefootball.match.start.handHint"));
        } else {
            this.broadcast("§b", new Text("minefootball.match.start.kickHint"));
        }
        this.updateActionBar();
        return null;
    }

    private String teamCountsPlainText() {
        return "red=" + this.teamSize(Team.RED) + " blue=" + this.teamSize(Team.BLUE);
    }

    public Text stop() {
        if (!this.running) {
            return new Text("minefootball.match.stop.error.idle");
        }
        this.endMatch(null, new Text("minefootball.match.end.reason.adminStop"));
        return null;
    }

    public void shutdown() {
        this.running = false;
        this.goalPauseTicks = 0;
        this.skills.stop();
        this.closeBall();
        this.despawnBots();
        this.resetTeamAis();
        this.closeGoals();
        this.releaseArenaChunks();
        List<Player> players = this.onlinePlayers();
        this.members.clear();
        for (Player player : players) {
            this.plugin.getPlayerStates().restore(player);
        }
    }

    public void tick() {
        this.keepFullVitals();
        if (++this.displayGoalCheckTicks >= 20) {
            this.displayGoalCheckTicks = 0;
            this.ensureDisplayGoals(false);
        }
        if (!this.running) {
            this.tickIdleBots();
            this.tickWaiting();
            return;
        }
        if (this.onlinePlayers().isEmpty() && !this.botOnly) {
            this.endMatch(null, new Text("minefootball.match.end.reason.playersLeft"));
            return;
        }
        if (this.botOnly && !this.hasActiveBots()) {
            this.endMatch(null, new Text("minefootball.match.end.reason.botsLost"));
            return;
        }
        this.skills.tick();
        this.actionBarTick++;
        if (this.goalPauseTicks > 0) {
            this.goalPauseTicks--;
            if (this.goalPauseTicks == 0 && !this.spawnBall()) {
                this.endMatch(null, new Text("minefootball.match.end.reason.ballRespawn"));
                return;
            }
            if (this.actionBarTick % 5 == 0) {
                this.updateActionBar();
            }
            return;
        }
        if (this.ball == null || this.ball.closed) {
            if (!this.spawnBall()) {
                this.endMatch(null, new Text("minefootball.match.end.reason.ballLost"));
                return;
            }
        }
        if (this.rules.durationSeconds() > 0) {
            this.ticksLeft--;
            if (this.ticksLeft <= 0) {
                int red = this.scores.get(Team.RED);
                int blue = this.scores.get(Team.BLUE);
                Team winner = red > blue ? Team.RED : blue > red ? Team.BLUE : null;
                this.endMatch(winner, null);
                return;
            }
        }
        this.tickBots();
        if (this.botOnly && this.actionBarTick % 40 == 0) {
            this.logBotTelemetry();
        }
        if (this.actionBarTick % 5 == 0) {
            this.updateActionBar();
        }
    }

    private void logBotTelemetry() {
        if (this.ball == null || this.ball.closed) {
            return;
        }
        StringBuilder builder = new StringBuilder("[TEST] rem=")
                .append(this.ticksLeft / 20)
                .append("s ball=")
                .append(String.format("%.1f/%.1f/y%.1f v%.1f",
                        this.arena.alongOf(this.ball.x, this.ball.z),
                        this.arena.acrossOf(this.ball.x, this.ball.z),
                        this.ball.y,
                        Math.hypot(this.ball.getBallVelocity().x, this.ball.getBallVelocity().z)))
                .append(" bots=");
        for (MatchParticipant member : this.members.values()) {
            if (!(member instanceof BotParticipant bot) || !bot.isActive() || bot.getAI() == null) {
                continue;
            }
            Vector3 pos = bot.getPosition();
            builder.append(bot.getTeam().name().charAt(0)).append(':')
                    .append(bot.getName()).append('@')
                    .append(String.format("%.1f/%.1f", this.arena.alongOf(pos.x, pos.z),
                            this.arena.acrossOf(pos.x, pos.z)))
                    .append('/').append(bot.getAI().getRole().name().charAt(0))
                    .append(bot.getAI().hasShotAim() ? "*" : "");
        }
        this.plugin.getLogger().info(builder.toString());
    }

    private void keepFullVitals() {
        for (MatchParticipant member : this.members.values()) {
            if (member instanceof HumanParticipant human && human.isActive()) {
                human.ensureFullVitals();
            }
        }
    }

    private void tickIdleBots() {
        Level level = this.resolveArenaLevel();
        if (level == null) {
            return;
        }
        List<AiSnapshot.AiActor> actors = this.buildActors();
        for (MatchParticipant member : this.members.values()) {
            if (!(member instanceof BotParticipant bot) || !bot.isActive()
                    || !bot.isInLevel(level) || bot.getAI() == null) {
                continue;
            }
            bot.getAI().wander(this.arena, actors);
        }
    }

    private void tickWaiting() {
        this.waitingTick++;
        boolean ready = this.isFull() && !this.onlinePlayers().isEmpty();
        if (!ready) {
            if (this.startCountdownTicks > 0) {
                this.cancelStartCountdown();
            } else if (this.waitingTick % 20 == 0) {
                this.updateWaitingActionBar();
            }
            return;
        }
        if (this.autoStartBlocked) {
            if (this.waitingTick % 20 == 0) {
                this.updateWaitingActionBar();
            }
            return;
        }
        if (this.startCountdownTicks <= 0) {
            this.startCountdownTicks = this.rules.startCountdownSeconds() * 20;
            this.announceCountdown(this.rules.startCountdownSeconds());
            this.updateWaitingActionBar();
            return;
        }
        this.startCountdownTicks--;
        if (this.startCountdownTicks <= 0) {
            this.startCountdownTicks = 0;
            Text error = this.start();
            if (error != null) {
                this.autoStartBlocked = true;
                this.broadcast("§c", new Text("minefootball.match.autoStart.failed", error));
            } else {
                this.playSoundToAll(Sound.NOTE_FLUTE);
            }
            return;
        }
        if (this.startCountdownTicks % 20 == 0) {
            this.announceCountdown(this.startCountdownTicks / 20);
            this.updateWaitingActionBar();
        }
    }

    private void notifyMembersChanged() {
        boolean wasCounting = this.startCountdownTicks > 0;
        this.autoStartBlocked = false;
        this.waitingTick = 0;
        if (wasCounting) {
            this.cancelStartCountdown();
        } else if (!this.running) {
            this.updateWaitingActionBar();
        }
    }

    private void cancelStartCountdown() {
        this.startCountdownTicks = 0;
        for (Player player : this.onlinePlayers()) {
            player.clearTitle();
        }
        this.broadcast("§e", new Text("minefootball.match.autoStart.cancelled"));
        this.updateWaitingActionBar();
    }

    private void announceCountdown(int seconds) {
        if (seconds > 10) {
            return;
        }
        String color = seconds <= 3 ? "§c" : "§e";
        Sound sound = seconds <= 3 ? Sound.NOTE_HARP : Sound.NOTE_BASSATTACK;
        for (Player player : this.onlinePlayers()) {
            player.sendTitle(color + seconds,
                    I18n.tr(player, "minefootball.match.countdown.subtitle"), 0, 15, 5);
            player.getLevel().addSound(player, sound, 1f, 1f, player);
        }
    }

    private void playSoundToAll(Sound sound) {
        for (Player player : this.onlinePlayers()) {
            player.getLevel().addSound(player, sound, 1f, 1f, player);
        }
    }

    private void updateWaitingActionBar() {
        for (Player player : this.onlinePlayers()) {
            player.sendActionBar(this.waitingInfoText(I18n.lang(player)));
        }
    }

    private String waitingInfoText(LangCode lang) {
        StringBuilder builder = new StringBuilder(
                I18n.tr(lang, "minefootball.match.waiting.title", this.teamCountsText()));
        if (this.startCountdownTicks > 0) {
            builder.append(I18n.tr(lang, "minefootball.match.waiting.countdown",
                    (this.startCountdownTicks + 19) / 20));
        } else if (this.autoStartBlocked) {
            builder.append(I18n.tr(lang, "minefootball.match.waiting.autoStartFailed"));
        } else if (this.isFull()) {
            builder.append(I18n.tr(lang, "minefootball.match.waiting.ready"));
        } else {
            builder.append(I18n.tr(lang, "minefootball.match.waiting.missing",
                    MAX_TEAM_SIZE * Team.values().length - this.members.size()));
        }
        return builder.toString();
    }

    private Text teamCountsText() {
        return new Text("minefootball.match.counts",
                Team.RED, this.teamSize(Team.RED), MAX_TEAM_SIZE,
                Team.BLUE, this.teamSize(Team.BLUE), MAX_TEAM_SIZE);
    }

    public boolean isWaitingExitItem(Item item) {
        return !this.running && isExitItemTag(item);
    }

    public boolean useWaitingExitItem(Player player, Item item) {
        if (!this.isWaitingExitItem(item)) {
            return false;
        }
        this.leave(player);
        return true;
    }

    private void giveExitItem(Player player) {
        LangCode lang = I18n.lang(player);
        Item item = Item.get(324, 0, 1);
        item.setNamedTag(new CompoundTag().putBoolean(EXIT_ITEM_TAG, true));
        item.setCustomName(I18n.tr(lang, "minefootball.match.exitItem.name"));
        item.setLore(I18n.tr(lang, "minefootball.match.exitItem.lore1"),
                I18n.tr(lang, "minefootball.match.exitItem.lore2"));
        player.getInventory().setItem(EXIT_ITEM_SLOT, item);
    }

    private void removeExitItems() {
        for (Player player : this.onlinePlayers()) {
            PlayerInventory inventory = player.getInventory();
            for (int slot = 0; slot < inventory.getSize(); slot++) {
                if (isExitItemTag(inventory.getItem(slot))) {
                    inventory.setItem(slot, Item.AIR_ITEM.clone());
                }
            }
        }
    }

    private static boolean isExitItemTag(Item item) {
        if (item == null) {
            return false;
        }
        CompoundTag tag = item.getNamedTag();
        return tag != null && tag.getBoolean(EXIT_ITEM_TAG);
    }

    private void tickBots() {
        if (this.ball == null || this.ball.closed) {
            return;
        }
        List<BotAI> redBots = new ArrayList<>();
        List<BotAI> blueBots = new ArrayList<>();
        for (MatchParticipant member : this.members.values()) {
            if (!(member instanceof BotParticipant bot) || !bot.isActive() || bot.getAI() == null) {
                continue;
            }
            if (bot.getTeam() == Team.RED) {
                redBots.add(bot.getAI());
            } else {
                blueBots.add(bot.getAI());
            }
        }
        if (redBots.isEmpty() && blueBots.isEmpty()) {
            return;
        }
        AiSnapshot snapshot = this.buildAiSnapshot();
        if (!redBots.isEmpty()) {
            this.redTeamAI.tick(snapshot, redBots);
        }
        if (!blueBots.isEmpty()) {
            this.blueTeamAI.tick(snapshot, blueBots);
        }
        if (this.mode() == BallMode.HAND) {
            this.tickHandBotStrikes(redBots);
            this.tickHandBotStrikes(blueBots);
        }
    }

    private void tickHandBotStrikes(List<BotAI> bots) {
        if (this.ball == null || this.ball.closed) {
            return;
        }
        double reach = this.mode().getRadius() + 1.0;
        for (BotAI bot : bots) {
            if (!bot.isPushing() || !bot.canHandHit()) {
                continue;
            }
            Vector3 position = bot.getPosition();
            double dx = this.ball.x - position.x;
            double dz = this.ball.z - position.z;
            double distance = Math.hypot(dx, dz);
            if (distance > reach || distance < 1e-4) {
                continue;
            }
            double angle = Math.toRadians((ThreadLocalRandom.current().nextDouble() * 2.0 - 1.0)
                    * bot.getDifficulty().getAimErrorDegrees());
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            double dirX = (dx * cos - dz * sin) / distance;
            double dirZ = (dx * sin + dz * cos) / distance;
            double lift = BallPhysics.HAND_HIT_LIFT
                    + ThreadLocalRandom.current().nextDouble() * 2.5;
            this.ball.shoot(new Vector3(
                    dirX * BallPhysics.HAND_HIT_SPEED,
                    lift,
                    dirZ * BallPhysics.HAND_HIT_SPEED));
            bot.markHandHit();
        }
    }

    private AiSnapshot buildAiSnapshot() {
        Vector3 ballPosition = new Vector3(this.ball.x, this.ball.y, this.ball.z);
        Vector3 ballVelocity = this.ball.getBallVelocity();
        return new AiSnapshot(this.arena, ballPosition, ballVelocity, this.buildActors());
    }

    private List<AiSnapshot.AiActor> buildActors() {
        List<AiSnapshot.AiActor> actors = new ArrayList<>();
        for (MatchParticipant member : this.members.values()) {
            if (!member.isActive()) {
                continue;
            }
            actors.add(new AiSnapshot.AiActor(
                    member.getUniqueId(), member.getTeam(), member.isBot(), member.getPosition()));
        }
        return actors;
    }

    public void onGoal(Team scorer) {
        if (!this.running || this.goalPauseTicks > 0) {
            return;
        }
        this.scores.merge(scorer, 1, Integer::sum);
        this.closeBall();
        if (this.botOnly) {
            this.plugin.getLogger().info("[TEST] goal=" + scorer.name()
                    + " score=" + this.scores.get(Team.RED) + "-" + this.scores.get(Team.BLUE)
                    + " remaining=" + (this.ticksLeft / 20) + "s");
        }
        this.broadcast("§e", new Text("minefootball.match.goal.broadcast", scorer, this.scoreText()));
        for (Player player : this.onlinePlayers()) {
            LangCode lang = I18n.lang(player);
            player.sendTitle(I18n.tr(lang, "minefootball.match.goal.title"),
                    I18n.tr(lang, "minefootball.match.goal.subtitle", scorer), 5, 30, 10);
        }
        if (this.rules.scoreLimit() > 0 && this.scores.get(scorer) >= this.rules.scoreLimit()) {
            this.endMatch(scorer, null);
            return;
        }
        if (this.rules.resetPlayersOnGoal()) {
            this.teleportToKickoff();
        }
        this.goalPauseTicks = Math.max(1, this.rules.goalPauseSeconds() * 20);
        this.updateActionBar();
    }

    private void endMatch(Team winner, Text reason) {
        boolean wasBotOnly = this.botOnly;
        this.running = false;
        this.botOnly = false;
        this.goalPauseTicks = 0;
        this.startCountdownTicks = 0;
        this.autoStartBlocked = false;
        this.waitingTick = 0;
        this.skills.stop();
        this.closeBall();
        this.despawnBots();
        this.resetTeamAis();
        this.releaseArenaChunks();
        this.spawnPreviewBots();
        for (Player player : this.onlinePlayers()) {
            this.giveExitItem(player);
        }
        Text body;
        String prefixColor;
        if (reason != null) {
            body = reason;
            prefixColor = "§c";
        } else if (winner == null) {
            body = new Text("minefootball.match.end.draw", this.scoreText());
            prefixColor = "§e";
        } else {
            body = new Text("minefootball.match.end.winner", winner, this.scoreText());
            prefixColor = "§e";
        }
        for (Player player : this.onlinePlayers()) {
            String message = prefixColor + this.prefix(I18n.lang(player)) + I18n.tr(player, body);
            player.sendMessage(message);
            player.sendActionBar(message);
        }
        if (wasBotOnly) {
            this.plugin.getLogger().info("[TEST] end winner=" + (winner == null ? "draw" : winner.name())
                    + " score=" + this.scores.get(Team.RED) + "-" + this.scores.get(Team.BLUE)
                    + (reason == null ? "" : " reason=" + reason.key()));
        }
    }

    private void keepArenaChunksLoaded(Level level) {
        this.releaseArenaChunks();
        double along = this.arena.getHalfLength() + 2.0;
        double across = this.arena.getHalfWidth() + 2.0;
        int minChunkX = Integer.MAX_VALUE;
        int maxChunkX = Integer.MIN_VALUE;
        int minChunkZ = Integer.MAX_VALUE;
        int maxChunkZ = Integer.MIN_VALUE;
        for (int signAlong = -1; signAlong <= 1; signAlong += 2) {
            for (int signAcross = -1; signAcross <= 1; signAcross += 2) {
                int worldX = (int) Math.floor(this.arena.worldX(signAlong * along, signAcross * across));
                int worldZ = (int) Math.floor(this.arena.worldZ(signAlong * along, signAcross * across));
                minChunkX = Math.min(minChunkX, worldX >> 4);
                maxChunkX = Math.max(maxChunkX, worldX >> 4);
                minChunkZ = Math.min(minChunkZ, worldZ >> 4);
                maxChunkZ = Math.max(maxChunkZ, worldZ >> 4);
            }
        }
        ArenaChunkKeeper keeper = new ArenaChunkKeeper(level);
        this.arenaChunkKeeper = keeper;
        for (int chunkX = minChunkX - 1; chunkX <= maxChunkX + 1; chunkX++) {
            for (int chunkZ = minChunkZ - 1; chunkZ <= maxChunkZ + 1; chunkZ++) {
                level.registerChunkLoader(keeper, chunkX, chunkZ);
                this.keptChunks.add(new long[]{chunkX, chunkZ});
            }
        }
    }

    private void releaseArenaChunks() {
        if (this.arenaChunkKeeper == null || this.arenaChunkKeeper.level == null) {
            this.keptChunks.clear();
            this.arenaChunkKeeper = null;
            return;
        }
        Level level = this.arenaChunkKeeper.level;
        for (long[] chunk : this.keptChunks) {
            level.unregisterChunkLoader(this.arenaChunkKeeper, (int) chunk[0], (int) chunk[1]);
        }
        this.keptChunks.clear();
        this.arenaChunkKeeper = null;
    }

    private final class ArenaChunkKeeper implements ChunkLoader {
        private final int loaderId;
        private final Level level;
        private final Position position;

        private ArenaChunkKeeper(Level level) {
            this.level = level;
            Vector3 spawn = ArenaMatch.this.arena.ballSpawnPoint();
            this.position = new Position(spawn.x, spawn.y, spawn.z, level);
            this.loaderId = Level.generateChunkLoaderId(this);
        }

        @Override
        public int getLoaderId() {
            return this.loaderId;
        }

        @Override
        public boolean isLoaderActive() {
            return ArenaMatch.this.arenaChunkKeeper == this;
        }

        @Override
        public Position getPosition() {
            return this.position;
        }

        @Override
        public double getX() {
            return this.position.x;
        }

        @Override
        public double getZ() {
            return this.position.z;
        }

        @Override
        public Level getLevel() {
            return this.level;
        }

        @Override
        public void onChunkChanged(FullChunk chunk) {
        }

        @Override
        public void onChunkLoaded(FullChunk chunk) {
        }

        @Override
        public void onChunkUnloaded(FullChunk chunk) {
        }

        @Override
        public void onChunkPopulated(FullChunk chunk) {
        }

        @Override
        public void onBlockChanged(Vector3 block) {
        }
    }

    private boolean hasActiveBots() {
        for (MatchParticipant member : this.members.values()) {
            if (member instanceof BotParticipant bot && bot.isActive()) {
                return true;
            }
        }
        return false;
    }

    private void teleportToKickoff() {
        for (Team team : Team.values()) {
            List<MatchParticipant> participants = this.activeTeamMembers(team);
            for (int i = 0; i < participants.size(); i++) {
                participants.get(i).teleport(this.spawnLocation(team, i, participants.size(), this.arenaLevel));
            }
        }
        this.resetTeamAis();
    }

    private void teleportToSpawn(MatchParticipant target, Level level) {
        Team team = target.getTeam();
        List<MatchParticipant> participants = this.activeTeamMembers(team);
        int index = participants.indexOf(target);
        int count = Math.max(1, participants.size());
        target.teleport(this.spawnLocation(team, Math.max(0, index), count, level));
    }

    private List<MatchParticipant> activeTeamMembers(Team team) {
        List<MatchParticipant> participants = new ArrayList<>();
        for (MatchParticipant member : this.members.values()) {
            if (member.getTeam() == team && member.isActive()) {
                participants.add(member);
            }
        }
        return participants;
    }

    private List<MatchParticipant> teamMembers(Team team) {
        List<MatchParticipant> participants = new ArrayList<>();
        for (MatchParticipant member : this.members.values()) {
            if (member.getTeam() == team) {
                participants.add(member);
            }
        }
        return participants;
    }

    private Location spawnLocation(Team team, int index, int count, Level level) {
        List<Vector3> spawns = this.arena.spawns(team);
        Vector3 pos = spawns.isEmpty()
                ? this.arena.kickoffPosition(team, index, count)
                : spawns.get(index % spawns.size());
        return new Location(pos.x, pos.y, pos.z, this.arena.kickoffYaw(team), 0, level);
    }

    private void resetTeamAis() {
        this.redTeamAI.reset();
        this.blueTeamAI.reset();
    }

    private void spawnPreviewBots() {
        if (this.running) {
            return;
        }
        Level level = this.resolveArenaLevel();
        if (level == null) {
            return;
        }
        for (Team team : Team.values()) {
            List<MatchParticipant> members = this.teamMembers(team);
            int count = Math.max(1, members.size());
            for (int i = 0; i < members.size(); i++) {
                if (!(members.get(i) instanceof BotParticipant bot) || bot.isActive()) {
                    continue;
                }
                Location location = this.spawnLocation(team, i, count, level);
                bot.spawn(level, location, (float) location.yaw, this.arena);
            }
        }
    }

    private Level resolveArenaLevel() {
        Level level = this.plugin.getServer().getLevelByName(this.arena.getWorldName());
        if (level != null) {
            this.arenaLevel = level;
        }
        return level;
    }

    private boolean spawnBots() {
        for (MatchParticipant member : this.members.values()) {
            if (!(member instanceof BotParticipant bot) || bot.isActive()) {
                continue;
            }
            Vector3 pos = this.arena.kickoffPosition(bot.getTeam(), 0, 1);
            if (!bot.spawn(this.arenaLevel, pos, this.arena.kickoffYaw(bot.getTeam()), this.arena)) {
                this.despawnBots();
                return false;
            }
        }
        return true;
    }

    private void despawnBots() {
        for (MatchParticipant member : this.members.values()) {
            if (member instanceof BotParticipant bot) {
                bot.despawn();
            }
        }
    }

    private boolean spawnBall() {
        Vector3 pos = this.arena.ballSpawnPoint();
        FullChunk chunk = this.arenaLevel.getChunk(pos.getChunkX(), pos.getChunkZ(), true);
        if (chunk == null || chunk.getProvider() == null) {
            return false;
        }
        Entity entity = Entity.createEntity(FootballEntity.DEF.getIdentifier(), chunk, Entity.getDefaultNBT(pos));
        if (!(entity instanceof FootballEntity football)) {
            return false;
        }
        football.bind(this);
        football.spawnToAll();
        this.ball = football;
        return true;
    }

    private boolean ensureDisplayGoals(boolean forceLoad) {
        if (this.hasValidDisplayGoals()) {
            return true;
        }
        this.closeGoals();
        return this.spawnGoalPair(forceLoad);
    }

    private boolean hasValidDisplayGoals() {
        if (this.goals.size() != 2) {
            return false;
        }
        for (GoalEntity goal : this.goals) {
            if (goal == null || goal.closed) {
                return false;
            }
        }
        return true;
    }

    private boolean spawnGoalPair(boolean forceLoad) {
        Level level = this.resolveArenaLevel();
        if (level == null) {
            return false;
        }
        this.arenaLevel = level;
        for (int side = -1; side <= 1; side += 2) {
            Vector3 pos = this.arena.goalPosition(side);
            FullChunk chunk = forceLoad
                    ? level.getChunk(pos.getChunkX(), pos.getChunkZ(), true)
                    : level.getChunkIfLoaded(pos.getChunkX(), pos.getChunkZ());
            if (chunk == null || chunk.getProvider() == null) {
                return false;
            }
        }
        for (int side = -1; side <= 1; side += 2) {
            Vector3 pos = this.arena.goalPosition(side);
            FullChunk chunk = forceLoad
                    ? level.getChunk(pos.getChunkX(), pos.getChunkZ(), true)
                    : level.getChunkIfLoaded(pos.getChunkX(), pos.getChunkZ());
            Entity entity = Entity.createEntity(GoalEntity.DEF.getIdentifier(), chunk, Entity.getDefaultNBT(pos));
            if (!(entity instanceof GoalEntity goal)) {
                this.closeGoals();
                return false;
            }
            goal.setGoalSize((float) this.arena.getGoalWidth(), (float) this.arena.getGoalHeight());
            goal.setTeam(Arena.goalOwnerFor(side));
            goal.setRotation(this.arena.goalYaw(side), 0);
            goal.spawnToAll();
            this.goals.add(goal);
        }
        return true;
    }

    private void closeGoals() {
        for (GoalEntity goal : this.goals) {
            if (!goal.closed) {
                goal.close();
            }
        }
        this.goals.clear();
    }

    private void closeBall() {
        if (this.ball != null) {
            if (!this.ball.closed) {
                this.ball.close();
            }
            this.ball = null;
        }
    }

    private void updateActionBar() {
        for (Player player : this.onlinePlayers()) {
            LangCode lang = I18n.lang(player);
            StringBuilder text = new StringBuilder(I18n.tr(lang, "minefootball.match.score",
                    Team.RED, this.scores.get(Team.RED), this.scores.get(Team.BLUE), Team.BLUE)).append("  ");
            if (this.rules.durationSeconds() > 0) {
                text.append(I18n.tr(lang, "minefootball.match.actionbar.remaining",
                        this.formatTime(Math.max(0, this.ticksLeft / 20))));
            } else {
                text.append(I18n.tr(lang, "minefootball.match.actionbar.untimed"));
            }
            if (this.goalPauseTicks > 0) {
                text.append(I18n.tr(lang, "minefootball.match.actionbar.kickoff"));
            }
            player.sendActionBar(text + this.skills.statusText(player));
        }
    }

    private Text scoreText() {
        return new Text("minefootball.match.score",
                Team.RED, this.scores.get(Team.RED), this.scores.get(Team.BLUE), Team.BLUE);
    }

    private String formatTime(int seconds) {
        return String.format("%02d:%02d", seconds / 60, seconds % 60);
    }

    private String prefix(LangCode lang) {
        return I18n.tr(lang, "minefootball.prefix", this.arena.getName()) + " ";
    }

    private void send(Player player, String prefixColor, Text message) {
        LangCode lang = I18n.lang(player);
        player.sendMessage(prefixColor + this.prefix(lang) + I18n.tr(lang, message));
    }

    private void broadcast(String prefixColor, Text message) {
        for (Player player : this.onlinePlayers()) {
            this.send(player, prefixColor, message);
        }
    }
}
