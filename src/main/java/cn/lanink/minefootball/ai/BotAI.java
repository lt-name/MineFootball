package cn.lanink.minefootball.ai;

import cn.lanink.minefootball.entity.BotEntity;
import cn.lanink.minefootball.game.arena.Arena;
import cn.lanink.minefootball.game.ball.BallMode;
import cn.lanink.minefootball.game.ball.BallPhysics;
import cn.lanink.minefootball.game.match.BotParticipant;
import cn.lanink.minefootball.game.Team;
import cn.nukkit.math.Vector3;

import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * 单个机器人的决策与转向。决策只产生目标点和期望速度，真实位移与踢球仍由实体物理完成。
 */
public final class BotAI {
    private static final double STAND_OFF = 0.95;
    private static final double PUSH_RADIUS = 1.35;
    private static final double PUSH_ALIGNMENT = 0.95;
    private static final double CONTROL_RADIUS = 2.4;
    private static final double AVOID_RADIUS = 1.5;
    private static final double BALL_AVOID_RADIUS = 1.25;
    private static final double FIELD_OVERHANG = 1.2;
    private static final double ACCELERATION = 28.0;
    private static final double TICK_SECONDS = 0.05;
    private static final double ARRIVE_RADIUS = 2.0;
    private static final double WANDER_SPEED = 2.2;
    private static final double WANDER_ARRIVE_RADIUS = 0.8;
    private static final double WANDER_INSET = 1.5;
    private static final double HAND_STAND_MARGIN = 0.5;
    private static final double PASS_MIN_DISTANCE = 3.5;
    private static final double PASS_MAX_DISTANCE = 10.0;
    private static final double PASS_MIN_PROGRESS = 1.5;
    private static final double MIN_SHOT_CLEARANCE = 1.1;
    private static final double HAND_PUSH_MARGIN = 1.2;
    private static final int HAND_HIT_COOLDOWN_TICKS = 10;

    private record Aim(double across, double clearance) {
    }

    private final BotEntity body;
    private final UUID id;
    private final Team team;
    private final BotDifficulty difficulty;
    private final Random random;

    private BotRole role = BotRole.SUPPORT;
    private double formationLane;
    private Vector3 target;
    private double desiredSpeed;
    private double velocityX;
    private double velocityZ;
    private int decisionCooldown;
    private int stuckTicks;
    private int detourTicks;
    private int detourSign = 1;
    private int wanderPauseTicks;
    private int handHitCooldown;
    private int shotCooldown;
    private boolean hasShotAim;
    private double shotDirX;
    private double shotDirZ;
    private boolean shotLob;
    private boolean pushing;

    public BotAI(BotParticipant participant, BotEntity body) {
        this.body = body;
        this.id = participant.getUniqueId();
        this.team = participant.getTeam();
        this.difficulty = participant.getDifficulty();
        this.random = new Random(this.id.getMostSignificantBits() ^ this.id.getLeastSignificantBits());
        this.target = this.getPosition();
    }

    public UUID getUniqueId() {
        return this.id;
    }

    public Vector3 getPosition() {
        return new Vector3(this.body.x, this.body.y, this.body.z);
    }

    public BotDifficulty getDifficulty() {
        return this.difficulty;
    }

    public BotRole getRole() {
        return this.role;
    }

    public boolean isPushing() {
        return this.pushing;
    }

    public boolean canHandHit() {
        return this.handHitCooldown <= 0;
    }

    public void markHandHit() {
        this.handHitCooldown = HAND_HIT_COOLDOWN_TICKS;
    }

    public boolean canShot() {
        return this.shotCooldown <= 0 && this.hasShotAim;
    }

    public boolean hasShotAim() {
        return this.hasShotAim;
    }

    /**
     * 触球时若正处于射门决策且冷却就绪，返回按决策时瞄准方向计算的击球速度。
     */
    public Vector3 shotVelocity() {
        if (!this.canShot()) {
            return null;
        }
        if (this.shotLob) {
            return new Vector3(this.shotDirX * 12.0, 10.5, this.shotDirZ * 12.0);
        }
        double speed = 18.0;
        return new Vector3(this.shotDirX * speed, 1.5, this.shotDirZ * speed);
    }

