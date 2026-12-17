package cn.lanink.minefootball.game.ball;

/**
 * 足球实体模拟与 AI 预测共用的物理常量，避免两处参数漂移。
 */
public final class BallPhysics {
    public static final float DIAMETER = 1.0f;
    public static final float HAND_DIAMETER = 3.6f;
    public static final double RADIUS = DIAMETER / 2.0;
    public static final double HAND_BOUNCE = 0.75;

    public static final double TICK_SECONDS = 0.05;
    public static final double GRAVITY = 22.0;
    public static final double BOUNCE = 0.55;
    public static final double GROUND_DRAG = 0.35;
    public static final double ROLLING_RESISTANCE = 0.5;
    public static final double AIR_DRAG = 0.05;
    public static final double MAX_HORIZONTAL_SPEED = 26.0;
    public static final double MAX_VERTICAL_SPEED = 16.0;
    public static final double MIN_BOUNCE_SPEED = 0.7;
    public static final double MAX_SUBSTEP_DISTANCE = 0.2;
    public static final int MAX_SUBSTEPS = 8;

    public static final double HAND_HIT_SPEED = 6.0;
    public static final double HAND_HIT_LIFT = 2.25;
    public static final double HAND_LOOK_LIFT = 3.0;

    private BallPhysics() {
    }
}
