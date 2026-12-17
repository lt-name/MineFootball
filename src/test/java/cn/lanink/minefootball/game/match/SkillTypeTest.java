package cn.lanink.minefootball.game.match;

import cn.nukkit.block.Block;
import cn.nukkit.item.Item;
import cn.nukkit.item.RuntimeItems;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class SkillTypeTest {
    @BeforeClass
    public static void initItems() {
        Block.init();
        RuntimeItems.init();
        Item.init();
    }

    @Test
    public void skillItemsRetainTheirIdentityWhenCloned() {
        Set<SkillType> identified = new HashSet<>();
        for (SkillType skill : SkillType.values()) {
            Item item = skill.buildItem(skill.name());
            assertEquals(skill, SkillType.fromItem(item));
            assertEquals(skill, SkillType.fromItem(item.clone()));
            assertEquals(Item.ItemLockMode.LOCK_IN_SLOT, item.getItemLockMode());
            identified.add(SkillType.fromItem(item));
        }
        assertEquals(SkillType.values().length, identified.size());
    }

    @Test
    public void ordinaryItemsDoNotActivateSkills() {
        assertNull(SkillType.fromItem(Item.get(Item.FEATHER)));
        assertNull(SkillType.fromItem(Item.AIR_ITEM));
        assertNull(SkillType.fromItem(null));
    }
}