    private boolean setShotAim(Vector3 ball, Vector3 target) {
        double dirX = target.x - ball.x;
        double dirZ = target.z - ball.z;
        double length = Math.hypot(dirX, dirZ);
        if (length < 1e-4) {
            return false;
        }
        this.hasShotAim = true;
        this.shotDirX = dirX / length;
        this.shotDirZ = dirZ / length;
        return true;
    }

    public void markShot() {
        this.shotCooldown = 15;
    }

    public void resetAfterTeleport() {
        this.velocityX = 0;
        this.velocityZ = 0;
        this.decisionCooldown = 0;
        this.stuckTicks = 0;
        this.detourTicks = 0;
        this.wanderPauseTicks = 0;
        this.handHitCooldown = 0;
        this.shotCooldown = 0;
        this.hasShotAim = false;
        this.shotLob = false;
        this.target = this.getPosition();
    }

    public void assignRole(BotRole newRole, double newLane) {
        boolean changed = newRole != this.role || Math.abs(newLane - this.formationLane) > 1e-4;
        if (changed) {
            this.decisionCooldown = 0;
        }
        this.role = newRole;
        this.formationLane = newLane;
    }

    public void update(AiSnapshot snapshot) {
        if (this.handHitCooldown > 0) {
            this.handHitCooldown--;
        }
        if (this.shotCooldown > 0) {
            this.shotCooldown--;
        }
        if (this.decisionCooldown <= 0) {
            this.decide(snapshot);
            this.decisionCooldown = this.difficulty.getDecisionIntervalTicks();
        } else {
            this.decisionCooldown--;
        }
        this.steer(snapshot.arena(), snapshot.ballPosition(), snapshot.actors());
    }

    /**
     * 赛前/赛后在场地上随机走动，用于确认机器人已加入球场。
     */
    public void wander(Arena arena, List<AiSnapshot.AiActor> actors) {
        Vector3 position = this.getPosition();
        if (this.wanderPauseTicks > 0) {
            this.wanderPauseTicks--;
            this.desiredSpeed = 0;
        } else if (planarDistance(position, this.target) < WANDER_ARRIVE_RADIUS) {
            this.target = this.randomWanderTarget(arena, position.y);
            this.wanderPauseTicks = 10 + this.random.nextInt(30);
            this.desiredSpeed = WANDER_SPEED;
        } else {
            this.desiredSpeed = WANDER_SPEED;
        }
        this.steer(arena, null, actors);
    }

    private Vector3 randomWanderTarget(Arena arena, double y) {
        double maxAlong = Math.max(0.0, arena.getHalfLength() - WANDER_INSET);
        double maxAcross = Math.max(0.0, arena.getHalfWidth() - WANDER_INSET);
        double along = (this.random.nextDouble() * 2.0 - 1.0) * maxAlong;
        double across = (this.random.nextDouble() * 2.0 - 1.0) * maxAcross;
        return this.point(arena, along, across, y);
    }

    private void decide(AiSnapshot snapshot) {
        this.hasShotAim = false;
        this.shotLob = false;
        switch (this.role) {
            case GOALKEEPER -> this.decideGoalkeeper(snapshot);
            case CHASER -> this.decideChaser(snapshot);
            case SUPPORT -> this.decideFormation(snapshot, true);
            case DEFENDER -> this.decideFormation(snapshot, false);
        }
    }

    private void decideChaser(AiSnapshot snapshot) {
        Arena arena = snapshot.arena();
        Vector3 position = this.getPosition();
        Vector3 ball = snapshot.ballPosition();
        Vector3 intercept = this.interceptPoint(snapshot, position);
        double distanceToBall = planarDistance(position, ball);

        Vector3 exitTarget;
        double speedFactor;
        if (this.canShoot(arena, snapshot, ball)) {
            exitTarget = this.shotTarget(arena, snapshot, ball);
            this.setShotAim(ball, exitTarget);
            this.shotLob = !this.hasOpenShotLane(arena, snapshot, ball);
            speedFactor = 1.0;
        } else if (this.shouldClear(arena, ball)) {
            exitTarget = this.clearTarget(arena, ball);
            speedFactor = 1.0;
        } else {
            Vector3 pass = this.passTarget(arena, snapshot, ball);
            if (pass != null) {
                exitTarget = pass;
                speedFactor = 1.0;
            } else {
                exitTarget = this.dribbleTarget(arena, snapshot, ball);
                speedFactor = distanceToBall < CONTROL_RADIUS ? 0.72 : 1.0;
            }
        }
        this.alignAndPush(arena, position, ball, intercept, exitTarget, speedFactor);
    }

