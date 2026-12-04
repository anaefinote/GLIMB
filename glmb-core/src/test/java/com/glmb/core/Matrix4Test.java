
package com.glmb.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class Matrix4Test {

    private static final float DELTA = 0.0001f;

    @Test
    void identityMatrixContainsCorrectElements() {

        Matrix4 matrix = Matrix4.identity();

        for (int row = 0; row < 4; row++) {
            for (int column = 0; column < 4; column++) {

                float expected = row == column ? 1.0f : 0.0f;

                assertEquals(expected, matrix.get(row, column), DELTA);
            }
        }
    }

    @Test
    void identityReturnsReusableImmutableInstance() {
        assertSame(Matrix4.identity(), Matrix4.identity());
    }

    @Test
    void createsTranslationMatrix() {

        Matrix4 matrix = Matrix4.translation(2.0f, 3.0f, 4.0f);

        assertEquals(2.0f, matrix.get(0, 3), DELTA);
        assertEquals(3.0f, matrix.get(1, 3), DELTA);
        assertEquals(4.0f, matrix.get(2, 3), DELTA);

        assertEquals(1.0f, matrix.get(0, 0), DELTA);
        assertEquals(1.0f, matrix.get(1, 1), DELTA);
        assertEquals(1.0f, matrix.get(2, 2), DELTA);
        assertEquals(1.0f, matrix.get(3, 3), DELTA);
    }

    @Test
    void createsScalingMatrix() {

        Matrix4 matrix = Matrix4.scale(2.0f, 3.0f, 4.0f);

        assertEquals(2.0f, matrix.get(0, 0), DELTA);
        assertEquals(3.0f, matrix.get(1, 1), DELTA);
        assertEquals(4.0f, matrix.get(2, 2), DELTA);
        assertEquals(1.0f, matrix.get(3, 3), DELTA);

        assertEquals(0.0f, matrix.get(0, 1), DELTA);
        assertEquals(0.0f, matrix.get(1, 2), DELTA);
        assertEquals(0.0f, matrix.get(2, 0), DELTA);
    }

    @Test
    void createsRotationAroundXAxis() {

        Matrix4 matrix = Matrix4.rotationX((float) (Math.PI / 2.0));

        assertEquals(-1.0f, matrix.get(1, 2), DELTA);
        assertEquals(1.0f, matrix.get(2, 1), DELTA);
        assertEquals(1.0f, matrix.get(0, 0), DELTA);
    }

    @Test
    void createsRotationAroundYAxis() {

        Matrix4 matrix = Matrix4.rotationY((float) (Math.PI / 2.0));

        assertEquals(1.0f, matrix.get(0, 2), DELTA);
        assertEquals(-1.0f, matrix.get(2, 0), DELTA);
        assertEquals(1.0f, matrix.get(1, 1), DELTA);
    }

    @Test
    void createsRotationAroundZAxis() {

        Matrix4 matrix = Matrix4.rotationZ((float) (Math.PI / 2.0));

        assertEquals(-1.0f, matrix.get(0, 1), DELTA);
        assertEquals(1.0f, matrix.get(1, 0), DELTA);
        assertEquals(1.0f, matrix.get(2, 2), DELTA);
    }

    @Test
    void identityMultiplicationPreservesMatrix() {

        Matrix4 matrix = Matrix4.translation(5.0f, -2.0f, 7.0f);

        Matrix4 result = Matrix4.identity().multiply(matrix);

        assertEquals(matrix, result);
    }

    @Test
    void multiplicationFollowsLeftToRightMatrixOrder() {

        Matrix4 translation = Matrix4.translation(5.0f, 6.0f, 7.0f);
        Matrix4 scaling = Matrix4.scale(2.0f, 3.0f, 4.0f);

        Matrix4 result = translation.multiply(scaling);

        assertEquals(2.0f, result.get(0, 0), DELTA);
        assertEquals(3.0f, result.get(1, 1), DELTA);
        assertEquals(4.0f, result.get(2, 2), DELTA);

        assertEquals(5.0f, result.get(0, 3), DELTA);
        assertEquals(6.0f, result.get(1, 3), DELTA);
        assertEquals(7.0f, result.get(2, 3), DELTA);
    }

    @Test
    void multiplicationDoesNotModifyOriginalMatrices() {

        Matrix4 first = Matrix4.translation(1.0f, 2.0f, 3.0f);
        Matrix4 second = Matrix4.scale(2.0f, 2.0f, 2.0f);

        float[] originalFirst = first.toArray();
        float[] originalSecond = second.toArray();

        first.multiply(second);

        assertArrayEquals(originalFirst, first.toArray());
        assertArrayEquals(originalSecond, second.toArray());
    }

    @Test
    void createsPerspectiveProjectionMatrix() {

        float near = 0.1f;
        float far = 100.0f;

        Matrix4 matrix = Matrix4.perspective(
                (float) Math.toRadians(60.0),
                4.0f / 3.0f,
                near,
                far
        );

        assertTrue(matrix.get(0, 0) > 0.0f);
        assertTrue(matrix.get(1, 1) > 0.0f);

        assertEquals(
                -(far + near) / (far - near),
                matrix.get(2, 2),
                DELTA
        );

        assertEquals(-1.0f, matrix.get(3, 2), DELTA);

        assertEquals(
                -(2.0f * far * near) / (far - near),
                matrix.get(2, 3),
                DELTA
        );
    }

    @Test
    void perspectiveMapsNearAndFarPlanesToOpenGLDepthRange() {

        float near = 0.1f;
        float far = 100.0f;

        Matrix4 matrix = Matrix4.perspective(
                (float) Math.toRadians(60.0),
                1.0f,
                near,
                far
        );

        float depthA = matrix.get(2, 2);
        float depthB = matrix.get(2, 3);

        float nearClipZ = depthA * -near + depthB;
        float nearClipW = near;

        float farClipZ = depthA * -far + depthB;
        float farClipW = far;

        assertEquals(-1.0f, nearClipZ / nearClipW, DELTA);
        assertEquals(1.0f, farClipZ / farClipW, DELTA);
    }

    @Test
    void constructorDefensivelyCopiesInputArray() {

        float[] elements = Matrix4.identity().toArray();

        Matrix4 matrix = new Matrix4(elements);

        elements[0] = 99.0f;

        assertEquals(1.0f, matrix.get(0, 0), DELTA);
    }

    @Test
    void toArrayReturnsDefensiveCopy() {

        Matrix4 matrix = Matrix4.identity();

        float[] elements = matrix.toArray();

        elements[0] = 99.0f;

        assertEquals(1.0f, matrix.get(0, 0), DELTA);
    }

    @Test
    void rejectsIncorrectElementCount() {

        assertThrows(
                GraphicsException.class,
                () -> new Matrix4(new float[15])
        );

        assertThrows(
                GraphicsException.class,
                () -> new Matrix4(new float[17])
        );
    }

    @Test
    void rejectsNullElementArray() {

        assertThrows(
                NullPointerException.class,
                () -> new Matrix4(null)
        );
    }

    @Test
    void rejectsNonFiniteMatrixElements() {

        float[] elements = Matrix4.identity().toArray();

        elements[5] = Float.NaN;

        assertThrows(
                GraphicsException.class,
                () -> new Matrix4(elements)
        );
    }

    @Test
    void rejectsInvalidMatrixIndices() {

        Matrix4 matrix = Matrix4.identity();

        assertThrows(GraphicsException.class, () -> matrix.get(-1, 0));
        assertThrows(GraphicsException.class, () -> matrix.get(0, 4));
    }

    @Test
    void rejectsNonFiniteTranslationValues() {

        assertThrows(
                GraphicsException.class,
                () -> Matrix4.translation(Float.NaN, 0.0f, 0.0f)
        );

        assertThrows(
                GraphicsException.class,
                () -> Matrix4.translation(
                        0.0f,
                        Float.POSITIVE_INFINITY,
                        0.0f
                )
        );
    }

    @Test
    void rejectsNonFiniteScalingValues() {

        assertThrows(
                GraphicsException.class,
                () -> Matrix4.scale(1.0f, Float.NaN, 1.0f)
        );
    }

    @Test
    void rejectsNonFiniteRotationAngles() {

        assertThrows(
                GraphicsException.class,
                () -> Matrix4.rotationX(Float.NaN)
        );

        assertThrows(
                GraphicsException.class,
                () -> Matrix4.rotationY(Float.POSITIVE_INFINITY)
        );

        assertThrows(
                GraphicsException.class,
                () -> Matrix4.rotationZ(Float.NEGATIVE_INFINITY)
        );
    }

    @Test
    void rejectsInvalidPerspectiveParameters() {

        assertThrows(
                GraphicsException.class,
                () -> Matrix4.perspective(0.0f, 1.0f, 0.1f, 100.0f)
        );

        assertThrows(
                GraphicsException.class,
                () -> Matrix4.perspective(
                        (float) Math.PI, 1.0f, 0.1f, 100.0f
                )
        );

        assertThrows(
                GraphicsException.class,
                () -> Matrix4.perspective(1.0f, 0.0f, 0.1f, 100.0f)
        );

        assertThrows(
                GraphicsException.class,
                () -> Matrix4.perspective(1.0f, 1.0f, 0.0f, 100.0f)
        );

        assertThrows(
                GraphicsException.class,
                () -> Matrix4.perspective(1.0f, 1.0f, 10.0f, 5.0f)
        );
    }

    @Test
    void rejectsNullMatrixMultiplication() {

        assertThrows(
                NullPointerException.class,
                () -> Matrix4.identity().multiply(null)
        );
    }

    @Test
    void rejectsMultiplicationResultWithNonFiniteElements() {

        Matrix4 largeScale = Matrix4.scale(
                Float.MAX_VALUE,
                1.0f,
                1.0f
        );

        assertThrows(
                GraphicsException.class,
                () -> largeScale.multiply(largeScale)
        );
    }

    @Test
    void equalMatricesHaveEqualHashCodes() {

        Matrix4 first = Matrix4.translation(1.0f, 2.0f, 3.0f);
        Matrix4 second = Matrix4.translation(1.0f, 2.0f, 3.0f);

        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
    }
}
