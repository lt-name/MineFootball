package cn.lanink.minefootball.listener;

import cn.lanink.minefootball.game.GameManager;
import cn.lanink.minefootball.lang.I18n;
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
        this.protect(event.getPlayer(), event.getBlock(), event, "minefootball.protect.place");
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        this.protect(event.getPlayer(), event.getBlock(), event, "minefootball.protect.break");
    }

    private void protect(Player player, Block block, Cancellable event, String messageKey) {
        if (player == null || player.hasPermission("minefootball.admin")) {
            return;
        }
        if (this.game.isArenaProtectedBlock(block.getLevel().getName(),
                block.getFloorX(), block.getFloorZ())) {
            event.setCancelled(true);
            player.sendMessage(I18n.tr(player, messageKey));
        }
    }
}