    private void decideGoalkeeper(AiSnapshot snapshot) {
        Arena arena = snapshot.arena();
        Vector3 position = this.getPosition();
        Vector3 ball = snapshot.ballPosition();
        Vector3 ownGoal = this.ownGoal(arena);
        double ballToGoal = planarDistance(ball, ownGoal);
        double keeperReach = Math.max(6.0, arena.getGoalWidth());
        int ownGoalSide = -this.team.getAttackSign();
        Vector3 crossing = new BallPredictor(arena, ball, snapshot.ballVelocity())
                .goalLineCrossing(ownGoalSide, this.difficulty.getPredictionSeconds());
        if (crossing != null) {
            double goalAlong = arena.goalAlong(ownGoalSide);
            double targetAlong = goalAlong - ownGoalSide * 0.8;
            double targetAcross = arena.acrossOf(crossing.x, crossing.z);
            this.target = this.point(arena, targetAlong, targetAcross, position.y);
            this.desiredSpeed = this.maxSpeed() * 0.85;
            this.pushing = false;
            return;
        }
        if (ballToGoal <= keeperReach && planarDistance(position, ball) <= 6.0) {
            Vector3 intercept = this.interceptPoint(snapshot, position);
            this.alignAndPush(arena, position, ball, intercept, this.clearTarget(arena, ball), 1.0);
            return;
        }
        double goalAlong = arena.goalAlong(ownGoalSide);
        double goalAcross = arena.acrossOf(ownGoal.x, ownGoal.z);
        double ballAlong = arena.alongOf(ball.x, ball.z);
        double ballAcross = arena.acrossOf(ball.x, ball.z);
        double vecAlong = ballAlong - goalAlong;
        double vecAcross = ballAcross - goalAcross;
        double length = Math.hypot(vecAlong, vecAcross);
        double dirAlong = length > 1e-4 ? vecAlong / length : this.team.getAttackSign();
        double dirAcross = length > 1e-4 ? vecAcross / length : 0.0;
        double standoff = clamp(length * 0.25, 0.8, 2.2);
        double targetAlong = goalAlong + dirAlong * standoff;
        double acrossLimit = Math.max(0.0, arena.getGoalWidth() / 2.0 - 0.4);
        double targetAcross = clamp(goalAcross + dirAcross * standoff,
                goalAcross - acrossLimit, goalAcross + acrossLimit);
        this.target = this.point(arena, targetAlong, targetAcross, position.y);
        this.desiredSpeed = this.maxSpeed() * 0.9;
        this.pushing = false;
    }

    private void decideFormation(AiSnapshot snapshot, boolean support) {
        Arena arena = snapshot.arena();
        Vector3 position = this.getPosition();
        Vector3 ball = snapshot.ballPosition();
        double attackSign = this.team.getAttackSign();
        double halfLength = arena.getHalfLength();
        double halfWidth = arena.getHalfWidth();
        double ballAttackAlong = arena.alongOf(ball.x, ball.z) * attackSign;
        double targetAttackAlong;
        if (support) {
            targetAttackAlong = clamp(ballAttackAlong + 8.0, -halfLength * 0.2, halfLength - 3.5);
        } else {
            targetAttackAlong = clamp(ballAttackAlong - 6.0, -halfLength + 1.5, halfLength * 0.35);
        }
        double ballAcross = arena.acrossOf(ball.x, ball.z);
        double targetAcross = clamp(
                ballAcross * 0.35 + this.formationLane * (halfWidth - 2.2),
                -halfWidth + 1.2, halfWidth - 1.2);
        this.target = this.point(arena, targetAttackAlong * attackSign, targetAcross, position.y);
        this.desiredSpeed = this.maxSpeed() * (support ? 0.92 : 0.88);
        this.pushing = false;
    }

