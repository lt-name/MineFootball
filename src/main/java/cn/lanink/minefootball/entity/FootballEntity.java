package cn.lanink.minefootball.entity;

import cn.lanink.minefootball.game.arena.Arena;
import cn.lanink.minefootball.game.match.ArenaMatch;
import cn.lanink.minefootball.game.ball.BallMode;
import cn.lanink.minefootball.game.ball.BallOrientation;
import cn.lanink.minefootball.game.ball.BallPhysics;
import cn.lanink.minefootball.game.match.MatchParticipant;
import cn.lanink.minefootball.game.Team;
import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.custom.CustomEntity;
import cn.nukkit.entity.custom.EntityDefinition;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.AxisAlignedBB;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static cn.lanink.minefootball.game.ball.BallPhysics.AIR_DRAG;
import static cn.lanink.minefootball.game.ball.BallPhysics.GRAVITY;
import static cn.lanink.minefootball.game.ball.BallPhysics.GROUND_DRAG;
import static cn.lanink.minefootball.game.ball.BallPhysics.MAX_HORIZONTAL_SPEED;
import static cn.lanink.minefootball.game.ball.BallPhysics.MAX_SUBSTEPS;
import static cn.lanink.minefootball.game.ball.BallPhysics.MAX_SUBSTEP_DISTANCE;
import static cn.lanink.minefootball.game.ball.BallPhysics.MAX_VERTICAL_SPEED;
import static cn.lanink.minefootball.game.ball.BallPhysics.MIN_BOUNCE_SPEED;
import static cn.lanink.minefootball.game.ball.BallPhysics.ROLLING_RESISTANCE;
import static cn.lanink.minefootball.game.ball.BallPhysics.TICK_SECONDS;

/**
 * 足球实体：由服务端做权威物理模拟，客户端只接收位置更新。
 * 玩家触碰球时会根据相对速度把球踢出。
 */
public class FootballEntity extends Entity implements CustomEntity {
    public static final EntityDefinition DEF = EntityDefinition.builder()
            .identifier("minefootball:football")
            .spawnEgg(false)
            .implementation(FootballEntity.class)
            .build();

    public static final String PROPERTY_ROLL_ANGLE = "minefootball:roll_angle";
    public static final String PROPERTY_ROLL_DIRECTION = "minefootball:roll_direction";
    public static final String PROPERTY_ROLL_BANK = "minefootball:roll_bank";
    public static final String PROPERTY_SCALE = "minefootball:ball_scale";

    private static final double MAX_PLAYER_SPEED = 16.0;
    // 客户端碰撞箱与实体碰撞箱一致，玩家贴住碰撞箱时球面尚未相交，需留出接触余量才能触发踢球。
    private static final double CONTACT_MARGIN = 0.05;

    private ArenaMatch match;
    private Arena arena;
    private BallMode mode = BallMode.KICK;
    private double vx;
    private double vy;
    private double vz;
    private float diameter = BallPhysics.DIAMETER;
    private BallOrientation orientation = new BallOrientation();
    private boolean rollingChanged;
    private final Map<UUID, Vector3> lastParticipantPositions = new HashMap<>();
    private final Map<UUID, Vector3> participantVelocities = new HashMap<>();

    public FootballEntity(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
    }

    @Override
    protected void initEntity() {
        super.initEntity();
        this.fireProof = true;
        // 足球只存在于比赛运行时，避免停服或区块保存后残留无主的球实体。
        this.setCanBeSavedWithChunk(false);
        // 位置与重力由服务端权威模拟；保留实体碰撞箱，防止玩家直接穿过足球。
        this.setDataFlag(DATA_FLAGS, DATA_FLAG_HAS_COLLISION, true, false);
        this.setDataFlag(DATA_FLAGS, DATA_FLAG_GRAVITY, false, false);
    }

    @Override
    public int getNetworkId() {
        return this.getEntityDefinition().getRuntimeId();
    }

