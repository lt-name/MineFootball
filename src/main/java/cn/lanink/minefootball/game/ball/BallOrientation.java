package cn.lanink.minefootball.game.ball;

/**
 * 足球渲染姿态，使用 Bedrock 动画所需的 ZYX 欧拉角。
 * 内部四元数使用世界坐标；Bedrock 模型空间的 X 轴与世界相反，
 * 因此输出时需要把四元数从 (x, y, z, w) 转为 (x, -y, -z, w)。
 */
public final class BallOrientation {
    private final double radius;
    private double x;
    private double y;
    private double z;
    private double w = 1;

    public BallOrientation() {
        this(BallPhysics.RADIUS);
    }

    public BallOrientation(double radius) {
        this.radius = Math.max(0.01, radius);
    }

    public void reset() {
        this.x = 0;
        this.y = 0;
        this.z = 0;
        this.w = 1;
    }

    public boolean roll(double dx, double dz) {
        double distanceSquared = dx * dx + dz * dz;
        if (distanceSquared < 1e-10) {
            return false;
        }

        double distance = Math.sqrt(distanceSquared);
        double halfAngle = distance / (2 * this.radius);
        double sin = Math.sin(halfAngle) / distance;
        double spinX = dz * sin;
        double spinZ = -dx * sin;
        double spinW = Math.cos(halfAngle);

        // 新增旋转位于世界坐标系，必须左乘，转向时才不会重解释之前的姿态。
        double nextX = spinW * this.x + spinX * this.w - spinZ * this.y;
        double nextY = spinW * this.y - spinX * this.z + spinZ * this.x;
        double nextZ = spinW * this.z + spinX * this.y + spinZ * this.w;
        double nextW = spinW * this.w - spinX * this.x - spinZ * this.z;
        double inverseLength = 1 / Math.sqrt(nextX * nextX + nextY * nextY
                + nextZ * nextZ + nextW * nextW);
        this.x = nextX * inverseLength;
        this.y = nextY * inverseLength;
        this.z = nextZ * inverseLength;
        this.w = nextW * inverseLength;
        return true;
    }

    public float getRotationX() {
        return (float) Math.toDegrees(Math.atan2(2 * (this.w * this.x + this.y * this.z),
                1 - 2 * (this.x * this.x + this.y * this.y)));
    }

    public float getRotationY() {
        double modelY = -this.y;
        double modelZ = -this.z;
        double sin = 2 * (this.w * modelY - this.x * modelZ);
        return (float) Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, sin))));
    }

    public float getRotationZ() {
        double modelY = -this.y;
        double modelZ = -this.z;
        return (float) Math.toDegrees(Math.atan2(2 * (this.w * modelZ + this.x * modelY),
                1 - 2 * (modelY * modelY + modelZ * modelZ)));
    }
}
