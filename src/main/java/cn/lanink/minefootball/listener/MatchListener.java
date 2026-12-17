package cn.lanink.minefootball.listener;

import cn.lanink.minefootball.game.match.ArenaMatch;
import cn.lanink.minefootball.game.GameManager;
import cn.lanink.minefootball.game.PlayerStateStore;
import cn.lanink.minefootball.game.match.SkillType;
import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.EventPriority;
import cn.nukkit.event.Listener;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.event.player.PlayerFoodLevelChangeEvent;
import cn.nukkit.event.player.PlayerDropItemEvent;
import cn.nukkit.event.player.PlayerInteractEvent;
import cn.nukkit.event.player.PlayerJoinEvent;
import cn.nukkit.event.player.PlayerMoveEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.event.player.PlayerTeleportEvent;
import cn.nukkit.level.Level;

public final class MatchListener implements Listener {
    private final GameManager game;
    private final PlayerStateStore playerStates;

    public MatchListener(GameManager game, PlayerStateStore playerStates) {
        this.game = game;
        this.playerStates = playerStates;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (player != null) {
            this.playerStates.restore(player);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        this.game.handleQuit(event.getPlayer());
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        Entity damager = event instanceof EntityDamageByEntityEvent byEntity ? byEntity.getDamager() : null;
        if (this.game.shouldCancelDamage(event.getEntity(), damager)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (player == null || player.isSpectator()) {
            return;
        }
        if (this.game.blocksGoalFrame(player, event.getFrom(), event.getTo())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        if (player == null) {
            return;
        }
        Level from = event.getFrom().getLevel();
        Level to = event.getTo().getLevel();
        if (from == null || to == null || from.getName().equals(to.getName())) {
            return;
        }
        ArenaMatch match = this.game.matchOf(player);
        if (match != null && !match.getArena().getWorldName().equals(to.getName())) {
            match.leave(player, false);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (player == null) {
            return;
        }
        ArenaMatch match = this.game.matchOf(player);
        if (match != null && match.useWaitingExitItem(player, event.getItem())) {
            event.setCancelled(true);
            return;
        }
        if (event.getAction() != PlayerInteractEvent.Action.RIGHT_CLICK_AIR
                && event.getAction() != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (match != null && match.useSkill(player, event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        ArenaMatch match = this.game.matchOf(event.getPlayer());
        if (match != null && (SkillType.fromItem(event.getItem()) != null
                || match.isWaitingExitItem(event.getItem()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFoodLevelChange(PlayerFoodLevelChangeEvent event) {
        Player player = event.getPlayer();
        if (player == null || this.game.matchOf(player) == null) {
            return;
        }
        int maxFood = player.getFoodData().getMaxLevel();
        if (event.getFoodLevel() >= maxFood && event.getFoodSaturationLevel() >= maxFood) {
            return;
        }
        event.setFoodLevel(maxFood);
        event.setFoodSaturationLevel(maxFood);
    }
}
