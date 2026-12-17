package cn.lanink.minefootball.game.match;

import cn.nukkit.item.Item;
import cn.nukkit.nbt.tag.CompoundTag;

/**
 * 比赛中发给真人玩家的主动技能物品。物品不消耗，每个技能单独计算冷却。
 */
public enum SkillType {
    SPRINT(Item.FEATHER, "§b疾跑", 12),
    TACKLE(Item.SLIME_BALL, "§e滑铲", 7),
    POWER_SHOT(Item.BLAZE_ROD, "§c劲射", 10),
    LOB_SHOT(Item.RABBIT_FOOT, "§d挑射", 8);

    private static final String SKILL_TAG = "MineFootballSkill";

    private final int itemId;
    private final String displayName;
    private final int cooldownSeconds;

    SkillType(int itemId, String displayName, int cooldownSeconds) {
        this.itemId = itemId;
        this.displayName = displayName;
        this.cooldownSeconds = cooldownSeconds;
    }

    public String getDisplayName() {
        return this.displayName;
    }

    public int getCooldownTicks() {
        return this.cooldownSeconds * 20;
    }

    /**
     * 是否依赖直接给足球施加冲量（手打模式下不提供）。
     */
    public boolean usesBall() {
        return this == POWER_SHOT || this == LOB_SHOT;
    }

    public Item createItem() {
        Item item = Item.get(this.itemId);
        item.setCustomName(this.displayName);
        item.setLore(this.description(), "§7冷却：" + this.cooldownSeconds + " 秒", "§8不消耗 · 独立冷却");
        CompoundTag tag = item.getOrCreateNamedTag();
        tag.putString(SKILL_TAG, this.name());
        item.setNamedTag(tag);
        item.setItemLockMode(Item.ItemLockMode.LOCK_IN_SLOT);
        return item;
    }

    public static SkillType fromItem(Item item) {
        if (item == null || !item.hasCompoundTag()) {
            return null;
        }
        String value = item.getNamedTag().getString(SKILL_TAG);
        for (SkillType skill : values()) {
            if (skill.name().equals(value)) {
                return skill;
            }
        }
        return null;
    }

    private String description() {
        return switch (this) {
            case SPRINT -> "§7右键：3 秒内移速提升 50%";
            case TACKLE -> "§7右键：落地时向前快速滑铲";
            case POWER_SHOT -> "§7手持后碰到足球：自动劲射";
            case LOB_SHOT -> "§7手持后碰到足球：自动挑向空中";
        };
    }
}
