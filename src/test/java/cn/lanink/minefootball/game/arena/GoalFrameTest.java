package cn.lanink.minefootball.game.arena;
import cn.lanink.minefootball.game.arena.Arena;

import cn.nukkit.math.AxisAlignedBB;
import cn.nukkit.math.SimpleAxisAlignedBB;
import cn.nukkit.math.Vector3;
import cn.nukkit.utils.ConfigSection;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GoalFrameTest {
    private static final double WIDTH = 7.0;
    private static final double HEIGHT = 3.0;

    @Test
    public void frontFrameBlocksPostAndCrossbarButMouthPasses() {
        List<AxisAlignedBB> frame = GoalFrame.boxes(new Vector3(0, 64, 0), 0, WIDTH, HEIGHT);

        assertTrue(blocks(frame,
                playerBox(-3.4, 64, 0.5),
                playerBox(-3.4, 64, 0.3)));
        assertTrue(blocks(frame,
                playerBox(0, 65.1, 0.5),
                playerBox(0, 65.1, 0.3)));
        assertFalse(blocks(frame,
                playerBox(0, 64, 0.5),
                playerBox(0, 64, 0.3)));
    }

    @Test
    public void mouthAllowsCrossingTheGoalLine() {
        List<AxisAlignedBB> frame = GoalFrame.boxes(new Vector3(0, 64, 0), 0, WIDTH, HEIGHT);

        assertFalse(blocks(frame,
                playerBox(0, 64, 0.25),
                playerBox(0, 64, 0.05)));
        assertFalse(blocks(frame,
                playerBox(0, 64, -0.25),
                playerBox(0, 64, -0.05)));
    }

    @Test
    public void backFrameFollowsGoalRotation() {
        List<AxisAlignedBB> frame = GoalFrame.boxes(new Vector3(0, 64, 0), 90, WIDTH, HEIGHT);

        // yaw 90 时模型 +z 指向世界 +x，后框位于球门线后方
        assertTrue(blocks(frame,
                playerBox(1.3, 64, 3.4),
                playerBox(1.6, 64, 3.4)));
        assertFalse(blocks(frame,
                playerBox(1.3, 64, 0),
                playerBox(1.6, 64, 0)));
    }

    @Test
    public void alreadyInsideFrameCanMoveOut() {
        List<AxisAlignedBB> frame = GoalFrame.boxes(new Vector3(0, 64, 0), 0, WIDTH, HEIGHT);

        assertFalse(blocks(frame,
                playerBox(-3.4, 64, 0),
                playerBox(-3.4, 64, 0.5)));
    }

    @Test
    public void sweptMoveCannotTunnelThroughFrontPost() {
        Arena arena = testArena();

        // 正方向球门位于 x=10、yaw=90，前门柱在 z≈±3.4；一步从柱前跨到柱后应被拦截
        assertTrue(arena.blocksGoalFrame(
                playerBox(9.5, 64, 3.4),
                playerBox(10.5, 64, 3.4)));
        assertFalse(arena.blocksGoalFrame(
                playerBox(9.5, 64, 0),
                playerBox(10.5, 64, 0)));
    }

    private static Arena testArena() {
        ConfigSection section = new ConfigSection();
        section.set("world", "world");
        section.set("center.x", 0.0);
        section.set("center.y", 64.0);
        section.set("center.z", 0.0);
        section.set("length", 20.0);
        section.set("width", 24.0);
        section.set("goal-width", 7.0);
        section.set("goal-height", 3.0);
        return Arena.fromSection("test", section);
    }

    private static boolean blocks(List<AxisAlignedBB> frame, AxisAlignedBB from, AxisAlignedBB to) {
        for (AxisAlignedBB bar : frame) {
            if (bar.intersectsWith(to) && !bar.intersectsWith(from)) {
                return true;
            }
        }
        return false;
    }

    private static AxisAlignedBB playerBox(double x, double y, double z) {
        double half = 0.3;
        return new SimpleAxisAlignedBB(
                x - half, y, z - half,
                x + half, y + 1.8, z + half);
    }
}