    private boolean canShoot(Arena arena, AiSnapshot snapshot, Vector3 ball) {
        int attackSign = this.team.getAttackSign();
        double goalAlong = arena.goalAlong(attackSign);
        double ballAlong = arena.alongOf(ball.x, ball.z);
        double alongToGoal = (goalAlong - ballAlong) * attackSign;
        if (alongToGoal <= 0.2) {
            return false;
        }
        Vector3 goal = this.opponentGoal(arena);
        double goalAcross = arena.acrossOf(goal.x, goal.z);
        double acrossToGoal = goalAcross - arena.acrossOf(ball.x, ball.z);
        double distance = Math.hypot(alongToGoal, acrossToGoal);
        if (alongToGoal < distance * 0.25) {
            return false;
        }
        double range = clamp(arena.getHalfLength() * 0.32, 7.0, 11.0);
        if (distance > range) {
            return false;
        }
        if (this.hasOpenShotLane(arena, snapshot, ball)) {
            return true;
        }
        return distance >= 8.5 && distance <= 11.0;
    }

    private boolean hasOpenShotLane(Arena arena, AiSnapshot snapshot, Vector3 ball) {
        int attackSign = this.team.getAttackSign();
        Vector3 goal = this.opponentGoal(arena);
        double goalAlong = arena.goalAlong(attackSign);
        double goalAcross = arena.acrossOf(goal.x, goal.z);
        double maxOffset = Math.max(0.0, arena.getGoalWidth() / 2.0 - arena.getMode().getRadius() - 0.7);
        return this.chooseAim(arena, snapshot, ball, goalAlong, goalAcross, maxOffset).clearance()
                >= MIN_SHOT_CLEARANCE;
    }

    private Vector3 shotTarget(Arena arena, AiSnapshot snapshot, Vector3 ball) {
        Vector3 goal = this.opponentGoal(arena);
        int attackSign = this.team.getAttackSign();
        double goalAlong = arena.goalAlong(attackSign);
        double goalAcross = arena.acrossOf(goal.x, goal.z);
        double maxOffset = Math.max(0.0, arena.getGoalWidth() / 2.0 - arena.getMode().getRadius() - 0.7);
        double aimAcross = this.chooseAim(arena, snapshot, ball, goalAlong, goalAcross, maxOffset).across();
        double targetAlong = goalAlong + attackSign * 0.6;
        double dirX = arena.worldX(targetAlong, aimAcross) - ball.x;
        double dirZ = arena.worldZ(targetAlong, aimAcross) - ball.z;
        double length = Math.hypot(dirX, dirZ);
        if (length < 1e-4) {
            return goal;
        }
        double angle = Math.toRadians((this.random.nextDouble() * 2.0 - 1.0)
                * this.difficulty.getAimErrorDegrees());
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        double rotatedX = (dirX * cos - dirZ * sin) / length;
        double rotatedZ = (dirX * sin + dirZ * cos) / length;
        return new Vector3(ball.x + rotatedX * 10.0, ball.y, ball.z + rotatedZ * 10.0);
    }

    private Aim chooseAim(Arena arena, AiSnapshot snapshot, Vector3 ball,
                          double goalAlong, double goalAcross, double maxOffset) {
        int candidates = 5;
        double bestOffset = 0.0;
        double bestScore = -Double.MAX_VALUE;
        double bestClearance = 0.0;
        for (int i = 0; i < candidates; i++) {
            double t = candidates == 1 ? 0.5 : (double) i / (candidates - 1);
            double offset = -maxOffset + 2.0 * maxOffset * t;
            double aimAcross = goalAcross + offset;
            double aimX = arena.worldX(goalAlong, aimAcross);
            double aimZ = arena.worldZ(goalAlong, aimAcross);
            double clearance = Double.MAX_VALUE;
            for (AiSnapshot.AiActor actor : snapshot.actors()) {
                if (actor.team() == this.team || actor.id().equals(this.id)) {
                    continue;
                }
                double distance = segmentDistance(actor.position(), ball.x, ball.z, aimX, aimZ);
                if (distance < clearance) {
                    clearance = distance;
                }
            }
            if (clearance == Double.MAX_VALUE) {
                clearance = 10.0;
            }
            double score = clearance - 0.1 * Math.abs(offset);
            if (score > bestScore) {
                bestScore = score;
                bestClearance = clearance;
                bestOffset = offset;
            }
        }
        return new Aim(goalAcross + bestOffset, bestClearance);
    }

