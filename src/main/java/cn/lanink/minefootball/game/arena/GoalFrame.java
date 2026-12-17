package cn.lanink.minefootball.game.arena;

import cn.nukkit.math.AxisAlignedBB;
import cn.nukkit.math.SimpleAxisAlignedBB;
import cn.nukkit.math.Vector3;

import java.util.ArrayList;
import java.util.List;

/**
 * 球门框架的碰撞体积，与 goal.geo.json 中 frame 骨骼的方条保持一致；
 * 只覆盖门柱、横梁和侧上框，球门开口与网面保持可通行。
 */
final class GoalFrame {
    // 模型在 goal.geo.json 中的基准尺寸（格）
    private static final double MODEL_WIDTH = 7.0;
    private static final double MODEL_HEIGHT = 3.0;

    // 模型本地空间（未缩放）的球门框架条：[minX, minY, minZ, maxX, maxY, maxZ]，单位为格。
    // 贴地的底部垫条（高 0.0625 格）不参与碰撞，否则服务端拦截会让玩家被小台阶直接挡住。
    private static final double[][] BARS = {
            // 前框：左右门柱与横梁
            {-3.5, 0.0, -0.09375, -3.3125, 3.0, 0.09375},
            {3.3125, 0.0, -0.09375, 3.5, 3.0, 0.09375},
            {-3.3125, 2.8125, -0.09375, 3.3125, 3.0, 0.09375},
            // 后框：左右立柱与顶部横梁
            {-3.5, 0.0, 1.8125, -3.375, 3.0, 1.9375},
            {3.375, 0.0, 1.8125, 3.5, 3.0, 1.9375},
            {-3.375, 2.875, 1.8125, 3.375, 3.0, 1.9375},
            // 连接前后框的侧上框
            {-3.5, 2.875, 0.0625, -3.375, 3.0, 1.8125},
            {3.375, 2.875, 0.0625, 3.5, 3.0, 1.8125}
    };

    private GoalFrame() {
    }

    static List<AxisAlignedBB> boxes(Vector3 origin, float yawDegrees, double goalWidth, double goalHeight) {
        double scaleX = Math.max(0.01, goalWidth / MODEL_WIDTH);
        double scaleY = Math.max(0.01, goalHeight / MODEL_HEIGHT);
        double yaw = Math.toRadians(yawDegrees);
        double cos = Math.cos(yaw);
        double sin = Math.sin(yaw);
        List<AxisAlignedBB> boxes = new ArrayList<>(BARS.length);
        for (double[] bar : BARS) {
            double minX = Double.MAX_VALUE;
            double maxX = -Double.MAX_VALUE;
            double minZ = Double.MAX_VALUE;
            double maxZ = -Double.MAX_VALUE;
            double[] xs = {bar[0] * scaleX, bar[3] * scaleX};
            double[] zs = {bar[2], bar[5]};
            for (double x : xs) {
                for (double z : zs) {
                    double worldX = origin.x + x * cos + z * sin;
                    double worldZ = origin.z + x * sin - z * cos;
                    minX = Math.min(minX, worldX);
                    maxX = Math.max(maxX, worldX);
                    minZ = Math.min(minZ, worldZ);
                    maxZ = Math.max(maxZ, worldZ);
                }
            }
            boxes.add(new SimpleAxisAlignedBB(
                    minX, origin.y + bar[1] * scaleY, minZ,
                    maxX, origin.y + bar[4] * scaleY, maxZ));
        }
        return boxes;
    }
}
