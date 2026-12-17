package cn.lanink.minefootball.entity;

import cn.lanink.minefootball.game.arena.Arena;
import cn.nukkit.entity.EntityHuman;
import cn.nukkit.entity.data.Skin;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.level.Location;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.AxisAlignedBB;
import cn.nukkit.math.SimpleAxisAlignedBB;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;

/**
 * 服务端权威的机器人身体：位置完全由 AI 驱动，不依赖客户端输入，也不写入区块存档。
 */
public final class BotEntity extends EntityHuman {
    private static final float WIDTH = 0.6f;
    private static final float HEIGHT = 1.8f;
    private static final double TICK_SECONDS = 0.05;
    private static final double STEP_HEIGHT = 0.6;
    private static final double SPRINT_SPEED_THRESHOLD = 4.3;

    private Arena arena;

    public BotEntity(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
    }

    @Override
    protected void initEntity() {
        this.setSkin(new Skin().getDefaultSkin());
        super.initEntity();
        this.fireProof = true;
        this.setCanBeSavedWithChunk(false);
        this.setDataFlag(DATA_FLAGS, DATA_FLAG_HAS_COLLISION, false, false);
        this.setDataFlag(DATA_FLAGS, DATA_FLAG_GRAVITY, false, false);
    }

    @Override
    public float getWidth() {
        return WIDTH;
    }

    @Override
    public float getLength() {
        return WIDTH;
    }

    @Override
    public float getHeight() {
        return HEIGHT;
    }

    @Override
    protected double getStepHeight() {
        return STEP_HEIGHT;
    }

    @Override
    public boolean attack(EntityDamageEvent source) {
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
        // 位置同步已足够，禁止客户端再按服务端速度包模拟机器人运动。
    }

    public void bindArena(Arena arena) {
        this.arena = arena;
    }

    public void setBotName(String nameTag) {
        this.setNameTag(nameTag);
        this.setNameTagVisible(true);
        this.setNameTagAlwaysVisible(true);
    }

    public void moveKinematic(double velocityX, double velocityZ, float yaw) {
        if (this.closed) {
            return;
        }
        double dx = velocityX * TICK_SECONDS;
        double dz = velocityZ * TICK_SECONDS;
        this.setSprinting(Math.hypot(velocityX, velocityZ) > SPRINT_SPEED_THRESHOLD);
        if (dx != 0 || dz != 0) {
            this.moveAvoidingGoalFrame(dx, dz);
        }
        // dy=0 的平面移动不会保留着地标记，而 Human 的跑步动画依赖该状态。
        this.onGround = true;
        this.setRotation(yaw, 0);
        this.updateMovement();
    }

    private void moveAvoidingGoalFrame(double dx, double dz) {
        if (this.arena == null) {
            this.move(dx, 0, dz);
            return;
        }
        if (!this.arena.blocksGoalFrame(this.bodyBoxAt(this.x, this.z), this.bodyBoxAt(this.x + dx, this.z))) {
            this.move(dx, 0, 0);
        }
        if (!this.arena.blocksGoalFrame(this.bodyBoxAt(this.x, this.z), this.bodyBoxAt(this.x, this.z + dz))) {
            this.move(0, 0, dz);
        }
    }

    private AxisAlignedBB bodyBoxAt(double x, double z) {
        double half = WIDTH / 2.0;
        return new SimpleAxisAlignedBB(
                x - half, this.y, z - half,
                x + half, this.y + HEIGHT, z + half);
    }

    public void teleportTo(Location location) {
        if (this.closed || location == null) {
            return;
        }
        this.teleport(location);
    }

    @Override
    public boolean onUpdate(int currentTick) {
        if (this.closed) {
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
        this.updateMovement();
        return true;
    }
}
