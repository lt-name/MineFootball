package cn.lanink.minefootball.entity;

import cn.lanink.minefootball.game.Team;
import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.custom.CustomEntity;
import cn.nukkit.entity.custom.EntityDefinition;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.nbt.tag.CompoundTag;

/**
 * 用于展示的静态球门，模型基础尺寸为 7 × 3 × 2 格，通过实体属性驱动客户端骨骼缩放。
 */
public final class GoalEntity extends Entity implements CustomEntity {
    public static final EntityDefinition DEF = EntityDefinition.builder()
            .identifier("minefootball:goal")
            .spawnEgg(false)
            .implementation(GoalEntity.class)
            .build();

    public static final float MODEL_WIDTH = 7.0f;
    public static final float MODEL_HEIGHT = 3.0f;
    public static final String PROPERTY_WIDTH_SCALE = "minefootball:goal_width_scale";
    public static final String PROPERTY_HEIGHT_SCALE = "minefootball:goal_height_scale";
    public static final String PROPERTY_TEAM = "minefootball:goal_team";
    public static final float MAX_SCALE = 16.0f;

    private float widthScale = 1.0f;
    private float heightScale = 1.0f;

    public GoalEntity(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
    }

    @Override
    protected void initEntity() {
        super.initEntity();
        this.fireProof = true;
        // 球门由球场配置/设置会话管理并动态重建，不写入区块存档，避免重启后重复残留。
        this.setCanBeSavedWithChunk(false);
        this.setImmobile(true);
        this.setDataFlag(DATA_FLAGS, DATA_FLAG_HAS_COLLISION, false, false);
        this.setDataFlag(DATA_FLAGS, DATA_FLAG_GRAVITY, false, false);
    }

    /**
     * 设置球框颜色对应的队伍，0 对应红色贴图，1 对应蓝色贴图。
     */
    public void setTeam(Team team) {
        this.setFloatEntityProperty(PROPERTY_TEAM, team == Team.BLUE ? 1.0f : 0.0f);
        if (!this.closed && !this.hasSpawned.isEmpty()) {
            this.sendData(this.hasSpawned.values().toArray(Player.EMPTY_ARRAY));
        }
    }

    /**
     * 设置球门展示尺寸（格），模型会按 7 × 3 基准尺寸等比缩放。
     */
    public void setGoalSize(float width, float height) {
        float newWidthScale = Math.min(MAX_SCALE, Math.max(0.01f, width / MODEL_WIDTH));
        float newHeightScale = Math.min(MAX_SCALE, Math.max(0.01f, height / MODEL_HEIGHT));
        if (this.widthScale == newWidthScale && this.heightScale == newHeightScale) {
            return;
        }
        this.widthScale = newWidthScale;
        this.heightScale = newHeightScale;
        this.setFloatEntityProperty(PROPERTY_WIDTH_SCALE, newWidthScale);
        this.setFloatEntityProperty(PROPERTY_HEIGHT_SCALE, newHeightScale);
        if (!this.closed && !this.hasSpawned.isEmpty()) {
            this.sendData(this.hasSpawned.values().toArray(Player.EMPTY_ARRAY));
        }
    }

    @Override
    public int getNetworkId() {
        return this.getEntityDefinition().getRuntimeId();
    }

    @Override
    public EntityDefinition getEntityDefinition() {
        return DEF;
    }

    // 展示实体只保留极小碰撞箱，避免挡住球门开口或干扰足球移动。
    @Override
    public float getHeight() {
        return 0.1f;
    }

    @Override
    public float getWidth() {
        return 0.1f;
    }

    @Override
    public float getLength() {
        return 0.1f;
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
    public boolean onUpdate(int currentTick) {
        return !this.closed;
    }
}
