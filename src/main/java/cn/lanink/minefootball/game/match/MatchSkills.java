package cn.lanink.minefootball.game.match;
import cn.lanink.minefootball.game.ball.BallMode;
import cn.lanink.minefootball.lang.I18n;

import cn.lanink.minefootball.entity.FootballEntity;
import cn.nukkit.Player;
import cn.nukkit.entity.data.EntityMovementSpeedModifier;
import cn.nukkit.inventory.PlayerInventory;
import cn.nukkit.item.Item;
import cn.nukkit.math.Vector3;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 单场比赛的真人技能运行时状态。冷却与加速效果随比赛结束或玩家退出一起清理。
 */
final class MatchSkills {
    private static final String SPEED_MODIFIER = "minefootball:sprint";
    private static final int SPRINT_DURATION_TICKS = 60;
    private static final float SPRINT_MULTIPLIER = 1.5f;
    private static final double TACKLE_IMPULSE = 0.65;
    private static final double POWER_SHOT_SPEED = 20.0;
    private static final double LOB_SHOT_SPEED = 12.0;
    private static final double LOB_SHOT_LIFT = 10.5;

    private final ArenaMatch match;
    private final Map<UUID, PlayerSkillState> states = new HashMap<>();

    MatchSkills(ArenaMatch match) {
        this.match = match;
    }

    void start() {
        this.stop();
        for (Player player : this.match.onlinePlayers()) {
            this.states.put(player.getUniqueId(), new PlayerSkillState(player));
            this.giveItems(player);
        }
    }

    void stop() {
        for (PlayerSkillState state : this.states.values()) {
            resetPlayer(state.player);
        }
        this.states.clear();
    }

    void clear(Player player) {
        this.states.remove(player.getUniqueId());
        resetPlayer(player);
    }

    void tick() {
        for (PlayerSkillState state : this.states.values()) {
            state.tick();
        }
    }

    boolean use(Player player, Item item) {
        SkillType skill = SkillType.fromItem(item);
        if (skill == null) {
            return false;
        }
        if (!this.match.canUseSkills()) {
            player.sendActionBar(I18n.tr(player, "minefootball.skill.action.useOnlyInMatch"));
            return true;
        }
        if (skill.usesBall()) {
            player.sendActionBar(I18n.tr(player, "minefootball.skill.action.ballAuto", skill));
            return true;
        }
        PlayerSkillState state = this.states.get(player.getUniqueId());
        if (state == null) {
            return true;
        }
        int cooldown = state.cooldowns.getOrDefault(skill, 0);
        if (cooldown > 0) {
            player.sendActionBar(I18n.tr(player, "minefootball.skill.action.cooldown", skill, seconds(cooldown)));
            return true;
        }
        boolean activated = skill == SkillType.SPRINT
                ? this.activateSprint(player, state)
                : this.activateTackle(player);
        if (activated) {
            state.cooldowns.put(skill, skill.getCooldownTicks());
            player.sendActionBar(I18n.tr(player, "minefootball.skill.action.used", skill));
        }
        return true;
    }

    boolean tryShot(Player player, FootballEntity ball) {
        SkillType skill = SkillType.fromItem(player.getInventory().getItemInHand());
        if (skill == null || !skill.usesBall() || !this.match.canUseSkills()) {
            return false;
        }
        PlayerSkillState state = this.states.get(player.getUniqueId());
        if (state == null || state.cooldowns.getOrDefault(skill, 0) > 0) {
            return false;
        }
        this.shoot(player, ball, skill == SkillType.LOB_SHOT);
        state.cooldowns.put(skill, skill.getCooldownTicks());
        player.sendActionBar(I18n.tr(player, "minefootball.skill.action.shot", skill));
        return true;
    }

    String statusText(Player player) {
        SkillType skill = SkillType.fromItem(player.getInventory().getItemInHand());
        PlayerSkillState state = this.states.get(player.getUniqueId());
        if (skill == null || state == null) {
            return "";
        }
        if (skill == SkillType.SPRINT && state.speedTicks > 0) {
            return I18n.tr(player, "minefootball.skill.status.sprint",
                    String.format("%.1f", state.speedTicks / 20.0));
        }
        int cooldown = state.cooldowns.getOrDefault(skill, 0);
        if (cooldown <= 0 && skill.usesBall()) {
            return I18n.tr(player, "minefootball.skill.status.ball", skill);
        }
        if (cooldown > 0) {
            return I18n.tr(player, "minefootball.skill.status.cooldown", skill, seconds(cooldown));
        }
        return I18n.tr(player, "minefootball.skill.status.ready", skill);
    }

    private boolean activateSprint(Player player, PlayerSkillState state) {
        state.speedTicks = SPRINT_DURATION_TICKS;
        player.addMovementSpeedModifier(EntityMovementSpeedModifier.of(
                SPEED_MODIFIER, SPRINT_MULTIPLIER, EntityMovementSpeedModifier.Operation.MULTIPLY));
        return true;
    }

    private boolean activateTackle(Player player) {
        if (!player.isOnGround()) {
            player.sendActionBar(I18n.tr(player, "minefootball.skill.action.tackleAir"));
            return false;
        }
        Vector3 direction = horizontalDirection(player);
        if (!player.setMotion(direction.multiply(TACKLE_IMPULSE))) {
            player.sendActionBar(I18n.tr(player, "minefootball.skill.action.tackleCancelled"));
            return false;
        }
        return true;
    }

    private void shoot(Player player, FootballEntity ball, boolean lob) {
        Vector3 direction = horizontalDirection(player);
        if (lob) {
            ball.shoot(new Vector3(direction.x * LOB_SHOT_SPEED, LOB_SHOT_LIFT, direction.z * LOB_SHOT_SPEED));
        } else {
            double lift = Math.max(1.2, -Math.sin(Math.toRadians(player.getPitch())) * 8.0);
            ball.shoot(new Vector3(direction.x * POWER_SHOT_SPEED, lift, direction.z * POWER_SHOT_SPEED));
        }
    }

    private void giveItems(Player player) {
        PlayerInventory inventory = player.getInventory();
        boolean handMode = this.match.mode() == BallMode.HAND;
        for (SkillType skill : SkillType.values()) {
            if (handMode && skill.usesBall()) {
                continue;
            }
            inventory.setItem(skill.ordinal(), skill.createItem(I18n.lang(player)));
        }
        inventory.setHeldItemSlot(0);
    }

    private static void resetPlayer(Player player) {
        player.removeMovementSpeedModifier(SPEED_MODIFIER);
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (SkillType.fromItem(inventory.getItem(slot)) != null) {
                inventory.setItem(slot, Item.AIR_ITEM.clone());
            }
        }
    }

    private static Vector3 horizontalDirection(Player player) {
        double yaw = Math.toRadians(player.getYaw());
        return new Vector3(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    private static int seconds(int ticks) {
        return (ticks + 19) / 20;
    }

    private static final class PlayerSkillState {
        private final Player player;
        private final EnumMap<SkillType, Integer> cooldowns = new EnumMap<>(SkillType.class);
        private int speedTicks;

        private PlayerSkillState(Player player) {
            this.player = player;
        }

        private void tick() {
            this.cooldowns.replaceAll((skill, ticks) -> Math.max(0, ticks - 1));
            if (this.speedTicks > 0 && --this.speedTicks == 0) {
                this.player.removeMovementSpeedModifier(SPEED_MODIFIER);
            }
        }
    }
}
