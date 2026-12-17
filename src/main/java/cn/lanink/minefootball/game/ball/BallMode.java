package cn.lanink.minefootball.game.ball;

import cn.lanink.minefootball.lang.I18n;
import cn.lanink.minefootball.lang.Localizable;
import cn.nukkit.lang.LangCode;

import java.util.Locale;

/**
 * 球场玩法模式：决定球的大小、撞墙反弹系数以及移动方式。
 * KICK 为触碰踢球，HAND 为左键攻击击球。
 */
public enum BallMode implements Localizable {
    KICK("kick", BallPhysics.DIAMETER, BallPhysics.BOUNCE, true),
    HAND("hand", BallPhysics.HAND_DIAMETER, BallPhysics.HAND_BOUNCE, false);

    private final String configName;
    private final double diameter;
    private final double bounce;
    private final boolean kicksOnContact;

    BallMode(String configName, double diameter, double bounce, boolean kicksOnContact) {
        this.configName = configName;
        this.diameter = diameter;
        this.bounce = bounce;
        this.kicksOnContact = kicksOnContact;
    }

    public String getConfigName() {
        return this.configName;
    }

    @Override
    public String displayName(LangCode lang) {
        return I18n.tr(lang, "minefootball.mode." + this.configName);
    }

    public double getDiameter() {
        return this.diameter;
    }

    public double getRadius() {
        return this.diameter / 2.0;
    }

    public double getBounce() {
        return this.bounce;
    }

    public boolean kicksOnContact() {
        return this.kicksOnContact;
    }

    public boolean isHand() {
        return this == HAND;
    }

    public static BallMode parse(String input) {
        if (input == null) {
            return null;
        }
        return switch (input.trim().toLowerCase(Locale.ROOT)) {
            case "kick", "football", "soccer", "踢", "踢球" -> KICK;
            case "hand", "handball", "hit", "punch", "手", "手打", "手球" -> HAND;
            default -> null;
        };
    }
}
