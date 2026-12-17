package cn.lanink.minefootball.game.arena;
import cn.lanink.minefootball.game.Team;
import cn.lanink.minefootball.game.ball.BallMode;

import cn.nukkit.math.AxisAlignedBB;
import cn.nukkit.math.SimpleAxisAlignedBB;
import cn.nukkit.math.Vector3;
import cn.nukkit.utils.ConfigSection;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 单个球场的配置与几何计算。球场是以 center 为中心、沿长轴（x 或 z）对齐的矩形，
 * 两个球门默认位于长轴两端，也可通过配置中的 goals 指定。
 */
public final class Arena {
    static final double MIN_LENGTH = 10.0;
    static final double MIN_WIDTH = 6.0;
    static final double MIN_GOAL_WIDTH = 2.0;
    static final double MIN_GOAL_HEIGHT = 1.0;
    static final double DEFAULT_GOAL_WIDTH = 7.0;
    static final double DEFAULT_GOAL_HEIGHT = 3.0;

    private static final double KICKOFF_ALONG_FACTOR = 0.18;
    private static final double KICKOFF_MAX_ALONG = 8.0;
    private static final double KICKOFF_SPACING = 2.0;

    private final String id;
    private final String name;
    private final String worldName;
    private final double centerX;
    private final double centerY;
    private final double centerZ;
    private final boolean axisX;
    private final BallMode mode;
    private final double length;
    private final double width;
    private final double goalWidth;
    private final double goalHeight;
    private final Vector3 positiveGoal;
    private final Vector3 negativeGoal;
    private final List<Vector3> redSpawns;
    private final List<Vector3> blueSpawns;
    private final List<AxisAlignedBB> positiveGoalFrame;
    private final List<AxisAlignedBB> negativeGoalFrame;

    private Arena(String id, String name, ConfigSection section) {
        this.id = id;
        this.name = name;
        this.worldName = section.getString("world", "world");
        this.centerX = section.getDouble("center.x", 0.5);
        this.centerY = section.getDouble("center.y", 64.0);
        this.centerZ = section.getDouble("center.z", 0.5);
        this.axisX = !"z".equalsIgnoreCase(section.getString("axis", "x"));
        BallMode parsedMode = BallMode.parse(section.getString("mode", BallMode.KICK.getConfigName()));
        this.mode = parsedMode == null ? BallMode.KICK : parsedMode;
        this.length = Math.max(MIN_LENGTH, section.getDouble("length", 40.0));
        this.width = Math.max(MIN_WIDTH, section.getDouble("width", 24.0));
        this.goalWidth = Math.min(width, Math.max(minGoalWidth(this.mode),
                section.getDouble("goal-width", DEFAULT_GOAL_WIDTH)));
        this.goalHeight = Math.max(minGoalHeight(this.mode),
                section.getDouble("goal-height", DEFAULT_GOAL_HEIGHT));

        this.redSpawns = loadPoints(section, "spawns.red");
        this.blueSpawns = loadPoints(section, "spawns.blue");

        Vector3 defaultPositive = new Vector3(
                worldX(length / 2.0, 0), centerY, worldZ(length / 2.0, 0));
        Vector3 defaultNegative = new Vector3(
                worldX(-length / 2.0, 0), centerY, worldZ(-length / 2.0, 0));
        Vector3 positive = defaultPositive;
        Vector3 negative = defaultNegative;
        List<Vector3> configuredGoals = loadPoints(section, "goals");
        if (configuredGoals.size() == 2) {
            Vector3 first = configuredGoals.get(0);
            Vector3 second = configuredGoals.get(1);
            double firstAlong = alongOf(first.x, first.z);
            double secondAlong = alongOf(second.x, second.z);
            if (firstAlong > 0 && secondAlong < 0) {
                positive = first;
                negative = second;
            } else if (firstAlong < 0 && secondAlong > 0) {
                positive = second;
                negative = first;
            }
        }
        this.positiveGoal = positive;
        this.negativeGoal = negative;
        this.positiveGoalFrame = GoalFrame.boxes(positive, goalYawFor(this.axisX, 1), goalWidth, goalHeight);
        this.negativeGoalFrame = GoalFrame.boxes(negative, goalYawFor(this.axisX, -1), goalWidth, goalHeight);
    }

    public static Arena fromSection(String id, ConfigSection section) {
        String name = section.getString("name", id);
        if (name == null || name.isBlank()) {
            name = id;
        }
        return new Arena(id, name, section);
    }

    static double minGoalWidth(BallMode mode) {
        return mode.isHand() ? Math.max(MIN_GOAL_WIDTH, mode.getDiameter() + 0.5) : MIN_GOAL_WIDTH;
    }

    static double minGoalHeight(BallMode mode) {
        return mode.isHand() ? Math.max(MIN_GOAL_HEIGHT, mode.getDiameter() + 0.5) : MIN_GOAL_HEIGHT;
    }

    private static List<Vector3> loadPoints(ConfigSection section, String key) {
        List<Vector3> points = new ArrayList<>();
        for (Object entry : section.getMapList(key)) {
            if (!(entry instanceof Map<?, ?> map)) {
                continue;
            }
            Double x = toDouble(map.get("x"));
            Double y = toDouble(map.get("y"));
            Double z = toDouble(map.get("z"));
            if (x != null && y != null && z != null) {
                points.add(new Vector3(x, y, z));
            }
        }
        return Collections.unmodifiableList(points);
    }

