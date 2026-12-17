package cn.lanink.minefootball.listener;

import cn.lanink.minefootball.game.arena.ArenaSetup;
import cn.lanink.minefootball.game.GameManager;
import cn.nukkit.Player;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.block.BlockBreakEvent;
import cn.nukkit.event.block.BlockPlaceEvent;
import cn.nukkit.event.inventory.InventoryClickEvent;
import cn.nukkit.event.player.PlayerDropItemEvent;
import cn.nukkit.event.player.PlayerInteractEvent;
import cn.nukkit.event.player.PlayerQuitEvent;

public final class SetupListener implements Listener {
    private final GameManager game;

    public SetupListener(GameManager game) {
        this.game = game;
    }

    private ArenaSetup setupOf(Player player) {
        if (player == null) {
            return null;
        }
        ArenaSetup setup = this.game.getSetup();
        if (setup != null && setup.isOwner(player)) {
            return setup;
        }
        return null;
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        ArenaSetup setup = this.setupOf(event.getPlayer());
        if (setup != null) {
            setup.handlePlace(event);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        ArenaSetup setup = this.setupOf(event.getPlayer());
        if (setup != null) {
            setup.handleBreak(event);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        ArenaSetup setup = this.setupOf(event.getPlayer());
        if (setup != null) {
            setup.handleInteract(event);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (this.setupOf(event.getPlayer()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDropItem(PlayerDropItemEvent event) {
        if (this.setupOf(event.getPlayer()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        ArenaSetup setup = this.setupOf(event.getPlayer());
        if (setup != null) {
            setup.cancel(null);
        }
    }
}