    private static double segmentDistance(Vector3 point, double ax, double az, double bx, double bz) {
        double vx = bx - ax;
        double vz = bz - az;
        double lengthSquared = vx * vx + vz * vz;
        double t = lengthSquared < 1e-9
                ? 0.0
                : clamp(((point.x - ax) * vx + (point.z - az) * vz) / lengthSquared, 0.0, 1.0);
        double nearestX = ax + vx * t;
        double nearestZ = az + vz * t;
        return Math.hypot(point.x - nearestX, point.z - nearestZ);
    }

    private boolean shouldClear(Arena arena, Vector3 ball) {
        double dangerRadius = Math.max(8.0, arena.getHalfLength() * 0.3);
        return planarDistance(ball, this.ownGoal(arena)) <= dangerRadius;
    }

    private Vector3 clearTarget(Arena arena, Vector3 ball) {
        double halfLength = arena.getHalfLength();
        double halfWidth = arena.getHalfWidth();
        double along = this.team.getAttackSign() * halfLength * 0.3;
        double ballAcross = arena.acrossOf(ball.x, ball.z);
        double side = ballAcross >= 0 ? 1.0 : -1.0;
        double across = side * Math.max(Math.abs(ballAcross), halfWidth * 0.35);
        across = clamp(across, -halfWidth + 2.0, halfWidth - 2.0);
        return this.point(arena, along, across, ball.y);
    }

    private Vector3 dribbleTarget(Arena arena, AiSnapshot snapshot, Vector3 ball) {
        Vector3 goal = this.opponentGoal(arena);
        int attackSign = this.team.getAttackSign();
        double goalAlong = arena.goalAlong(attackSign);
        double goalAcross = arena.acrossOf(goal.x, goal.z);
        double alongDistance = (goalAlong - arena.alongOf(ball.x, ball.z)) * attackSign;
        if (alongDistance < 4.0) {
            double maxOffset = Math.max(0.0, arena.getGoalWidth() / 2.0 - arena.getMode().getRadius() - 0.7);
            double aimAcross = this.chooseAim(arena, snapshot, ball, goalAlong, goalAcross, maxOffset).across();
            double targetAlong = alongDistance <= 0.3 ? goalAlong + attackSign * 1.2 : goalAlong;
            return this.point(arena, targetAlong, aimAcross, ball.y);
        }
        double forwardX = goal.x - ball.x;
        double forwardZ = goal.z - ball.z;
        double forwardLength = Math.hypot(forwardX, forwardZ);
        if (forwardLength < 1e-4) {
            return goal;
        }
        forwardX /= forwardLength;
        forwardZ /= forwardLength;
        double ahead = clamp(forwardLength * 0.5, 4.0, 7.0);
        double targetX = ball.x + forwardX * ahead;
        double targetZ = ball.z + forwardZ * ahead;

        AiSnapshot.AiActor nearest = this.nearestOpponent(snapshot, ball, 5.0);
        if (nearest != null) {
            double nearestDistance = planarDistance(nearest.position(), ball);
            double perpX = -forwardZ;
            double perpZ = forwardX;
            double oppLateral = perpX * (nearest.position().x - ball.x)
                    + perpZ * (nearest.position().z - ball.z);
            double side = Math.abs(oppLateral) < 0.25
                    ? (this.random.nextBoolean() ? 1.0 : -1.0)
                    : (oppLateral > 0 ? -1.0 : 1.0);
            double lateral = Math.min(3.0, 1.8 + (5.0 - nearestDistance) * 0.35);
            targetX += perpX * side * lateral;
            targetZ += perpZ * side * lateral;
        }
        return this.clampInsideField(arena, new Vector3(targetX, ball.y, targetZ), 1.2);
    }

