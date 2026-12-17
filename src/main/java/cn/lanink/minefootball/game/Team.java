package cn.lanink.minefootball.game;

import java.util.Locale;

public enum Team {
    RED("红队", "§c", 1),
    BLUE("蓝队", "§b", -1);

    private final String displayName;
    private final String color;
    private final int attackSign;

    Team(String displayName, String color, int attackSign) {
        this.displayName = displayName;
        this.color = color;
        this.attackSign = attackSign;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String coloredName() {
        return color + displayName + "§r";
    }

    public String getColorCode() {
        return color;
    }

    /**
     * +1 表示沿球场长轴正方向进攻，-1 表示沿长轴负方向进攻。
     */
    public int getAttackSign() {
        return attackSign;
    }

    public static Team parse(String input) {
        return switch (input.toLowerCase(Locale.ROOT)) {
            case "red", "r", "红", "红队" -> RED;
            case "blue", "b", "蓝", "蓝队" -> BLUE;
            default -> null;
        };
    }
}