    @Override
    public EntityDefinition getEntityDefinition() {
        return DEF;
    }

    @Override
    public float getHeight() {
        return this.diameter;
    }

    @Override
    public float getWidth() {
        return this.diameter;
    }

    @Override
    public float getLength() {
        return this.diameter;
    }

    @Override
    public boolean attack(EntityDamageEvent source) {
        if (source instanceof EntityDamageByEntityEvent byEntity
                && byEntity.getDamager() instanceof Player player
                && this.match != null) {
            this.match.handleBallAttack(player, this);
        }
        return false;
    }

    @Override
    public boolean canBeMovedByCurrents() {
        return false;
    }

    @Override
    protected boolean canBeDamagedBySweetBerryBush() {
        return false;
    }

    @Override
    public void addMotion(double motionX, double motionY, double motionZ) {
        // 位置同步已足够，避免客户端再按服务端速度包做一份运动模拟。
    }

    public void bind(ArenaMatch match) {
        this.match = match;
        this.arena = match.getArena();
        this.mode = this.arena.getMode();
        this.diameter = (float) this.mode.getDiameter();
        this.orientation = new BallOrientation(this.mode.getRadius());
        this.setFloatEntityProperty(PROPERTY_SCALE, (float) this.mode.getDiameter());
        this.recalculateBoundingBox(true);
        this.vx = 0;
        this.vy = 0;
        this.vz = 0;
        this.resetRolling();
    }

    /**
     * 手打模式下玩家左键攻击足球：把球沿玩家到球的方向水平击出，抬头可把球打高。
     */
    public void punchFrom(Player player) {
        double dx = this.x - player.x;
        double dz = this.z - player.z;
        double length = Math.hypot(dx, dz);
        if (length < 1e-4) {
            double yaw = Math.toRadians(player.getYaw());
            dx = -Math.sin(yaw);
            dz = Math.cos(yaw);
            length = 1.0;
        }
        dx /= length;
        dz /= length;
        double lift = BallPhysics.HAND_HIT_LIFT
                + Math.max(0, player.getDirectionVector().y) * BallPhysics.HAND_LOOK_LIFT;
        this.shoot(new Vector3(
                dx * BallPhysics.HAND_HIT_SPEED,
                lift,
                dz * BallPhysics.HAND_HIT_SPEED));
    }

    public void resetTo(Vector3 pos) {
        this.vx = 0;
        this.vy = 0;
        this.vz = 0;
        this.resetRolling();
        this.setPosition(pos);
        this.updateMovement();
    }

    @Override
    public boolean onUpdate(int currentTick) {
        if (this.closed) {
            return false;
        }
        if (this.match == null || this.arena == null) {
            this.close();
            return false;
        }

        int tickDiff = currentTick - this.lastUpdate;
        if (tickDiff <= 0 && !this.justCreated) {
            return true;
        }
        this.lastUpdate = currentTick;

        this.entityBaseTick(tickDiff);
        if (this.closed) {
            return false;
        }

        double dt = Math.max(1, Math.min(tickDiff, 5)) * TICK_SECONDS;
        List<MatchParticipant> participants = this.match.activeParticipants();
        this.updateParticipantVelocities(participants, dt);

        int steps = this.substepCount(dt);
        double subDt = dt / steps;
        for (int i = 0; i < steps; i++) {
            if (this.step(subDt, participants)) {
                return !this.closed;
            }
            if (this.closed) {
                return false;
            }
        }

        this.syncRollingProperties();
        this.updateMovement();
        // 球静止时也必须持续 tick，否则玩家之后靠近触碰时将无法再触发物理模拟。
        return true;
    }

    private int substepCount(double dt) {
        double distance = Math.max(Math.abs(vx), Math.max(Math.abs(vy), Math.abs(vz))) * dt;
        int steps = (int) Math.ceil(distance / MAX_SUBSTEP_DISTANCE);
        return Math.max(1, Math.min(MAX_SUBSTEPS, steps));
    }

