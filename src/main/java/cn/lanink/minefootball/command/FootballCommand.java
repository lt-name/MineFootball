package cn.lanink.minefootball.command;

import cn.lanink.minefootball.ai.BotDifficulty;
import cn.lanink.minefootball.game.match.ArenaMatch;
import cn.lanink.minefootball.game.ball.BallMode;
import cn.lanink.minefootball.game.GameManager;
import cn.lanink.minefootball.game.Team;
import cn.lanink.minefootball.lang.I18n;
import cn.lanink.minefootball.lang.Text;
import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandExecutor;
import cn.nukkit.command.CommandSender;
import cn.nukkit.command.data.CommandEnum;
import cn.nukkit.command.data.CommandParamType;
import cn.nukkit.command.data.CommandParameter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class FootballCommand implements CommandExecutor {
    private static final CommandEnum TEAM_ENUM = new CommandEnum("MineFootballTeam", "red", "blue");
    private static final CommandEnum DIFFICULTY_ENUM = new CommandEnum("MineFootballDifficulty", "easy", "normal", "hard");
    private static final CommandEnum MODE_ENUM = new CommandEnum("MineFootballMode", "kick", "hand");

    private final GameManager game;
    private final CommandEnum arenaEnum;
    private final CommandEnum joinTargetEnum;

    public FootballCommand(GameManager game) {
        this.game = game;
        this.arenaEnum = new CommandEnum("MineFootballArena", game::arenaChoices);
        this.joinTargetEnum = new CommandEnum("MineFootballJoinTarget", this::joinTargetChoices);
    }

    public void applyCommandParameters(Command command) {
        Map<String, CommandParameter[]> parameters = new LinkedHashMap<>();
        this.putCommonParameters(parameters);
        this.putBotParameters(parameters);
        command.setCommandParameters(parameters);
    }

    private void putCommonParameters(Map<String, CommandParameter[]> parameters) {
        parameters.put("help", new CommandParameter[]{subcommand("help")});
        parameters.put("join-target", new CommandParameter[]{
                subcommand("join"),
                CommandParameter.newEnum(paramName("target"), true, this.joinTargetEnum)
        });
        parameters.put("join-arena-team", new CommandParameter[]{
                subcommand("join"),
                CommandParameter.newEnum(paramName("arena"), false, this.arenaEnum),
                CommandParameter.newEnum(paramName("team"), false, TEAM_ENUM)
        });
        parameters.put("leave", new CommandParameter[]{subcommand("leave")});
        parameters.put("list", this.arenaCommand("list"));
        parameters.put("status", this.arenaCommand("status"));
        parameters.put("arenas", new CommandParameter[]{subcommand("arenas")});
        parameters.put("start", this.arenaCommand("start"));
        parameters.put("stop", this.arenaCommand("stop"));
        parameters.put("setup", this.arenaCommand("setup"));
        parameters.put("setcenter", this.arenaCommand("setcenter"));
        parameters.put("mode", new CommandParameter[]{
                subcommand("mode"),
                CommandParameter.newEnum(paramName("arena"), false, this.arenaEnum),
                CommandParameter.newEnum(paramName("mode"), false, MODE_ENUM)
        });
        parameters.put("test", new CommandParameter[]{
                subcommand("test"),
                CommandParameter.newEnum(paramName("arena"), false, this.arenaEnum),
                CommandParameter.newType(paramName("seconds"), true, CommandParamType.INT)
        });
        parameters.put("reload", new CommandParameter[]{subcommand("reload")});
    }

    private void putBotParameters(Map<String, CommandParameter[]> parameters) {
        parameters.put("bot-add", new CommandParameter[]{
                subcommand("bot"),
                botAction("add"),
                CommandParameter.newEnum(paramName("arena"), false, this.arenaEnum),
                CommandParameter.newEnum(paramName("team"), false, TEAM_ENUM),
                CommandParameter.newEnum(paramName("difficulty"), true, DIFFICULTY_ENUM),
                CommandParameter.newType(paramName("amount"), true, CommandParamType.INT)
        });
        parameters.put("bot-remove", new CommandParameter[]{
                subcommand("bot"),
                botAction("remove"),
                CommandParameter.newEnum(paramName("arena"), false, this.arenaEnum),
                CommandParameter.newEnum(paramName("team"), false, TEAM_ENUM),
                CommandParameter.newType(paramName("amount"), true, CommandParamType.INT)
        });
        parameters.put("bot-clear", new CommandParameter[]{
                subcommand("bot"),
                botAction("clear"),
                CommandParameter.newEnum(paramName("arena"), false, this.arenaEnum)
        });
    }

    private CommandParameter[] arenaCommand(String name) {
        return new CommandParameter[]{
                subcommand(name),
                CommandParameter.newEnum(paramName("arena"), false, this.arenaEnum)
        };
    }

    public void updateArenaEnums() {
        this.arenaEnum.updateSoftEnum();
        this.joinTargetEnum.updateSoftEnum();
    }

    private List<String> joinTargetChoices() {
        List<String> choices = new ArrayList<>(TEAM_ENUM.getValues());
        choices.addAll(this.game.arenaChoices());
        return choices;
    }

    private static CommandParameter subcommand(String name) {
        return CommandParameter.newEnum(paramName("subcommand"), false,
                new CommandEnum("MineFootballSubCommand_" + name, name));
    }

    private static CommandParameter botAction(String action) {
        return CommandParameter.newEnum(paramName("action"), false,
                new CommandEnum("MineFootballBotAction_" + action, action));
    }

    private static String paramName(String key) {
        return I18n.server("minefootball.param." + key);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            this.sendHelp(sender, label);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help" -> this.sendHelp(sender, label);
            case "join" -> this.handleJoin(sender, label, args);
            case "leave" -> this.handleLeave(sender);
            case "list", "teams" -> this.handleList(sender, label, args);
            case "status" -> this.handleStatus(sender, label, args);
            case "arenas", "arena" -> sender.sendMessage(this.game.arenasText(I18n.lang(sender)));
            case "start" -> this.handleStart(sender, label, args);
            case "stop" -> this.handleStop(sender, label, args);
            case "bot" -> this.handleBot(sender, label, args);
            case "setup", "create" -> this.handleSetup(sender, label, args);
            case "setcenter" -> this.handleSetCenter(sender, label, args);
            case "mode" -> this.handleMode(sender, label, args);
            case "test" -> this.handleTest(sender, label, args);
            case "reload" -> this.handleReload(sender);
            default -> {
                sender.sendMessage(I18n.tr(sender, "minefootball.command.error.unknownSub", args[0]));
                this.sendHelp(sender, label);
            }
        }
        return true;
    }

    private void handleJoin(CommandSender sender, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(I18n.tr(sender, "minefootball.command.join.playerOnly"));
            return;
        }
        if (args.length > 3) {
            sender.sendMessage(I18n.tr(sender, "minefootball.command.usage.join", label));
            return;
        }
        String arenaKey = null;
        Team team = null;
        if (args.length == 2) {
            team = Team.parse(args[1]);
            if (team == null) {
                arenaKey = args[1];
            }
        } else if (args.length == 3) {
            arenaKey = args[1];
            team = Team.parse(args[2]);
            if (team == null) {
                sender.sendMessage(I18n.tr(sender, "minefootball.command.error.unknownTeam", args[2]));
                return;
            }
        }
        this.sendError(sender, this.game.join(player, arenaKey, team));
    }

    private void handleLeave(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(I18n.tr(sender, "minefootball.command.leave.playerOnly"));
            return;
        }
        this.sendError(sender, this.game.leave(player));
    }

    private void handleList(CommandSender sender, String label, String[] args) {
        ArenaMatch match = this.resolveArena(sender, label, args);
        if (match == null) {
            return;
        }
        sender.sendMessage(I18n.tr(sender, "minefootball.command.list.header",
                match.getArena().getName(), match.getArena().getId()));
        sender.sendMessage(match.teamsText(I18n.lang(sender)));
    }

    private void handleStatus(CommandSender sender, String label, String[] args) {
        ArenaMatch match = this.resolveArena(sender, label, args);
        if (match == null) {
            return;
        }
        sender.sendMessage(match.statusText(I18n.lang(sender)));
    }

    private void handleStart(CommandSender sender, String label, String[] args) {
        if (!this.requireAdmin(sender) || this.rejectDuringSetup(sender)) {
            return;
        }
        ArenaMatch match = this.resolveArena(sender, label, args);
        if (match == null) {
            return;
        }
        this.sendError(sender, match.start());
    }

    private void handleStop(CommandSender sender, String label, String[] args) {
        if (!this.requireAdmin(sender)) {
            return;
        }
        ArenaMatch match = this.resolveArena(sender, label, args);
        if (match == null) {
            return;
        }
        this.sendError(sender, match.stop());
    }

    private void handleBot(CommandSender sender, String label, String[] args) {
        if (!this.requireAdmin(sender) || this.rejectDuringSetup(sender)) {
            return;
        }
        if (args.length < 3) {
            this.sendBotUsage(sender, label);
            return;
        }
        ArenaMatch match = this.game.match(args[2]);
        if (match == null) {
            sender.sendMessage(I18n.tr(sender, "minefootball.arena.error.notFound",
                    args[2], this.game.arenaHint(I18n.lang(sender))));
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "add" -> this.handleBotAdd(sender, label, args, match);
            case "remove" -> this.handleBotRemove(sender, label, args, match);
            case "clear" -> this.handleBotClear(sender, match);
            default -> this.sendBotUsage(sender, label);
        }
    }

    private void handleBotAdd(CommandSender sender, String label, String[] args, ArenaMatch match) {
        if (args.length < 4) {
            this.sendBotUsage(sender, label);
            return;
        }
        Team team = Team.parse(args[3]);
        if (team == null) {
            sender.sendMessage(I18n.tr(sender, "minefootball.command.error.unknownTeam", args[3]));
            return;
        }
        BotDifficulty difficulty = args.length >= 5 ? BotDifficulty.parse(args[4]) : BotDifficulty.NORMAL;
        if (difficulty == null) {
            sender.sendMessage(I18n.tr(sender, "minefootball.command.error.unknownDifficulty", args[4]));
            return;
        }
        int count = args.length >= 6 ? this.parseCount(args[5]) : 1;
        if (count <= 0) {
            sender.sendMessage(I18n.tr(sender, "minefootball.command.error.positiveBotCount"));
            return;
        }
        Text error = match.addBots(team, difficulty, count);
        if (error != null) {
            this.sendError(sender, error);
            return;
        }
        sender.sendMessage(I18n.tr(sender, "minefootball.command.bot.added",
                match.getArena().getName(), team, count, difficulty));
    }

    private void handleBotRemove(CommandSender sender, String label, String[] args, ArenaMatch match) {
        if (args.length < 4) {
            this.sendBotUsage(sender, label);
            return;
        }
        Team team = Team.parse(args[3]);
        if (team == null) {
            sender.sendMessage(I18n.tr(sender, "minefootball.command.error.unknownTeam", args[3]));
            return;
        }
        int count = args.length >= 5 ? this.parseCount(args[4]) : 1;
        if (count <= 0) {
            sender.sendMessage(I18n.tr(sender, "minefootball.command.error.positiveBotCount"));
            return;
        }
        Text error = match.removeBots(team, count);
        if (error != null) {
            this.sendError(sender, error);
            return;
        }
        sender.sendMessage(I18n.tr(sender, "minefootball.command.bot.removed",
                match.getArena().getName(), team, count));
    }

    private void handleBotClear(CommandSender sender, ArenaMatch match) {
        int count = match.totalBotCount();
        Text error = match.clearBots();
        if (error != null) {
            this.sendError(sender, error);
            return;
        }
        sender.sendMessage(I18n.tr(sender, "minefootball.command.bot.cleared",
                match.getArena().getName(), count));
    }

    private int parseCount(String raw) {
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private void sendBotUsage(CommandSender sender, String label) {
        sender.sendMessage(I18n.tr(sender, "minefootball.command.bot.usage.add", label));
        sender.sendMessage(I18n.tr(sender, "minefootball.command.bot.usage.remove", label));
        sender.sendMessage(I18n.tr(sender, "minefootball.command.bot.usage.clear", label));
    }

    private void handleSetup(CommandSender sender, String label, String[] args) {
        if (!this.requireAdmin(sender)) {
            return;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(I18n.tr(sender, "minefootball.command.setup.playerOnly"));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(I18n.tr(sender, "minefootball.command.usage.setup", label));
            return;
        }
        this.sendError(sender, this.game.startOrCancelSetup(player, args[1]));
    }

    private void handleSetCenter(CommandSender sender, String label, String[] args) {
        if (!this.requireAdmin(sender)) {
            return;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(I18n.tr(sender, "minefootball.command.setcenter.playerOnly"));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(I18n.tr(sender, "minefootball.command.usage.setcenter", label));
            return;
        }
        String error = this.game.setCenter(player, args[1]);
        if (error != null) {
            sender.sendMessage(error);
            return;
        }
        ArenaMatch match = this.game.match(args[1]);
        String name = match == null ? args[1] : match.getArena().getName();
        sender.sendMessage(I18n.tr(sender, "minefootball.command.setcenter.done",
                name, player.getLevel().getName()));
    }

    private void handleMode(CommandSender sender, String label, String[] args) {
        if (!this.requireAdmin(sender)) {
            return;
        }
        if (args.length < 3) {
            sender.sendMessage(I18n.tr(sender, "minefootball.command.usage.mode", label));
            return;
        }
        BallMode mode = BallMode.parse(args[2]);
        if (mode == null) {
            sender.sendMessage(I18n.tr(sender, "minefootball.command.error.unknownMode", args[2]));
            return;
        }
        ArenaMatch match = this.game.match(args[1]);
        if (match == null) {
            sender.sendMessage(I18n.tr(sender, "minefootball.arena.error.notFound",
                    args[1], this.game.arenaHint(I18n.lang(sender))));
            return;
        }
        String error = this.game.setMode(I18n.lang(sender), match.getArena().getId(), mode);
        if (error != null) {
            sender.sendMessage(error);
            return;
        }
        sender.sendMessage(I18n.tr(sender, "minefootball.command.mode.done",
                match.getArena().getName(), mode));
    }

    private void handleTest(CommandSender sender, String label, String[] args) {
        if (!this.requireAdmin(sender) || this.rejectDuringSetup(sender)) {
            return;
        }
        ArenaMatch match = this.resolveArena(sender, label, args);
        if (match == null) {
            return;
        }
        int seconds = args.length >= 3 ? this.parseCount(args[2]) : 60;
        if (seconds <= 0) {
            sender.sendMessage(I18n.tr(sender, "minefootball.command.error.positiveSeconds"));
            return;
        }
        Text error = match.startBotTest(seconds);
        if (error != null) {
            this.sendError(sender, error);
        } else {
            sender.sendMessage(I18n.tr(sender, "minefootball.command.test.started", seconds));
        }
    }

    private void handleReload(CommandSender sender) {
        if (!this.requireAdmin(sender)) {
            return;
        }
        String error = this.game.reload(I18n.lang(sender));
        if (error != null) {
            sender.sendMessage(error);
        } else {
            sender.sendMessage(I18n.tr(sender, "minefootball.command.reload.done"));
        }
    }

    private ArenaMatch resolveArena(CommandSender sender, String label, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(I18n.tr(sender, "minefootball.command.usage.arenaSub", label, args[0]));
            return null;
        }
        ArenaMatch match = this.game.match(args[1]);
        if (match == null) {
            sender.sendMessage(I18n.tr(sender, "minefootball.arena.error.notFound",
                    args[1], this.game.arenaHint(I18n.lang(sender))));
        }
        return match;
    }

    private boolean requireAdmin(CommandSender sender) {
        if (sender.hasPermission("minefootball.admin")) {
            return true;
        }
        sender.sendMessage(I18n.tr(sender, "minefootball.command.error.permission"));
        return false;
    }

    private boolean rejectDuringSetup(CommandSender sender) {
        if (this.game.getSetup() != null) {
            sender.sendMessage(I18n.tr(sender, "minefootball.setup.error.wait"));
            return true;
        }
        return false;
    }

    private void sendError(CommandSender sender, String error) {
        if (error != null) {
            sender.sendMessage(error);
        }
    }

    private void sendError(CommandSender sender, Text error) {
        if (error != null) {
            sender.sendMessage(I18n.tr(sender, error));
        }
    }

    private void sendHelp(CommandSender sender, String label) {
        sender.sendMessage(I18n.tr(sender, "minefootball.command.help.title"));
        sender.sendMessage(I18n.tr(sender, "minefootball.command.help.arenas", label));
        sender.sendMessage(I18n.tr(sender, "minefootball.command.help.join",
                label, ArenaMatch.MAX_TEAM_SIZE));
        sender.sendMessage(I18n.tr(sender, "minefootball.command.help.leave", label));
        sender.sendMessage(I18n.tr(sender, "minefootball.command.help.list", label));
        sender.sendMessage(I18n.tr(sender, "minefootball.command.help.status", label));
        sender.sendMessage(I18n.tr(sender, "minefootball.command.help.start", label));
        sender.sendMessage(I18n.tr(sender, "minefootball.command.help.stop", label));
        sender.sendMessage(I18n.tr(sender, "minefootball.command.help.botAdd", label));
        sender.sendMessage(I18n.tr(sender, "minefootball.command.help.botRemove", label));
        sender.sendMessage(I18n.tr(sender, "minefootball.command.help.botClear", label));
        sender.sendMessage(I18n.tr(sender, "minefootball.command.help.setup", label));
        sender.sendMessage(I18n.tr(sender, "minefootball.command.help.setcenter", label));
        sender.sendMessage(I18n.tr(sender, "minefootball.command.help.mode", label));
        sender.sendMessage(I18n.tr(sender, "minefootball.command.help.test", label));
        sender.sendMessage(I18n.tr(sender, "minefootball.command.help.reload", label));
        sender.sendMessage(I18n.tr(sender, "minefootball.command.help.arenaNote"));
    }
}
