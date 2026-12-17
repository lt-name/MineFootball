package cn.lanink.minefootball.game.match;

import cn.nukkit.utils.Config;

/**
 * 所有球场共用的比赛规则配置（match.*）。
 */
public record MatchRules(int durationSeconds, int scoreLimit, int goalPauseSeconds,
                   boolean resetPlayersOnGoal, int startCountdownSeconds) {

    public static MatchRules fromConfig(Config config) {
        return new MatchRules(
                Math.max(0, config.getInt("match.duration-seconds", 300)),
                Math.max(0, config.getInt("match.score-limit", 0)),
                Math.max(0, config.getInt("match.goal-pause-seconds", 3)),
                config.getBoolean("match.reset-players-on-goal", true),
                Math.max(1, config.getInt("match.start-countdown-seconds", 10)));
    }
}
