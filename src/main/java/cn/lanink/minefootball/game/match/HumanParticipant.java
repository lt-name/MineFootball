package cn.lanink.minefootball.game.match;
import cn.lanink.minefootball.game.Team;

import cn.nukkit.Player;
import cn.nukkit.PlayerFood;
import cn.nukkit.level.Level;
import cn.nukkit.level.Location;
import cn.nukkit.lang.LangCode;
import cn.nukkit.math.AxisAlignedBB;
import cn.nukkit.math.Vector3;

import java.util.UUID;

public final class HumanParticipant implements MatchParticipant {
    private final Player player;
    private final Team team;

    public HumanParticipant(Player player, Team team) {
        this.player = player;
        this.team = team;
    }

    public Player getPlayer() {
        return this.player;
    }

    @Override
    public UUID getUniqueId() {
        return this.player.getUniqueId();
    }

    @Override
    public String getName() {
        return this.player.getName();
    }

    @Override
    public Team getTeam() {
        return this.team;
    }

    @Override
    public boolean isActive() {
        return this.player.isOnline() && !this.player.isClosed();
    }

    @Override
    public boolean isInLevel(Level level) {
        return this.player.getLevel() == level;
    }

    @Override
    public Vector3 getPosition() {
        return new Vector3(this.player.x, this.player.y, this.player.z);
    }

    @Override
    public AxisAlignedBB getBoundingBox() {
        return this.player.getBoundingBox();
    }

    @Override
    public void teleport(Location location) {
        this.player.teleport(location);
    }

    public void ensureFullVitals() {
        float maxHealth = this.player.getMaxHealth();
        if (this.player.getHealth() < maxHealth) {
            this.player.setHealth(maxHealth);
        }
        PlayerFood food = this.player.getFoodData();
        int maxFood = food.getMaxLevel();
        if (food.getLevel() < maxFood || food.getFoodSaturationLevel() < maxFood) {
            food.setLevel(maxFood, maxFood);
        }
    }

    @Override
    public String rosterLabel(LangCode lang) {
        return this.player.getName();
    }
}
