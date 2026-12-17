package cn.lanink.minefootball.game.match;
import cn.lanink.minefootball.game.Team;

import cn.nukkit.entity.EntityHumanType;
import cn.nukkit.item.Item;
import cn.nukkit.item.ItemColorArmor;
import cn.nukkit.utils.DyeColor;

/**
 * 给参赛者装备队伍配色的染色皮革护甲，便于在场上区分双方。
 */
final class TeamArmor {
    private TeamArmor() {
    }

    static void equip(EntityHumanType human, Team team) {
        human.getInventory().setArmorContents(create(team));
    }

    private static Item[] create(Team team) {
        DyeColor color = team == Team.RED ? DyeColor.RED : DyeColor.BLUE;
        return new Item[]{
                colored(Item.LEATHER_CAP, color),
                colored(Item.LEATHER_TUNIC, color),
                colored(Item.LEATHER_PANTS, color),
                colored(Item.LEATHER_BOOTS, color)
        };
    }

    private static Item colored(int itemId, DyeColor color) {
        return ((ItemColorArmor) Item.get(itemId)).setColor(color);
    }
}