    private Vector3 passTarget(Arena arena, AiSnapshot snapshot, Vector3 ball) {
        int attackSign = this.team.getAttackSign();
        double ballAlong = arena.alongOf(ball.x, ball.z);
        Vector3 best = null;
        double bestScore = -Double.MAX_VALUE;
        for (AiSnapshot.AiActor actor : snapshot.actors()) {
            if (actor.team() != this.team || actor.id().equals(this.id)) {
                continue;
            }
            Vector3 mate = actor.position();
            double mateAlong = arena.alongOf(mate.x, mate.z);
            double progress = (mateAlong - ballAlong) * attackSign;
            if (progress < PASS_MIN_PROGRESS) {
                continue;
            }
            double distance = planarDistance(ball, mate);
            if (distance < PASS_MIN_DISTANCE || distance > PASS_MAX_DISTANCE) {
                continue;
            }
            double lead = Math.min(2.0, distance * 0.25);
            Vector3 target = this.clampInsideField(arena, this.point(arena,
                    mateAlong + attackSign * lead,
                    arena.acrossOf(mate.x, mate.z), ball.y), 1.2);
            double laneClearance = Double.MAX_VALUE;
            double mateClearance = Double.MAX_VALUE;
            for (AiSnapshot.AiActor opponent : snapshot.actors()) {
                if (opponent.team() == this.team) {
                    continue;
                }
                double laneDistance = segmentDistance(opponent.position(),
                        ball.x, ball.z, target.x, target.z);
                if (laneDistance < laneClearance) {
                    laneClearance = laneDistance;
                }
                double mateDistance = planarDistance(opponent.position(), mate);
                if (mateDistance < mateClearance) {
                    mateClearance = mateDistance;
                }
            }
            if (laneClearance < 2.0 || mateClearance < 2.2) {
                continue;
            }
            double goalAcross = arena.acrossOf(this.opponentGoal(arena).x, this.opponentGoal(arena).z);
            double centrality = Math.abs(arena.acrossOf(mate.x, mate.z) - goalAcross);
            double score = progress + laneClearance * 1.5 - distance * 0.2 - centrality * 0.2;
            if (score > bestScore) {
                bestScore = score;
                best = target;
            }
        }
        return best;
    }

