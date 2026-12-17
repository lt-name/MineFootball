package cn.lanink.minefootball.ai;

import cn.lanink.minefootball.game.arena.Arena;
import cn.lanink.minefootball.game.Team;
import cn.nukkit.math.Vector3;

import java.util.List;
import java.util.UUID;

/**
 * 某个 tick 的公开比赛状态快照，AI 只基于这些信息决策。
 */
public record AiSnapshot(Arena arena, Vector3 ballPosition, Vector3 ballVelocity, List<AiActor> actors) {

    public record AiActor(UUID id, Team team, boolean bot, Vector3 position) {
    }
}
