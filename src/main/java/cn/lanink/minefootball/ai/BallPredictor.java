package cn.lanink.minefootball.ai;

import cn.lanink.minefootball.game.arena.Arena;
import cn.lanink.minefootball.game.ball.BallMode;
import cn.lanink.minefootball.game.ball.BallPhysics;
import cn.nukkit.math.Vector3;

/**
 * 在球场平面上按现有足球阻尼与反弹参数预测可拦截点。
 * 只用于选位，不驱动真实球物理。
 */
public final class BallPredictor {
    private static final double STEP_SECONDS = 0.05;
    private static final double MIN_MOVING_SPEED = 0.2;
    private static final double GOAL_MOUTH_ACROSS_SLACK = 0.01;

    private final Arena arena;
    private final BallMode mode;
    private final Vector3 ballPosition;
    private final Vector3 ballVelocity;

    public BallPredictor(Arena arena, Vector3 ballPosition, Vector3 ballVelocity) {
        this.arena = arena;
        this.mode = arena.getMode();
        this.ballPosition = ballPosition;
        this.ballVelocity = ballVelocity;
    }

    public Vector3 intercept(Vector3 from, double botSpeed, double maxSeconds) {
        if (maxSeconds <= 0 || botSpeed <= 0 || this.isStationary()) {
            return this.ballPosition;
        }
        double along = this.arena.alongOf(this.ballPosition.x, this.ballPosition.z);
        double across = this.arena.acrossOf(this.ballPosition.x, this.ballPosition.z);
        double vAlong = this.arena.alongVelocity(this.ballVelocity.x, this.ballVelocity.z);
        double vAcross = this.arena.acrossVelocity(this.ballVelocity.x, this.ballVelocity.z);

        int steps = Math.max(1, (int) Math.ceil(maxSeconds / STEP_SECONDS));
        Vector3 predicted = this.ballPosition;
        for (int i = 1; i <= steps; i++) {
            double[] next = this.step(along, across, vAlong, vAcross);
            along = next[0];
            across = next[1];
            vAlong = next[2];
            vAcross = next[3];
            predicted = new Vector3(
                    this.arena.worldX(along, across),
                    this.ballPosition.y,
                    this.arena.worldZ(along, across));
            double time = i * STEP_SECONDS;
            double arrival = planarDistance(from, predicted) / botSpeed;
            if (arrival <= time + STEP_SECONDS * 0.5) {
                return predicted;
            }
            if (this.isInsideGoal(along, across)) {
                break;
            }
        }
        return predicted;
    }

    /**
     * 预测球是否会进入指定球门（side 与 Arena.goalPosition 一致），返回穿过门线时的球位置；
     * 球未朝该球门运动、在时间内未到门线或最终偏出门框时返回 null。
     */
    public Vector3 goalLineCrossing(int side, double maxSeconds) {
        if (maxSeconds <= 0 || this.isStationary()) {
            return null;
        }
        double along = this.arena.alongOf(this.ballPosition.x, this.ballPosition.z);
        double across = this.arena.acrossOf(this.ballPosition.x, this.ballPosition.z);
        double vAlong = this.arena.alongVelocity(this.ballVelocity.x, this.ballVelocity.z);
        double vAcross = this.arena.acrossVelocity(this.ballVelocity.x, this.ballVelocity.z);
        if ((side > 0 && vAlong <= 0.2) || (side < 0 && vAlong >= -0.2)) {
            return null;
        }
        double goalAlong = this.arena.goalAlong(side);
        int steps = Math.max(1, (int) Math.ceil(maxSeconds / STEP_SECONDS));
        for (int i = 1; i <= steps; i++) {
            double previousAlong = along;
            double previousAcross = across;
            double[] next = this.step(along, across, vAlong, vAcross);
            along = next[0];
            across = next[1];
            vAlong = next[2];
            vAcross = next[3];
            boolean crossed = side > 0 ? along >= goalAlong : along <= goalAlong;
            if (crossed) {
                double delta = along - previousAlong;
                double fraction = Math.abs(delta) < 1e-9
                        ? 0.0
                        : (goalAlong - previousAlong) / delta;
                double crossingAcross = previousAcross + (across - previousAcross) * clamp(fraction, 0.0, 1.0);
                if (!this.inGoalMouth(side, crossingAcross)) {
                    return null;
                }
                return new Vector3(
                        this.arena.worldX(goalAlong, crossingAcross),
                        this.ballPosition.y,
                        this.arena.worldZ(goalAlong, crossingAcross));
            }
        }
        return null;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private boolean isStationary() {
        return Math.hypot(this.ballVelocity.x, this.ballVelocity.z) < MIN_MOVING_SPEED;
    }

    private double[] step(double along, double across, double vAlong, double vAcross) {
        double dt = STEP_SECONDS;
        double factor = Math.exp(-BallPhysics.GROUND_DRAG * dt);
        vAlong *= factor;
        vAcross *= factor;
        double speed = Math.hypot(vAlong, vAcross);
        if (speed > 0) {
            double reduced = Math.max(0, speed - BallPhysics.ROLLING_RESISTANCE * dt);
            double scale = reduced / speed;
            vAlong *= scale;
            vAcross *= scale;
        }
        along += vAlong * dt;
        across += vAcross * dt;

        double maxAcross = this.arena.getHalfWidth() - this.mode.getRadius();
        if (Math.abs(across) > maxAcross) {
            across = Math.copySign(maxAcross, across);
            vAcross = -vAcross * this.mode.getBounce();
        }
        double maxAlong = this.arena.getHalfLength() - this.mode.getRadius();
        if (along > maxAlong && !this.inGoalMouth(1, across)) {
            along = maxAlong;
            vAlong = -vAlong * this.mode.getBounce();
        } else if (along < -maxAlong && !this.inGoalMouth(-1, across)) {
            along = -maxAlong;
            vAlong = -vAlong * this.mode.getBounce();
        }
        return new double[]{along, across, vAlong, vAcross};
    }

    private boolean inGoalMouth(int side, double across) {
        double goalAcross = this.arena.acrossOf(
                this.arena.goalPosition(side).x, this.arena.goalPosition(side).z);
        return Math.abs(across - goalAcross) <= this.arena.getGoalWidth() / 2.0 - this.mode.getRadius()
                + GOAL_MOUTH_ACROSS_SLACK;
    }

    private boolean isInsideGoal(double along, double across) {
        if (this.inGoalMouth(1, across) && along > this.arena.goalAlong(1)) {
            return true;
        }
        return this.inGoalMouth(-1, across) && along < this.arena.goalAlong(-1);
    }

    public static double planarDistance(Vector3 first, Vector3 second) {
        return Math.hypot(first.x - second.x, first.z - second.z);
    }
}
