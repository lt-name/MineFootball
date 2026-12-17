package cn.lanink.minefootball.game.match;
import cn.lanink.minefootball.game.Team;
import cn.lanink.minefootball.game.arena.Arena;
import cn.lanink.minefootball.lang.I18n;

import cn.lanink.minefootball.ai.BotAI;
import cn.lanink.minefootball.ai.BotDifficulty;
import cn.lanink.minefootball.entity.BotEntity;
import cn.nukkit.entity.Entity;
import cn.nukkit.level.Level;
import cn.nukkit.level.Location;
import cn.nukkit.lang.LangCode;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.AxisAlignedBB;
import cn.nukkit.math.Vector3;

import java.util.UUID;

public final class BotParticipant implements MatchParticipant {
    private final UUID id;
    private final String name;
    private final Team team;
    private final BotDifficulty difficulty;

    private BotEntity entity;
    private BotAI ai;

    public BotParticipant(UUID id, String name, Team team, BotDifficulty difficulty) {
        this.id = id;
        this.name = name;
        this.team = team;
        this.difficulty = difficulty;
    }

    public BotDifficulty getDifficulty() {
        return this.difficulty;
    }

    public BotAI getAI() {
        return this.ai;
    }

    public boolean isEntity(Entity candidate) {
        return this.entity != null && this.entity == candidate;
    }

    public boolean spawn(Level level, Vector3 position, float yaw, Arena arena) {
        if (this.isActive()) {
            return true;
        }
        FullChunk chunk = level.getChunk(position.getChunkX(), position.getChunkZ(), true);
        if (chunk == null || chunk.getProvider() == null) {
            return false;
        }
        BotEntity bot = new BotEntity(chunk, Entity.getDefaultNBT(position));
        bot.bindArena(arena);
        bot.setBotName(this.team.getColorCode() + this.name);
        bot.setRotation(yaw, 0);
        TeamArmor.equip(bot, this.team);
        bot.spawnToAll();
        this.entity = bot;
        this.ai = new BotAI(this, bot);
        return true;
    }

    public void despawn() {
        this.ai = null;
        if (this.entity != null) {
            if (!this.entity.closed) {
                this.entity.close();
            }
            this.entity = null;
        }
    }

    @Override
    public UUID getUniqueId() {
        return this.id;
    }

    @Override
    public String getName() {
        return this.name;
    }

    @Override
    public Team getTeam() {
        return this.team;
    }

    @Override
    public boolean isBot() {
        return true;
    }

    @Override
    public boolean isActive() {
        return this.entity != null && !this.entity.closed;
    }

    @Override
    public boolean isInLevel(Level level) {
        return this.isActive() && this.entity.getLevel() == level;
    }

    @Override
    public Vector3 getPosition() {
        if (this.entity == null) {
            return null;
        }
        return new Vector3(this.entity.x, this.entity.y, this.entity.z);
    }

    @Override
    public AxisAlignedBB getBoundingBox() {
        return this.entity == null ? null : this.entity.getBoundingBox();
    }

    @Override
    public void teleport(Location location) {
        if (this.entity == null || this.entity.closed) {
            return;
        }
        this.entity.teleportTo(location);
        if (this.ai != null) {
            this.ai.resetAfterTeleport();
        }
    }

    @Override
    public String rosterLabel(LangCode lang) {
        return I18n.tr(lang, "minefootball.match.roster.bot", this.name, this.difficulty);
    }
}
