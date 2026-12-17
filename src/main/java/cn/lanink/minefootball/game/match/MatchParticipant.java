package cn.lanink.minefootball.game.match;
import cn.lanink.minefootball.game.Team;

import cn.nukkit.level.Level;
import cn.nukkit.lang.LangCode;
import cn.nukkit.level.Location;
import cn.nukkit.math.AxisAlignedBB;
import cn.nukkit.math.Vector3;

import java.util.UUID;

/**
 * 比赛中的可碰撞参赛者：真人玩家与机器人共用同一套球物理、开球传送和场地统计。
 */
public interface MatchParticipant {
    UUID getUniqueId();

    String getName();

    Team getTeam();

    default boolean isBot() {
        return false;
    }

    boolean isActive();

    boolean isInLevel(Level level);

    Vector3 getPosition();

    AxisAlignedBB getBoundingBox();

    void teleport(Location location);

    String rosterLabel(LangCode lang);
}
