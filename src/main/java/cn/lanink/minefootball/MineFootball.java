package cn.lanink.minefootball;

import cn.lanink.minefootball.command.FootballCommand;
import cn.lanink.minefootball.entity.FootballEntity;
import cn.lanink.minefootball.entity.GoalEntity;
import cn.lanink.minefootball.game.GameManager;
import cn.lanink.minefootball.game.PlayerStateStore;
import cn.lanink.minefootball.lang.I18n;
import cn.lanink.minefootball.listener.ArenaProtectionListener;
import cn.lanink.minefootball.listener.MatchListener;
import cn.lanink.minefootball.listener.SetupListener;
import cn.nukkit.command.PluginCommand;
import cn.nukkit.command.PluginIdentifiableCommand;
import cn.nukkit.entity.custom.EntityManager;
import cn.nukkit.entity.data.property.EntityProperty;
import cn.nukkit.entity.data.property.FloatEntityProperty;
import cn.nukkit.permission.Permission;
import cn.nukkit.plugin.PluginBase;

public final class MineFootball extends PluginBase {
    private GameManager gameManager;
    private PlayerStateStore playerStates;

    public PlayerStateStore getPlayerStates() {
        return this.playerStates;
    }

    @Override
    public void onLoad() {
        I18n.register(this);
        EntityProperty.register(FootballEntity.DEF.getIdentifier(),
                new FloatEntityProperty(FootballEntity.PROPERTY_ROLL_ANGLE,
                        0.0f, 180.0f, -180.0f));
        EntityProperty.register(FootballEntity.DEF.getIdentifier(),
                new FloatEntityProperty(FootballEntity.PROPERTY_ROLL_DIRECTION,
                        0.0f, 180.0f, -180.0f));
        EntityProperty.register(FootballEntity.DEF.getIdentifier(),
                new FloatEntityProperty(FootballEntity.PROPERTY_ROLL_BANK,
                        0.0f, 180.0f, -180.0f));
        EntityProperty.register(FootballEntity.DEF.getIdentifier(),
                new FloatEntityProperty(FootballEntity.PROPERTY_SCALE,
                        1.0f, 6.0f, 0.25f));
        EntityProperty.register(GoalEntity.DEF.getIdentifier(),
                new FloatEntityProperty(GoalEntity.PROPERTY_WIDTH_SCALE,
                        1.0f, GoalEntity.MAX_SCALE, 0.0f));
        EntityProperty.register(GoalEntity.DEF.getIdentifier(),
                new FloatEntityProperty(GoalEntity.PROPERTY_HEIGHT_SCALE,
                        1.0f, GoalEntity.MAX_SCALE, 0.0f));
        EntityProperty.register(GoalEntity.DEF.getIdentifier(),
                new FloatEntityProperty(GoalEntity.PROPERTY_TEAM,
                        0.0f, 1.0f, 0.0f));
        EntityManager.get().registerDefinition(FootballEntity.DEF);
        EntityManager.get().registerDefinition(GoalEntity.DEF);
    }

    @Override
    public void onEnable() {
        this.saveDefaultConfig();
        this.playerStates = new PlayerStateStore(this);
        this.gameManager = new GameManager(this);
        this.gameManager.loadConfig();

        this.getServer().getPluginManager().registerEvents(
                new MatchListener(this.gameManager, this.playerStates), this);
        this.getServer().getPluginManager().registerEvents(new SetupListener(this.gameManager), this);
        this.getServer().getPluginManager().registerEvents(
                new ArenaProtectionListener(this.gameManager), this);

        PluginIdentifiableCommand command = this.getCommand("football");
        if (command instanceof PluginCommand<?> pluginCommand) {
            pluginCommand.setDescription(I18n.server("minefootball.command.description"));
            FootballCommand executor = new FootballCommand(this.gameManager);
            pluginCommand.setExecutor(executor);
            executor.applyCommandParameters(pluginCommand);
            this.gameManager.setArenasChangedListener(executor::updateArenaEnums);
        }
        Permission commandPermission = this.getServer().getPluginManager().getPermission("minefootball.command");
        if (commandPermission != null) {
            commandPermission.setDescription(I18n.server("minefootball.permission.command"));
        }
        Permission adminPermission = this.getServer().getPluginManager().getPermission("minefootball.admin");
        if (adminPermission != null) {
            adminPermission.setDescription(I18n.server("minefootball.permission.admin"));
        }
        this.getServer().getScheduler().scheduleRepeatingTask(this, this.gameManager::tick, 1);

        this.getLogger().info(I18n.server("minefootball.log.enabled"));
    }

    @Override
    public void onDisable() {
        if (this.gameManager != null) {
            this.gameManager.shutdown();
        }
    }
}
