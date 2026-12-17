package cn.lanink.minefootball.ai;

import cn.lanink.minefootball.game.Team;
import cn.nukkit.math.Vector3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 每支队伍的机器人角色协调：同一时刻只安排一个机器人主动抢球。
 */
public final class TeamAI {
    private static final int ROLE_INTERVAL_TICKS = 4;
    private static final double HUMAN_YIELD_MARGIN = 1.5;

    private record Assignment(BotRole role, double lane) {
    }

    private final Team team;
    private final Map<UUID, Assignment> assignments = new HashMap<>();
    private UUID chaserId;
    private int tickCounter;

    public TeamAI(Team team) {
        this.team = team;
    }

    public void reset() {
        this.assignments.clear();
        this.chaserId = null;
        this.tickCounter = 0;
    }

    public void tick(AiSnapshot snapshot, List<BotAI> bots) {
        if (bots.isEmpty()) {
            return;
        }
        if (this.tickCounter++ % ROLE_INTERVAL_TICKS == 0 || this.hasMissingAssignment(bots)) {
            this.reassign(snapshot, bots);
        }
        for (BotAI bot : bots) {
            Assignment assignment = this.assignments.get(bot.getUniqueId());
            if (assignment == null) {
                continue;
            }
            bot.assignRole(assignment.role(), assignment.lane());
            bot.update(snapshot);
        }
    }

    private boolean hasMissingAssignment(List<BotAI> bots) {
        for (BotAI bot : bots) {
            if (!this.assignments.containsKey(bot.getUniqueId())) {
                return true;
            }
        }
        return false;
    }

    private void reassign(AiSnapshot snapshot, List<BotAI> bots) {
        Map<UUID, Assignment> next = new HashMap<>();
        BotAI keeper = bots.size() >= 2 ? bots.get(bots.size() - 1) : null;
        if (keeper != null) {
            next.put(keeper.getUniqueId(), new Assignment(BotRole.GOALKEEPER, 0.0));
        }

        List<BotAI> fieldBots = new ArrayList<>();
        for (BotAI bot : bots) {
            if (bot != keeper) {
                fieldBots.add(bot);
            }
        }
        BotAI selectedChaser = this.selectChaser(snapshot, fieldBots);
        if (selectedChaser != null) {
            next.put(selectedChaser.getUniqueId(), new Assignment(BotRole.CHASER, 0.0));
        }

        List<BotAI> others = new ArrayList<>();
        for (BotAI bot : fieldBots) {
            if (bot != selectedChaser) {
                others.add(bot);
            }
        }
        this.assignFormation(snapshot, others, next);
        this.chaserId = selectedChaser == null ? null : selectedChaser.getUniqueId();
        this.assignments.clear();
        this.assignments.putAll(next);
    }

    private BotAI selectChaser(AiSnapshot snapshot, List<BotAI> fieldBots) {
        if (fieldBots.isEmpty()) {
            return null;
        }
        BotAI nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (BotAI bot : fieldBots) {
            double distance = planarDistance(bot.getPosition(), snapshot.ballPosition());
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = bot;
            }
        }
        double nearestHuman = this.nearestHumanDistance(snapshot);
        if (nearestHuman + HUMAN_YIELD_MARGIN < nearestDistance) {
            return null;
        }
        BotAI current = this.findBot(fieldBots, this.chaserId);
        if (current == null) {
            return nearest;
        }
        double currentDistance = planarDistance(current.getPosition(), snapshot.ballPosition());
        if (currentDistance <= nearestDistance * 1.25 + 0.6) {
            return current;
        }
        return nearest;
    }

    private void assignFormation(AiSnapshot snapshot, List<BotAI> others, Map<UUID, Assignment> target) {
        int count = others.size();
        if (count == 0) {
            return;
        }
        others.sort(Comparator.comparing(bot -> bot.getUniqueId().toString()));
        double ballAlong = snapshot.arena().alongOf(
                snapshot.ballPosition().x, snapshot.ballPosition().z);
        boolean attackingHalf = ballAlong * this.team.getAttackSign() > 0;
        int supportCount = attackingHalf ? (count + 1) / 2 : count / 2;
        List<BotAI> supports = new ArrayList<>();
        List<BotAI> defenders = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            if (i < supportCount) {
                supports.add(others.get(i));
            } else {
                defenders.add(others.get(i));
            }
        }
        this.assignLanes(supports, BotRole.SUPPORT, 0.4, target);
        this.assignLanes(defenders, BotRole.DEFENDER, 0.15, target);
    }

    private void assignLanes(List<BotAI> bots, BotRole role, double width,
                             Map<UUID, Assignment> target) {
        int count = bots.size();
        for (int i = 0; i < count; i++) {
            double lane = count <= 1 ? 0.0 : -width + 2.0 * width * i / (count - 1);
            target.put(bots.get(i).getUniqueId(), new Assignment(role, lane));
        }
    }

    private BotAI findBot(List<BotAI> bots, UUID id) {
        if (id == null) {
            return null;
        }
        for (BotAI bot : bots) {
            if (bot.getUniqueId().equals(id)) {
                return bot;
            }
        }
        return null;
    }

    private double nearestHumanDistance(AiSnapshot snapshot) {
        double nearest = Double.MAX_VALUE;
        for (AiSnapshot.AiActor actor : snapshot.actors()) {
            if (actor.team() != this.team || actor.bot()) {
                continue;
            }
            double distance = planarDistance(actor.position(), snapshot.ballPosition());
            if (distance < nearest) {
                nearest = distance;
            }
        }
        return nearest;
    }

    private static double planarDistance(Vector3 first, Vector3 second) {
        return Math.hypot(first.x - second.x, first.z - second.z);
    }
}