    private void updateParticipantVelocities(List<MatchParticipant> participants, double dt) {
        Set<UUID> seen = new HashSet<>();
        for (MatchParticipant participant : participants) {
            UUID id = participant.getUniqueId();
            Vector3 position = participant.getPosition();
            Vector3 previous = this.lastParticipantPositions.get(id);
            double pvx = 0;
            double pvz = 0;
            if (previous != null) {
                pvx = (position.x - previous.x) / dt;
                pvz = (position.z - previous.z) / dt;
                // 传送等位置突变不应被当成踢球速度。
                if (Math.abs(pvx) > MAX_PLAYER_SPEED || Math.abs(pvz) > MAX_PLAYER_SPEED) {
                    pvx = 0;
                    pvz = 0;
                }
            }
            this.participantVelocities.put(id, new Vector3(pvx, 0, pvz));
            this.lastParticipantPositions.put(id, new Vector3(position.x, position.y, position.z));
            seen.add(id);
        }
        this.lastParticipantPositions.keySet().removeIf(id -> !seen.contains(id));
        this.participantVelocities.keySet().removeIf(id -> !seen.contains(id));
    }

    /**
     * 推进一个物理子步。返回 true 表示已经进球，调用方应停止继续模拟。
     */
    private boolean step(double dt, List<MatchParticipant> participants) {
        this.vy -= GRAVITY * dt;
        this.applyDrag(dt);
        this.integrate(dt);
        this.collideParticipants(participants);
        return this.applyArenaBounds();
    }

    private void applyDrag(double dt) {
        if (this.onGround) {
            double factor = Math.exp(-GROUND_DRAG * dt);
            this.vx *= factor;
            this.vz *= factor;
            double speed = Math.hypot(this.vx, this.vz);
            if (speed > 0) {
                double reduced = Math.max(0, speed - ROLLING_RESISTANCE * dt);
                double scale = reduced / speed;
                this.vx *= scale;
                this.vz *= scale;
            }
        } else {
            double factor = Math.exp(-AIR_DRAG * dt);
            this.vx *= factor;
            this.vz *= factor;
        }
    }

    private void integrate(double dt) {
        double dx = this.vx * dt;
        double dy = this.vy * dt;
        double dz = this.vz * dt;
        if (dx == 0 && dy == 0 && dz == 0) {
            return;
        }

        double oldX = this.x;
        double oldY = this.y;
        double oldZ = this.z;
        this.move(dx, dy, dz);
        double movedX = this.x - oldX;
        double movedY = this.y - oldY;
        double movedZ = this.z - oldZ;
        this.updateRolling(movedX, movedZ);

        if (Math.abs(movedX - dx) > 1e-5) {
            this.vx = this.stopOrBounce(this.vx);
        }
        if (Math.abs(movedZ - dz) > 1e-5) {
            this.vz = this.stopOrBounce(this.vz);
        }
        if (Math.abs(movedY - dy) > 1e-5) {
            if (this.vy < 0) {
                this.vy = this.stopOrBounce(this.vy);
            } else if (this.vy > 0) {
                this.vy = 0;
            }
        }
    }

    private double stopOrBounce(double speed) {
        double bounced = -speed * this.mode.getBounce();
        return Math.abs(bounced) < MIN_BOUNCE_SPEED ? 0 : bounced;
    }

