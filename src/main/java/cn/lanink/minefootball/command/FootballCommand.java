package cn.lanink.minefootball.command;

import cn.lanink.minefootball.ai.BotDifficulty;
import cn.lanink.minefootball.game.match.ArenaMatch;
import cn.lanink.minefootball.game.ball.BallMode;
import cn.lanink.minefootball.game.GameManager;
import cn.lanink.minefootball.game.Team;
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
                CommandParameter.newEnum("目标", true, this.joinTargetEnum)
        });
        parameters.put("join-arena-team", new CommandParameter[]{
                subcommand("join"),
                CommandParameter.newEnum("球场", false, this.arenaEnum),
                CommandParameter.newEnum("队伍", false, TEAM_ENUM)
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
                CommandParameter.newEnum("球场", false, this.arenaEnum),
                CommandParameter.newEnum("玩法", false, MODE_ENUM)
        });
        parameters.put("test", new CommandParameter[]{
                subcommand("test"),
                CommandParameter.newEnum("球场", false, this.arenaEnum),
                CommandParameter.newType("秒数", true, CommandParamType.INT)
        });
        parameters.put("reload", new CommandParameter[]{subcommand("reload")});
    }

    private void putBotParameters(Map<String, CommandParameter[]> parameters) {
        parameters.put("bot-add", new CommandParameter[]{
                subcommand("bot"),
                botAction("add"),
                CommandParameter.newEnum("球场", false, this.arenaEnum),
                CommandParameter.newEnum("队伍", false, TEAM_ENUM),
                CommandParameter.newEnum("难度", true, DIFFICULTY_ENUM),
                CommandParameter.newType("数量", true, CommandParamType.INT)
        });
        parameters.put("bot-remove", new CommandParameter[]{
                subcommand("bot"),
                botAction("remove"),
                CommandParameter.newEnum("球场", false, this.arenaEnum),
                CommandParameter.newEnum("队伍", false, TEAM_ENUM),
                CommandParameter.newType("数量", true, CommandParamType.INT)
        });
        parameters.put("bot-clear", new CommandParameter[]{
                subcommand("bot"),
                botAction("clear"),
                CommandParameter.newEnum("球场", false, this.arenaEnum)
        });
    }

    private CommandParameter[] arenaCommand(String name) {
        return new CommandParameter[]{
                subcommand(name),
                CommandParameter.newEnum("球场", false, this.arenaEnum)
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
        return CommandParameter.newEnum("子命令", false,
                new CommandEnum("MineFootballSubCommand_" + name, name));
    }

    private static CommandParameter botAction(String action) {
        return CommandParameter.newEnum("操作", false,
                new CommandEnum("MineFootballBotAction_" + action, action));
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
            case "arenas", "arena" -> sender.sendMessage(this.game.arenasText());
            case "start" -> this.handleStart(sender, label, args);
            case "stop" -> this.handleStop(sender, label, args);
            case "bot" -> this.handleBot(sender, label, args);
            case "setup", "create" -> this.handleSetup(sender, label, args);
            case "setcenter" -> this.handleSetCenter(sender, label, args);
            case "mode" -> this.handleMode(sender, label, args);
            case "test" -> this.handleTest(sender, label, args);
            case "reload" -> this.handleReload(sender);
            default -> {
                sender.sendMessage("§c未知子命令：" + args[0]);
                this.sendHelp(sender, label);
            }
        }
        return true;
    }

    private void handleJoin(CommandSender sender, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§c只有玩家可以加入队伍");
            return;
        }
        if (args.length > 3) {
            sender.sendMessage("§e用法：/" + label + " join [球场] [red|blue]");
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
                sender.sendMessage("§c未知队伍：" + args[2] + "（可用：red / blue）");
                return;
            }
        }
        this.sendError(sender, this.game.join(player, arenaKey, team));
    }

    private void handleLeave(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§c只有玩家可以离开队伍");
            return;
        }
        this.sendError(sender, this.game.leave(player));
    }

    private void handleList(CommandSender sender, String label, String[] args) {
        ArenaMatch match = this.resolveArena(sender, label, args);
        if (match == null) {
            return;
        }
        sender.sendMessage("§e===== 球场 " + match.getArena().getName()
                + " §7(" + match.getArena().getId() + ") §e=====");
        sender.sendMessage(match.teamsText());
    }

    private void handleStatus(CommandSender sender, String label, String[] args) {
        ArenaMatch match = this.resolveArena(sender, label, args);
        if (match == null) {
            return;
        }
        sender.sendMessage(match.statusText());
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
            sender.sendMessage("§c找不到球场：" + args[2] + "（" + this.game.arenaHint() + "）");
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
            sender.sendMessage("§c未知队伍：" + args[3] + "（可用：red / blue）");
            return;
        }
        BotDifficulty difficulty = args.length >= 5 ? BotDifficulty.parse(args[4]) : BotDifficulty.NORMAL;
        if (difficulty == null) {
            sender.sendMessage("§c未知难度：" + args[4] + "（可用：easy / normal / hard）");
            return;
        }
        int count = args.length >= 6 ? this.parseCount(args[5]) : 1;
        if (count <= 0) {
            sender.sendMessage("§c机器人数量必须是正整数");
            return;
        }
        String error = match.addBots(team, difficulty, count);
        if (error != null) {
            sender.sendMessage(error);
            return;
        }
        sender.sendMessage("§a已向 " + match.getArena().getName() + " 的 " + team.coloredName()
                + "§a 添加 " + count + " 个机器人（难度：" + difficulty.getDisplayName() + "）");
    }

    private void handleBotRemove(CommandSender sender, String label, String[] args, ArenaMatch match) {
        if (args.length < 4) {
            this.sendBotUsage(sender, label);
            return;
        }
        Team team = Team.parse(args[3]);
        if (team == null) {
            sender.sendMessage("§c未知队伍：" + args[3] + "（可用：red / blue）");
            return;
        }
        int count = args.length >= 5 ? this.parseCount(args[4]) : 1;
        if (count <= 0) {
            sender.sendMessage("§c机器人数量必须是正整数");
            return;
        }
        String error = match.removeBots(team, count);
        if (error != null) {
            sender.sendMessage(error);
            return;
        }
        sender.sendMessage("§a已从 " + match.getArena().getName() + " 的 " + team.coloredName()
                + "§a 移除 " + count + " 个机器人");
    }

    private void handleBotClear(CommandSender sender, ArenaMatch match) {
        int count = match.totalBotCount();
        String error = match.clearBots();
        if (error != null) {
            sender.sendMessage(error);
            return;
        }
        sender.sendMessage("§a已清除 " + match.getArena().getName() + " 的 " + count + " 个机器人");
    }

    private int parseCount(String raw) {
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private void sendBotUsage(CommandSender sender, String label) {
        sender.sendMessage("§e用法：/" + label + " bot add <球场> <red|blue> [easy|normal|hard] [数量]");
        sender.sendMessage("§e或：/" + label + " bot remove <球场> <red|blue> [数量]");
        sender.sendMessage("§e或：/" + label + " bot clear <球场>");
    }

    private void handleSetup(CommandSender sender, String label, String[] args) {
        if (!this.requireAdmin(sender)) {
            return;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§c只有玩家可以执行球场可视化设置");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage("§e用法：/" + label + " setup <球场ID>");
            return;
        }
        this.sendError(sender, this.game.startOrCancelSetup(player, args[1]));
    }

    private void handleSetCenter(CommandSender sender, String label, String[] args) {
        if (!this.requireAdmin(sender)) {
            return;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§c只有玩家可以设置球场中心");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage("§e用法：/" + label + " setcenter <球场ID>");
            return;
        }
        String error = this.game.setCenter(player, args[1]);
        if (error != null) {
            sender.sendMessage(error);
            return;
        }
        ArenaMatch match = this.game.match(args[1]);
        String name = match == null ? args[1] : match.getArena().getName();
        sender.sendMessage("§a球场 " + name + " 中心已设置为当前位置（世界：" + player.getLevel().getName() + "）");
    }

    private void handleMode(CommandSender sender, String label, String[] args) {
        if (!this.requireAdmin(sender)) {
            return;
        }
        if (args.length < 3) {
            sender.sendMessage("§e用法：/" + label + " mode <球场> <kick|hand>");
            return;
        }
        BallMode mode = BallMode.parse(args[2]);
        if (mode == null) {
            sender.sendMessage("§c未知玩法模式：" + args[2] + "（可用：kick / hand）");
            return;
        }
        ArenaMatch match = this.game.match(args[1]);
        if (match == null) {
            sender.sendMessage("§c找不到球场：" + args[1] + "（" + this.game.arenaHint() + "）");
            return;
        }
        String error = this.game.setMode(match.getArena().getId(), mode);
        if (error != null) {
            sender.sendMessage(error);
            return;
        }
        sender.sendMessage("§a球场 " + match.getArena().getName() + " 的玩法模式已切换为 "
                + mode.getDisplayName());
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
            sender.sendMessage("§c测试时长必须是正整数（秒）");
            return;
        }
        String error = match.startBotTest(seconds);
        if (error != null) {
            sender.sendMessage(error);
        } else {
            sender.sendMessage("§a机器人测试比赛已开始（" + seconds + " 秒）");
        }
    }

    private void handleReload(CommandSender sender) {
        if (!this.requireAdmin(sender)) {
            return;
        }
        String error = this.game.reload();
        if (error != null) {
            sender.sendMessage(error);
        } else {
            sender.sendMessage("§aMineFootball 配置已重新加载");
        }
    }

    private ArenaMatch resolveArena(CommandSender sender, String label, String[] args) {
        if (args.length < 2) {
            sender.sendMessage("§e用法：/" + label + " " + args[0] + " <球场>");
            return null;
        }
        ArenaMatch match = this.game.match(args[1]);
        if (match == null) {
            sender.sendMessage("§c找不到球场：" + args[1] + "（" + this.game.arenaHint() + "）");
        }
        return match;
    }

    private boolean requireAdmin(CommandSender sender) {
        if (sender.hasPermission("minefootball.admin")) {
            return true;
        }
        sender.sendMessage("§c你没有权限执行此命令");
        return false;
    }

    private boolean rejectDuringSetup(CommandSender sender) {
        if (this.game.getSetup() != null) {
            sender.sendMessage("§c管理员正在编辑球场，请等待设置完成或取消");
            return true;
        }
        return false;
    }

    private void sendError(CommandSender sender, String error) {
        if (error != null) {
            sender.sendMessage(error);
        }
    }

    private void sendHelp(CommandSender sender, String label) {
        sender.sendMessage("§e===== 足球游戏指令 =====");
        sender.sendMessage("§f/" + label + " arenas §7- 查看所有球场与状态");
        sender.sendMessage("§f/" + label + " join [球场] [red|blue] §7- 加入球场队伍，省略球场或队伍时随机（每队最多 "
                + ArenaMatch.MAX_TEAM_SIZE + " 人，满员后自动倒计时开始）");
        sender.sendMessage("§f/" + label + " leave §7- 离开当前球场队伍");
        sender.sendMessage("§f/" + label + " list <球场> §7- 查看该球场两队成员");
        sender.sendMessage("§f/" + label + " status <球场> §7- 查看该球场状态与比分");
        sender.sendMessage("§f/" + label + " start <球场> §7- 开始该球场比赛（管理员）");
        sender.sendMessage("§f/" + label + " stop <球场> §7- 终止该球场比赛（管理员）");
        sender.sendMessage("§f/" + label + " bot add <球场> <red|blue> [easy|normal|hard] [数量] §7- 添加机器人（管理员）");
        sender.sendMessage("§f/" + label + " bot remove <球场> <red|blue> [数量] §7- 移除机器人（管理员）");
        sender.sendMessage("§f/" + label + " bot clear <球场> §7- 清除该球场所有机器人（管理员）");
        sender.sendMessage("§f/" + label + " setup <球场ID> §7- 可视化创建/编辑球场区域（管理员）");
        sender.sendMessage("§f/" + label + " setcenter <球场ID> §7- 将球场中心设为当前位置（管理员）");
        sender.sendMessage("§f/" + label + " mode <球场> <kick|hand> §7- 切换球场玩法模式（管理员）");
        sender.sendMessage("§f/" + label + " test <球场> [秒数] §7- 开始机器人对打测试（管理员）");
        sender.sendMessage("§f/" + label + " reload §7- 重载配置（管理员）");
        sender.sendMessage("§7<球场> 可填写球场 ID 或配置中的显示名称");
    }
}
