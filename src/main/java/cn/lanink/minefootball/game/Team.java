package cn.lanink.minefootball.game;

import cn.lanink.minefootball.lang.I18n;
import cn.lanink.minefootball.lang.Localizable;
import cn.nukkit.lang.LangCode;

import java.util.Locale;

public enum Team implements Localizable {
    RED("§c", 1),
    BLUE("§b", -1);

    private final String color;
    private final int attackSign;

    Team(String color, int attackSign) {
        this.color = color;
        this.attackSign = attackSign;
    }

    @Override
    public String displayName(LangCode lang) {
        return this.coloredName(lang);
    }

    public String coloredName(LangCode lang) {
        return this.color + I18n.tr(lang, "minefootball.team." + this.name().toLowerCase(Locale.ROOT)) + "§r";
    }

    public String getColorCode() {
        return this.color;
    }

    /**
     * +1 表示沿球场长轴正方向进攻，-1 表示沿长轴负方向进攻。
     */
    public int getAttackSign() {
        return this.attackSign;
    }

    public static Team parse(String input) {
        return switch (input.toLowerCase(Locale.ROOT)) {
            case "red", "r", "红", "红队" -> RED;
            case "blue", "b", "蓝", "蓝队" -> BLUE;
            default -> null;
        };
    }
}
