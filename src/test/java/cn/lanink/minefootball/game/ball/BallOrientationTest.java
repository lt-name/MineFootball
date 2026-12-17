package cn.lanink.minefootball.game.ball;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;

public class BallOrientationTest {
    private static final double EPSILON = 1e-4;
    private static final double[][] BEDROCK_X_REFLECTION = {
            {-1, 0, 0},
            {0, 1, 0},
            {0, 0, 1}
    };

    @Test
    public void straightRollingMatchesHorizontalDisplacement() {
        double[][] directions = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (double[] direction : directions) {
            BallOrientation orientation = new BallOrientation();
            assertRollingStep(orientation, direction[0] * 0.01, direction[1] * 0.01);
        }
    }

    @Test
    public void directionChangesPreserveExistingOrientation() {
        double[][] nextSteps = {{0.0001, 0}, {0, -0.0001}, {0.0001, 0.0001}};
        for (double[] step : nextSteps) {
            BallOrientation orientation = new BallOrientation();
            orientation.roll(0, 0.2);
            assertRollingStep(orientation, step[0], step[1]);
        }
    }

    private static void assertRollingStep(BallOrientation orientation, double dx, double dz) {
        double[][] before = worldMatrix(orientation);
        orientation.roll(dx, dz);
        double[][] actual = multiply(worldMatrix(orientation), transpose(before));

        double distance = Math.hypot(dx, dz);
        double[][] expected = axisRotation(new double[]{dz / distance, 0, -dx / distance},
                distance / BallPhysics.RADIUS);
        for (int row = 0; row < 3; row++) {
            assertArrayEquals(expected[row], actual[row], EPSILON);
        }
    }

    private static double[][] worldMatrix(BallOrientation orientation) {
        return multiply(BEDROCK_X_REFLECTION,
                multiply(modelMatrix(orientation), BEDROCK_X_REFLECTION));
    }

    private static double[][] modelMatrix(BallOrientation orientation) {
        double x = Math.toRadians(orientation.getRotationX());
        double y = Math.toRadians(orientation.getRotationY());
        double z = Math.toRadians(orientation.getRotationZ());
        return multiply(axisRotation(new double[]{0, 0, 1}, z),
                multiply(axisRotation(new double[]{0, 1, 0}, y),
                        axisRotation(new double[]{1, 0, 0}, x)));
    }

    private static double[][] axisRotation(double[] axis, double angle) {
        double x = axis[0];
        double y = axis[1];
        double z = axis[2];
        double sin = Math.sin(angle);
        double cos = Math.cos(angle);
        double t = 1 - cos;
        return new double[][]{
                {t * x * x + cos, t * x * y - sin * z, t * x * z + sin * y},
                {t * y * x + sin * z, t * y * y + cos, t * y * z - sin * x},
                {t * z * x - sin * y, t * z * y + sin * x, t * z * z + cos}
        };
    }

    private static double[][] multiply(double[][] left, double[][] right) {
        double[][] result = new double[3][3];
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                for (int i = 0; i < 3; i++) {
                    result[row][column] += left[row][i] * right[i][column];
                }
            }
        }
        return result;
    }

    private static double[][] transpose(double[][] matrix) {
        double[][] result = new double[3][3];
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                result[row][column] = matrix[column][row];
            }
        }
        return result;
    }
}