    /**
     * 处理球场边界反弹与进球判定。返回 true 表示已经进球。
     */
    private boolean applyArenaBounds() {
        double radius = this.radius();
        double bounce = this.mode.getBounce();
        double along = arena.alongOf(this.x, this.z);
        double across = arena.acrossOf(this.x, this.z);
        boolean inPositiveMouth = arena.inGoalMouth(1, across, this.y, radius);
        boolean inNegativeMouth = arena.inGoalMouth(-1, across, this.y, radius);
        if (inPositiveMouth && along > arena.goalAlong(1) + radius) {
            this.match.onGoal(Team.RED);
            return true;
        }
        if (inNegativeMouth && along < arena.goalAlong(-1) - radius) {
            this.match.onGoal(Team.BLUE);
            return true;
        }

        double vAlong = arena.alongVelocity(this.vx, this.vz);
        double vAcross = arena.acrossVelocity(this.vx, this.vz);
        double maxAcross = arena.getHalfWidth() - radius;
        double maxAlong = arena.getHalfLength() - radius;

        if (Math.abs(across) > maxAcross) {
            across = Math.copySign(maxAcross, across);
            vAcross = -vAcross * bounce;
        }
        if (along > maxAlong && !inPositiveMouth) {
            along = maxAlong;
            vAlong = -vAlong * bounce;
        } else if (along < -maxAlong && !inNegativeMouth) {
            along = -maxAlong;
            vAlong = -vAlong * bounce;
        }

        this.moveToArenaCoords(along, across);
        this.setArenaVelocity(vAlong, vAcross);
        if (this.y < arena.getCenterY() - 16) {
            this.resetTo(arena.ballSpawnPoint());
        }
        return false;
    }

    private void moveToArenaCoords(double along, double across) {
        double newX = arena.worldX(along, across);
        double newZ = arena.worldZ(along, across);
        if (newX != this.x || newZ != this.z) {
            this.setPosition(new Vector3(newX, this.y, newZ));
        }
    }

    private void setArenaVelocity(double vAlong, double vAcross) {
        if (arena.isAxisX()) {
            this.vx = vAlong;
            this.vz = vAcross;
        } else {
            this.vz = vAlong;
            this.vx = vAcross;
        }
    }

    private void collideParticipants(List<MatchParticipant> participants) {
        for (MatchParticipant participant : participants) {
            if (participant.isActive() && participant.isInLevel(this.getLevel())) {
                this.collideParticipant(participant);
            }
        }
    }

    private void collideParticipant(MatchParticipant participant) {
        AxisAlignedBB box = participant.getBoundingBox();
        double radius = this.radius();
        if (box == null || !touchesBall(box)) {
            return;
        }
        double centerY = this.y + radius;
        double dx = this.x - clamp(this.x, box.getMinX(), box.getMaxX());
        double dy = centerY - clamp(centerY, box.getMinY(), box.getMaxY());
        double dz = this.z - clamp(this.z, box.getMinZ(), box.getMaxZ());
        Vector3 normal = this.contactNormal(participant, new Vector3(dx, dy, dz));
        if (normal.y < -0.5) {
            return;
        }

        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double depth = radius - Math.min(dist, radius);
        if (depth > 1e-4) {
            this.setPosition(new Vector3(this.x + normal.x * depth, this.y + normal.y * depth, this.z + normal.z * depth));
        }
        if (this.mode.kicksOnContact()) {
            this.kickFromParticipant(participant, normal);
        } else {
            this.bounceOffParticipant(normal);
        }
    }

    private boolean touchesBall(AxisAlignedBB box) {
        double horizontalReach = this.radius() + CONTACT_MARGIN;
        return box.getMaxX() >= this.x - horizontalReach && box.getMinX() <= this.x + horizontalReach
                && box.getMaxY() >= this.y && box.getMinY() <= this.y + this.diameter
                && box.getMaxZ() >= this.z - horizontalReach && box.getMinZ() <= this.z + horizontalReach;
    }

    private void bounceOffParticipant(Vector3 normal) {
        double ballNormal = this.vx * normal.x + this.vy * normal.y + this.vz * normal.z;
        if (ballNormal >= 0) {
            return;
        }
        double delta = -(1.0 + this.mode.getBounce()) * ballNormal;
        this.vx += normal.x * delta;
        this.vy += normal.y * delta;
        this.vz += normal.z * delta;
        this.capSpeed();
    }

    private double radius() {
        return this.diameter / 2.0;
    }

