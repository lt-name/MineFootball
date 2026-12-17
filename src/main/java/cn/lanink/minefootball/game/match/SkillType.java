package cn.lanink.minefootball.game.match;

import cn.lanink.minefootball.lang.I18n;
import cn.lanink.minefootball.lang.Localizable;
import cn.nukkit.item.Item;
import cn.nukkit.lang.LangCode;
import cn.nukkit.nbt.tag.CompoundTag;

import java.util.Locale;

/**
 * 比赛中发给真人玩家的主动技能物品。物品不消耗，每个技能单独计算冷却。
 */
public enum SkillType implements Localizable {
    SPRINT(Item.FEATHER, 12),
    TACKLE(Item.SLIME_BALL, 7),
    POWER_SHOT(Item.BLAZE_ROD, 10),
    LOB_SHOT(Item.RABBIT_FOOT, 8);

    private static final String SKILL_TAG = "MineFootballSkill";

    private final int itemId;
    private final int cooldownSeconds;

    SkillType(int itemId, int cooldownSeconds) {
        this.itemId = itemId;
        this.cooldownSeconds = cooldownSeconds;
    }

    @Override
    public String displayName(LangCode lang) {
        return I18n.tr(lang, "minefootball.skill." + this.name().toLowerCase(Locale.ROOT));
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

    public Item createItem(LangCode lang) {
        return this.buildItem(this.displayName(lang),
                this.description(lang),
                I18n.tr(lang, "minefootball.skill.lore.cooldown", this.cooldownSeconds),
                I18n.tr(lang, "minefootball.skill.lore.info"));
    }

    Item buildItem(String name, String... lore) {
        Item item = Item.get(this.itemId);
        item.setCustomName(name);
        item.setLore(lore);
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

    private String description(LangCode lang) {
        return I18n.tr(lang, "minefootball.skill." + this.name().toLowerCase(Locale.ROOT) + ".desc");
    }
}