    private AiSnapshot.AiActor nearestOpponent(AiSnapshot snapshot, Vector3 ball, double maxDistance) {
        AiSnapshot.AiActor nearest = null;
        double nearestDistance = maxDistance;
        for (AiSnapshot.AiActor actor : snapshot.actors()) {
            if (actor.team() == this.team) {
                continue;
            }
            double distance = planarDistance(actor.position(), ball);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = actor;
            }
        }
        return nearest;
    }

    private Vector3 clampInsideField(Arena arena, Vector3 point, double inset) {
        double along = clamp(arena.alongOf(point.x, point.z),
                -arena.getHalfLength() + inset, arena.getHalfLength() - inset);
        double across = clamp(arena.acrossOf(point.x, point.z),
                -arena.getHalfWidth() + inset, arena.getHalfWidth() - inset);
        return this.point(arena, along, across, point.y);
    }

    private Vector3 interceptPoint(AiSnapshot snapshot, Vector3 position) {
        double horizon = this.difficulty.getPredictionSeconds();
        if (horizon <= 0) {
            return snapshot.ballPosition();
        }
        return new BallPredictor(snapshot.arena(), snapshot.ballPosition(), snapshot.ballVelocity())
                .intercept(position, this.maxSpeed(), horizon);
    }

    private void alignAndPush(Arena arena, Vector3 position, Vector3 ball, Vector3 intercept,
                              Vector3 exitTarget, double speedFactor) {
        BallMode mode = arena.getMode();
        double standOff = mode.isHand() ? mode.getRadius() + HAND_STAND_MARGIN : STAND_OFF;
        double pushRadius = mode.isHand() ? mode.getRadius() + HAND_PUSH_MARGIN : PUSH_RADIUS;
        double[] direction = this.exitDirection(arena, ball, intercept, exitTarget);
        double standX = intercept.x - direction[0] * standOff;
        double standZ = intercept.z - direction[1] * standOff;
        Vector3 standPoint = this.clampToPitch(arena, new Vector3(standX, ball.y, standZ));

        double toBallX = ball.x - position.x;
        double toBallZ = ball.z - position.z;
        double distanceToBall = Math.hypot(toBallX, toBallZ);
        double alignment = distanceToBall < 1e-4
                ? 0.0
                : (toBallX * direction[0] + toBallZ * direction[1]) / distanceToBall;
        double maxSpeed = this.maxSpeed();
        this.pushing = distanceToBall < pushRadius && alignment > PUSH_ALIGNMENT;
        if (this.pushing) {
            Vector3 through = new Vector3(
                    ball.x + direction[0] * 1.5, ball.y, ball.z + direction[1] * 1.5);
            this.target = this.clampToPitch(arena, through);
            this.desiredSpeed = maxSpeed * speedFactor;
        } else {
            this.target = standPoint;
            this.desiredSpeed = maxSpeed * (distanceToBall < CONTROL_RADIUS ? speedFactor : 1.0);
        }
    }

    private double[] exitDirection(Arena arena, Vector3 ball, Vector3 intercept, Vector3 exitTarget) {
        double dirX = exitTarget.x - intercept.x;
        double dirZ = exitTarget.z - intercept.z;
        double length = Math.hypot(dirX, dirZ);
        if (length < 1e-4) {
            dirX = this.team.getAttackSign() * (arena.isAxisX() ? 1.0 : 0.0);
            dirZ = this.team.getAttackSign() * (arena.isAxisX() ? 0.0 : 1.0);
            length = 1.0;
        }
        dirX /= length;
        dirZ /= length;
        Vector3 ownGoal = this.ownGoal(arena);
        double toOwnX = ownGoal.x - ball.x;
        double toOwnZ = ownGoal.z - ball.z;
        double ownLength = Math.hypot(toOwnX, toOwnZ);
        if (ownLength > 1e-4 && (dirX * toOwnX + dirZ * toOwnZ) / ownLength > 0.65) {
            Vector3 safe = this.clearTarget(arena, ball);
            double safeX = safe.x - intercept.x;
            double safeZ = safe.z - intercept.z;
            double safeLength = Math.hypot(safeX, safeZ);
            if (safeLength > 1e-4
                    && (safeX * toOwnX + safeZ * toOwnZ) / (safeLength * ownLength) <= 0.65) {
                return new double[]{safeX / safeLength, safeZ / safeLength};
            }
            return new double[]{-toOwnX / ownLength, -toOwnZ / ownLength};
        }
        return new double[]{dirX, dirZ};
    }

    private void steer(Arena arena, Vector3 ballPosition, List<AiSnapshot.AiActor> actors) {
        Vector3 position = this.getPosition();
        double dx = this.target.x - position.x;
        double dz = this.target.z - position.z;
        double distance = Math.hypot(dx, dz);
        double speed = this.desiredSpeed;
        if (distance < ARRIVE_RADIUS) {
            speed *= distance / ARRIVE_RADIUS;
        }
        double dirX = distance > 1e-4 ? dx / distance : 0.0;
        double dirZ = distance > 1e-4 ? dz / distance : 0.0;
        double[] avoided = this.avoid(arena, ballPosition, actors, new Vector3(dirX, 0, dirZ));
        double desiredVx = avoided[0] * speed;
        double desiredVz = avoided[1] * speed;
        if (this.detourTicks > 0) {
            double side = this.detourSign;
            double rotatedX = -desiredVz * side;
            double rotatedZ = desiredVx * side;
            desiredVx = rotatedX;
            desiredVz = rotatedZ;
            this.detourTicks--;
        }
        double maxDelta = ACCELERATION * TICK_SECONDS;
        this.velocityX = approach(this.velocityX, desiredVx, maxDelta);
        this.velocityZ = approach(this.velocityZ, desiredVz, maxDelta);
        this.clampVelocityToArena(arena, position);

        double oldX = this.body.x;
        double oldZ = this.body.z;
        double actualSpeed = Math.hypot(this.velocityX, this.velocityZ);
        float yaw = actualSpeed > 0.15
                ? (float) Math.toDegrees(Math.atan2(-this.velocityX, this.velocityZ))
                : (float) this.body.yaw;
        this.body.moveKinematic(this.velocityX, this.velocityZ, yaw);
        double moved = Math.hypot(this.body.x - oldX, this.body.z - oldZ);
        this.updateStuck(actualSpeed, moved);
    }

    private double[] avoid(Arena arena, Vector3 ballPosition, List<AiSnapshot.AiActor> actors,
                           Vector3 direction) {
        Vector3 position = this.getPosition();
        double dirX = direction.x;
        double dirZ = direction.z;
        double avoidX = 0;
        double avoidZ = 0;
        if (!this.pushing && ballPosition != null) {
            double bx = position.x - ballPosition.x;
            double bz = position.z - ballPosition.z;
            double ballDistance = Math.hypot(bx, bz);
            double ballAvoidRadius = BALL_AVOID_RADIUS - BallPhysics.RADIUS + arena.getMode().getRadius();
            if (ballDistance < ballAvoidRadius && ballDistance > 0.01) {
                double weight = (ballAvoidRadius - ballDistance) / ballAvoidRadius;
                avoidX += bx / ballDistance * weight * 1.2;
                avoidZ += bz / ballDistance * weight * 1.2;
            }
        }
        double ballDistance = ballPosition == null
                ? Double.MAX_VALUE : planarDistance(position, ballPosition);
        double roleScale = this.role == BotRole.CHASER && ballDistance < 2.2 ? 0.15 : 1.0;
        for (AiSnapshot.AiActor actor : actors) {
            if (actor.id().equals(this.id)) {
                continue;
            }
            double ox = position.x - actor.position().x;
            double oz = position.z - actor.position().z;
            double distance = Math.hypot(ox, oz);
            if (distance < AVOID_RADIUS && distance > 0.01) {
                double weight = (AVOID_RADIUS - distance) / AVOID_RADIUS * roleScale;
                avoidX += ox / distance * weight;
                avoidZ += oz / distance * weight;
            }
        }
        double combinedX = dirX + avoidX * 1.3;
        double combinedZ = dirZ + avoidZ * 1.3;
        double length = Math.hypot(combinedX, combinedZ);
        if (length < 1e-4) {
            return new double[]{dirX, dirZ};
        }
        return new double[]{combinedX / length, combinedZ / length};
    }

    private void clampVelocityToArena(Arena arena, Vector3 position) {
        double along = arena.alongOf(position.x, position.z);
        double across = arena.acrossOf(position.x, position.z);
        double vAlong = arena.alongVelocity(this.velocityX, this.velocityZ);
        double vAcross = arena.acrossVelocity(this.velocityX, this.velocityZ);
        double maxAlong = arena.getHalfLength() + FIELD_OVERHANG;
        double maxAcross = arena.getHalfWidth() + FIELD_OVERHANG;
        if ((along > maxAlong && vAlong > 0) || (along < -maxAlong && vAlong < 0)) {
            vAlong = 0;
        }
        if ((across > maxAcross && vAcross > 0) || (across < -maxAcross && vAcross < 0)) {
            vAcross = 0;
        }
        if (arena.isAxisX()) {
            this.velocityX = vAlong;
            this.velocityZ = vAcross;
        } else {
            this.velocityX = vAcross;
            this.velocityZ = vAlong;
        }
    }

    private void updateStuck(double speed, double moved) {
        if (speed > 0.8 && moved < 0.01) {
            this.stuckTicks++;
        } else {
            this.stuckTicks = 0;
        }
        if (this.stuckTicks > 10) {
            this.stuckTicks = 0;
            this.detourTicks = 8;
            this.detourSign = this.random.nextBoolean() ? 1 : -1;
            this.decisionCooldown = 0;
        }
    }

    private Vector3 opponentGoal(Arena arena) {
        return arena.goalPosition(this.team.getAttackSign());
    }

    private Vector3 ownGoal(Arena arena) {
        return arena.goalPosition(-this.team.getAttackSign());
    }

    private Vector3 point(Arena arena, double along, double across, double y) {
        return new Vector3(arena.worldX(along, across), y, arena.worldZ(along, across));
    }

    private Vector3 clampToPitch(Arena arena, Vector3 point) {
        double along = clamp(arena.alongOf(point.x, point.z),
                -arena.getHalfLength() - FIELD_OVERHANG, arena.getHalfLength() + FIELD_OVERHANG);
        double across = clamp(arena.acrossOf(point.x, point.z),
                -arena.getHalfWidth() - FIELD_OVERHANG, arena.getHalfWidth() + FIELD_OVERHANG);
        return this.point(arena, along, across, point.y);
    }

    private double maxSpeed() {
        return this.difficulty.maxSpeed();
    }

    private static double planarDistance(Vector3 first, Vector3 second) {
        return Math.hypot(first.x - second.x, first.z - second.z);
    }

    private static double approach(double current, double target, double maxDelta) {
        if (Math.abs(target - current) <= maxDelta) {
            return target;
        }
        return current + Math.copySign(maxDelta, target - current);
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
