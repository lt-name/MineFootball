package cn.lanink.minefootball.ai;

import java.util.Locale;

/**
 * 三档机器人难度：只改变决策频率、移动速度与瞄准精度，不突破玩家正常奔跑速度。
 */
public enum BotDifficulty {
    EASY("简单", 10, 0.75, 18.0, 0.0),
    NORMAL("普通", 4, 0.90, 8.0, 0.8),
    HARD("困难", 2, 1.00, 3.0, 2.0);

    /**
     * 普通 Minecraft 玩家奔跑速度上限，实际取值以服务端体感校准为准。
     */
    public static final double PLAYER_SPRINT_SPEED = 5.6;

    private final String displayName;
    private final int decisionIntervalTicks;
    private final double speedFactor;
    private final double aimErrorDegrees;
    private final double predictionSeconds;

    BotDifficulty(String displayName, int decisionIntervalTicks, double speedFactor,
                  double aimErrorDegrees, double predictionSeconds) {
        this.displayName = displayName;
        this.decisionIntervalTicks = decisionIntervalTicks;
        this.speedFactor = speedFactor;
        this.aimErrorDegrees = aimErrorDegrees;
        this.predictionSeconds = predictionSeconds;
    }

    public String getDisplayName() {
        return this.displayName;
    }

    public int getDecisionIntervalTicks() {
        return this.decisionIntervalTicks;
    }

    public double maxSpeed() {
        return PLAYER_SPRINT_SPEED * this.speedFactor;
    }

    public double getAimErrorDegrees() {
        return this.aimErrorDegrees;
    }

    public double getPredictionSeconds() {
        return this.predictionSeconds;
    }

    public static BotDifficulty parse(String input) {
        if (input == null) {
            return null;
        }
        return switch (input.toLowerCase(Locale.ROOT)) {
            case "easy", "e", "简单" -> EASY;
            case "normal", "n", "普通" -> NORMAL;
            case "hard", "h", "困难" -> HARD;
            default -> null;
        };
    }
}