    private static Double toDouble(Object value) {
        return value instanceof Number number ? number.doubleValue() : null;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getWorldName() {
        return worldName;
    }

    public double getCenterY() {
        return centerY;
    }

    public boolean isAxisX() {
        return axisX;
    }

    public BallMode getMode() {
        return this.mode;
    }

    public double getHalfLength() {
        return length / 2.0;
    }

    public double getHalfWidth() {
        return width / 2.0;
    }

    public double getGoalWidth() {
        return goalWidth;
    }

    public double getGoalHeight() {
        return goalHeight;
    }

    public Vector3 ballSpawnPoint() {
        return new Vector3(centerX, centerY + 0.01, centerZ);
    }

    public double alongOf(double x, double z) {
        return axisX ? x - centerX : z - centerZ;
    }

    public double acrossOf(double x, double z) {
        return axisX ? z - centerZ : x - centerX;
    }

    public double worldX(double along, double across) {
        return axisX ? centerX + along : centerX + across;
    }

    public double worldZ(double along, double across) {
        return axisX ? centerZ + across : centerZ + along;
    }

    public double alongVelocity(double vx, double vz) {
        return axisX ? vx : vz;
    }

    public double acrossVelocity(double vx, double vz) {
        return axisX ? vz : vx;
    }

    /**
     * 方块坐标是否位于球场矩形范围内（按整个竖直方向保护）。
     */
    public boolean containsBlockPosition(int x, int z) {
        return Math.abs(alongOf(x, z)) <= getHalfLength()
                && Math.abs(acrossOf(x, z)) <= getHalfWidth();
    }

    /**
     * 球门位置。side > 0 表示长轴正方向那端的球门（红队进攻方向），side < 0 为另一端。
     */
    public Vector3 goalPosition(int side) {
        return side > 0 ? this.positiveGoal : this.negativeGoal;
    }

    public double goalAlong(int side) {
        Vector3 goal = this.goalPosition(side);
        return this.alongOf(goal.x, goal.z);
    }

    public List<Vector3> spawns(Team team) {
        return team == Team.RED ? this.redSpawns : this.blueSpawns;
    }

    /**
     * 判断移动是否进入球门框架条。使用起止碰撞箱的包络范围做扫掠检测，
     * 防止单次移动跨过较薄的门柱/横梁造成穿模；原本就处于框架内的位置允许移出，避免玩家被卡死。
     */
    public boolean blocksGoalFrame(AxisAlignedBB from, AxisAlignedBB to) {
        AxisAlignedBB swept = sweptBox(from, to);
        return blocksAnyBar(this.positiveGoalFrame, from, swept)
                || blocksAnyBar(this.negativeGoalFrame, from, swept);
    }

    private static AxisAlignedBB sweptBox(AxisAlignedBB from, AxisAlignedBB to) {
        return new SimpleAxisAlignedBB(
                Math.min(from.getMinX(), to.getMinX()),
                Math.min(from.getMinY(), to.getMinY()),
                Math.min(from.getMinZ(), to.getMinZ()),
                Math.max(from.getMaxX(), to.getMaxX()),
                Math.max(from.getMaxY(), to.getMaxY()),
                Math.max(from.getMaxZ(), to.getMaxZ()));
    }

    private static boolean blocksAnyBar(List<AxisAlignedBB> frame, AxisAlignedBB from, AxisAlignedBB to) {
        for (AxisAlignedBB bar : frame) {
            if (bar.intersectsWith(to) && !bar.intersectsWith(from)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断球是否处于指定球门（side: +1 正长轴端，-1 负长轴端）的开口范围内（已按球半径收缩，球整体通过才算进门）。
     */
    public boolean inGoalMouth(int side, double across, double ballBottomY, double radius) {
        Vector3 goal = this.goalPosition(side);
        double goalAcross = this.acrossOf(goal.x, goal.z);
        return Math.abs(across - goalAcross) <= this.goalWidth / 2.0 - radius
                && ballBottomY >= goal.y - 0.5
                && ballBottomY + radius * 2.0 <= goal.y + this.goalHeight;
    }

    public Vector3 kickoffPosition(Team team, int index, int count) {
        double ownSide = -team.getAttackSign();
        double along = ownSide * Math.min(length * KICKOFF_ALONG_FACTOR, KICKOFF_MAX_ALONG);
        double across = (index - (count - 1) / 2.0) * KICKOFF_SPACING;
        double acrossLimit = Math.max(0.0, getHalfWidth() - 1.0);
        across = Math.max(-acrossLimit, Math.min(acrossLimit, across));
        return new Vector3(worldX(along, across), centerY, worldZ(along, across));
    }

    public float kickoffYaw(Team team) {
        double dir = team.getAttackSign();
        double dirX = axisX ? dir : 0.0;
        double dirZ = axisX ? 0.0 : dir;
        return (float) Math.toDegrees(Math.atan2(-dirX, dirZ));
    }

    /**
     * side 表示进攻方向，因此正方向球门由蓝队防守，负方向球门由红队防守。
     */
    public static Team goalOwnerFor(double side) {
        return side > 0 ? Team.BLUE : Team.RED;
    }

    public static float goalYawFor(boolean axisX, double side) {
        if (axisX) {
            return side > 0 ? 90.0f : -90.0f;
        }
        return side > 0 ? 180.0f : 0.0f;
    }

    public float goalYaw(double side) {
        return goalYawFor(this.axisX, side);
    }
}