    private Vector3 contactNormal(MatchParticipant participant, Vector3 offset) {
        double dist = offset.length();
        if (dist > 1e-4) {
            return new Vector3(offset.x / dist, offset.y / dist, offset.z / dist);
        }
        Vector3 position = participant.getPosition();
        double hx = this.x - position.x;
        double hz = this.z - position.z;
        double length = Math.hypot(hx, hz);
        if (length < 1e-4) {
            return new Vector3(1, 0, 0);
        }
        return new Vector3(hx / length, 0, hz / length);
    }

    private void kickFromParticipant(MatchParticipant participant, Vector3 normal) {
        Vector3 participantVelocity = this.participantVelocities.get(participant.getUniqueId());
        double pvx = participantVelocity == null ? 0 : participantVelocity.x;
        double pvz = participantVelocity == null ? 0 : participantVelocity.z;
        double ballNormal = this.vx * normal.x + this.vy * normal.y + this.vz * normal.z;
        double playerNormal = pvx * normal.x + pvz * normal.z;
        double approach = playerNormal - ballNormal;
        if (approach <= 0.1) {
            return;
        }
        if (this.match.tryBotShot(participant, this)
                || this.match.trySkillShot(participant, this)) {
            return;
        }

        double targetNormal = playerNormal * 1.25 + 0.8 + Math.max(0, -ballNormal) * 0.45;
        double delta = targetNormal - ballNormal;
        this.vx += normal.x * delta;
        this.vy += normal.y * delta;
        this.vz += normal.z * delta;

        if (normal.y < 0.5) {
            double lift = Math.min(4.0, approach * 0.15);
            if (lift > this.vy && lift > 0.05) {
                this.vy = lift;
            }
        }
        this.capSpeed();
    }

    private void updateRolling(double dx, double dz) {
        // 使用实际位移而不是速度，球被挡住时不会在原地空转。
        if (this.orientation.roll(dx, dz)) {
            this.rollingChanged = true;
        }
    }

    private void syncRollingProperties() {
        if (!this.rollingChanged) {
            return;
        }
        this.rollingChanged = false;
        this.setFloatEntityProperty(PROPERTY_ROLL_ANGLE, this.orientation.getRotationX());
        this.setFloatEntityProperty(PROPERTY_ROLL_DIRECTION, this.orientation.getRotationY());
        this.setFloatEntityProperty(PROPERTY_ROLL_BANK, this.orientation.getRotationZ());
        if (!this.closed && !this.hasSpawned.isEmpty()) {
            this.sendData(this.hasSpawned.values().toArray(Player.EMPTY_ARRAY));
        }
    }

    private void resetRolling() {
        this.orientation.reset();
        this.rollingChanged = false;
        this.setFloatEntityProperty(PROPERTY_ROLL_ANGLE, 0);
        this.setFloatEntityProperty(PROPERTY_ROLL_DIRECTION, 0);
        this.setFloatEntityProperty(PROPERTY_ROLL_BANK, 0);
        if (!this.closed && !this.hasSpawned.isEmpty()) {
            this.sendData(this.hasSpawned.values().toArray(Player.EMPTY_ARRAY));
        }
    }

    public Vector3 getBallVelocity() {
        return new Vector3(this.vx, this.vy, this.vz);
    }

    public void shoot(Vector3 velocity) {
        this.vx = velocity.x;
        this.vy = velocity.y;
        this.vz = velocity.z;
        this.capSpeed();
    }

    private void capSpeed() {
        double horizontal = Math.hypot(this.vx, this.vz);
        if (horizontal > MAX_HORIZONTAL_SPEED) {
            double scale = MAX_HORIZONTAL_SPEED / horizontal;
            this.vx *= scale;
            this.vz *= scale;
        }
        if (this.vy > MAX_VERTICAL_SPEED) {
            this.vy = MAX_VERTICAL_SPEED;
        } else if (this.vy < -MAX_VERTICAL_SPEED) {
            this.vy = -MAX_VERTICAL_SPEED;
        }
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
