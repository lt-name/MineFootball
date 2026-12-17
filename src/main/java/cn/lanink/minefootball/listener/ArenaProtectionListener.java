package cn.lanink.minefootball.listener;

import cn.lanink.minefootball.game.GameManager;
import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.event.Cancellable;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.block.BlockBreakEvent;
import cn.nukkit.event.block.BlockPlaceEvent;

public final class ArenaProtectionListener implements Listener {
    private final GameManager game;

    public ArenaProtectionListener(GameManager game) {
        this.game = game;
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        this.protect(event.getPlayer(), event.getBlock(), event, "§c球场范围内禁止放置方块");
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        this.protect(event.getPlayer(), event.getBlock(), event, "§c球场范围内禁止破坏方块");
    }

    private void protect(Player player, Block block, Cancellable event, String message) {
        if (player == null || player.hasPermission("minefootball.admin")) {
            return;
        }
        if (this.game.isArenaProtectedBlock(block.getLevel().getName(),
                block.getFloorX(), block.getFloorZ())) {
            event.setCancelled(true);
            player.sendMessage(message);
        }
    }
}
