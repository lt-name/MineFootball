package cn.lanink.minefootball.game.ball;
import cn.lanink.minefootball.game.arena.Arena;

import cn.nukkit.utils.ConfigSection;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class BallModeTest {
    @Test
    public void parseSupportsConfigNamesAndAliases() {
        assertEquals(BallMode.KICK, BallMode.parse("kick"));
        assertEquals(BallMode.KICK, BallMode.parse("football"));
        assertEquals(BallMode.HAND, BallMode.parse("hand"));
        assertEquals(BallMode.HAND, BallMode.parse("handball"));
        assertEquals(BallMode.HAND, BallMode.parse("手打"));
        assertNull(BallMode.parse("unknown"));
        assertNull(BallMode.parse(null));
    }

    @Test
    public void handModeUsesDoubledPlayerHeightAndStrongerWallBounce() {
        assertEquals(3.6, BallMode.HAND.getDiameter(), 1e-6);
        assertEquals(BallPhysics.HAND_DIAMETER / 2.0, BallMode.HAND.getRadius(), 1e-6);
        assertTrue(BallMode.HAND.getBounce() > BallMode.KICK.getBounce());
        assertFalse(BallMode.HAND.kicksOnContact());
        assertTrue(BallMode.KICK.kicksOnContact());
    }

    @Test
    public void arenaDefaultsToKickModeAndReadsHandMode() {
        ConfigSection legacy = new ConfigSection();
        legacy.set("world", "world");
        assertEquals(BallMode.KICK, Arena.fromSection("legacy", legacy).getMode());

        ConfigSection hand = new ConfigSection();
        hand.set("world", "world");
        hand.set("mode", "hand");
        assertEquals(BallMode.HAND, Arena.fromSection("hand", hand).getMode());

        ConfigSection invalid = new ConfigSection();
        invalid.set("world", "world");
        invalid.set("mode", "nope");
        assertEquals(BallMode.KICK, Arena.fromSection("invalid", invalid).getMode());
    }
}
