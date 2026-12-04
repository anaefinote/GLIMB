
package com.glmb.core;

import java.util.Arrays;
import java.util.Objects;

/**
 * Immutable backend-independent 4x4 matrix.
 *
 * <p>Matrix elements are stored in column-major order.
 * The element at row r and column c is stored at index
 * {@code c * 4 + r}.</p>
 *
 * <p>This class uses column vectors. Matrix multiplication
 * follows the conventional rule: {@code A.multiply(B)}
 * produces {@code A * B}. Consequently, when transforming
 * a vector, the rightmost transformation is applied first.</p>
 *
 * <p>Angles are specified in radians. Perspective projection
 * uses the conventional OpenGL clip-space depth range of
 * -1 to +1.</p>
 *
 * <p>No graphics backend or native graphics API is required
 * to construct or manipulate a Matrix4.</p>
 */
public final class Matrix4 {

    private static final int ELEMENT_COUNT = 16;

    private static final Matrix4 IDENTITY = new Matrix4(
            new float[] {
                    1.0f, 0.0f, 0.0f, 0.0f,
                    0.0f, 1.0f, 0.0f, 0.0f,
                    0.0f, 0.0f, 1.0f, 0.0f,
                    0.0f, 0.0f, 0.0f, 1.0f
            },
            false
    );

    /*
     * Elements are stored in column-major order.
     * The internal array is never exposed directly.
     */
    private final float[] elements;

    /**
     * Creates a matrix from sixteen column-major elements.
     *
     * The supplied array is defensively copied.
     *
     * @param elements sixteen matrix elements in column-major order
     */
    public Matrix4(float[] elements) {

        Objects.requireNonNull(
                elements,
                "Matrix elements cannot be null."
        );

        if (elements.length != ELEMENT_COUNT) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "A 4x4 matrix must contain exactly 16 elements."
            );
        }

        validateFiniteElements(elements);

        this.elements = elements.clone();
    }

    private Matrix4(
            float[] elements,
            boolean validate) {

        if (validate) {
            validateFiniteElements(elements);
        }

        this.elements = elements.clone();
    }

    /**
     * Returns the identity matrix.
     */
    public static Matrix4 identity() {

        return IDENTITY;
    }

    /**
     * Creates a translation matrix.
     */
    public static Matrix4 translation(
            float x,
            float y,
            float z) {

        requireFinite(x, "Translation X");
        requireFinite(y, "Translation Y");
        requireFinite(z, "Translation Z");

        return new Matrix4(
                new float[] {
                        1.0f, 0.0f, 0.0f, 0.0f,
                        0.0f, 1.0f, 0.0f, 0.0f,
                        0.0f, 0.0f, 1.0f, 0.0f,
                        x,    y,    z,    1.0f
                },
                false
        );
    }

    /**
     * Creates a scaling matrix.
     */
    public static Matrix4 scale(
            float x,
            float y,
            float z) {

        requireFinite(x, "Scale X");
        requireFinite(y, "Scale Y");
        requireFinite(z, "Scale Z");

        return new Matrix4(
                new float[] {
                        x,    0.0f, 0.0f, 0.0f,
                        0.0f, y,    0.0f, 0.0f,
                        0.0f, 0.0f, z,    0.0f,
                        0.0f, 0.0f, 0.0f, 1.0f
                },
                false
        );
    }

    /**
     * Creates a rotation matrix around the X axis.
     *
     * @param radians rotation angle in radians
     */
    public static Matrix4 rotationX(float radians) {

        requireFinite(radians, "Rotation angle");

        float cosine = (float) Math.cos(radians);
        float sine = (float) Math.sin(radians);

        return new Matrix4(
                new float[] {
                        1.0f, 0.0f,  0.0f,   0.0f,
                        0.0f, cosine, sine,   0.0f,
                        0.0f, -sine,  cosine, 0.0f,
                        0.0f, 0.0f,  0.0f,   1.0f
                },
                false
        );
    }

    /**
     * Creates a rotation matrix around the Y axis.
     *
     * @param radians rotation angle in radians
     */
    public static Matrix4 rotationY(float radians) {

        requireFinite(radians, "Rotation angle");

        float cosine = (float) Math.cos(radians);
        float sine = (float) Math.sin(radians);

        return new Matrix4(
                new float[] {
                        cosine, 0.0f, -sine,  0.0f,
                        0.0f,   1.0f, 0.0f,   0.0f,
                        sine,   0.0f, cosine, 0.0f,
                        0.0f,   0.0f, 0.0f,   1.0f
                },
                false
        );
    }

    /**
     * Creates a rotation matrix around the Z axis.
     *
     * @param radians rotation angle in radians
     */
    public static Matrix4 rotationZ(float radians) {

        requireFinite(radians, "Rotation angle");

        float cosine = (float) Math.cos(radians);
        float sine = (float) Math.sin(radians);

        return new Matrix4(
                new float[] {
                        cosine, sine,   0.0f, 0.0f,
                        -sine,  cosine, 0.0f, 0.0f,
                        0.0f,   0.0f,   1.0f, 0.0f,
                        0.0f,   0.0f,   0.0f, 1.0f
                },
                false
        );
    }

    /**
     * Creates a perspective projection matrix.
     *
     * The camera looks along the negative Z axis.
     * The resulting clip-space depth range is -1 to +1.
     *
     * @param verticalFieldOfViewRadians vertical field of view in radians
     * @param aspectRatio viewport width divided by viewport height
     * @param nearPlane positive near clipping distance
     * @param farPlane far clipping distance, greater than nearPlane
     */
    public static Matrix4 perspective(
            float verticalFieldOfViewRadians,
            float aspectRatio,
            float nearPlane,
            float farPlane) {

        requireFinite(
                verticalFieldOfViewRadians,
                "Vertical field of view"
        );

        requireFinite(aspectRatio, "Aspect ratio");
        requireFinite(nearPlane, "Near plane");
        requireFinite(farPlane, "Far plane");

        if (verticalFieldOfViewRadians <= 0.0f
                || verticalFieldOfViewRadians >= Math.PI) {

            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Vertical field of view must be greater than zero "
                            + "and less than PI radians."
            );
        }

        if (aspectRatio <= 0.0f) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Aspect ratio must be greater than zero."
            );
        }

        if (nearPlane <= 0.0f) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Near plane must be greater than zero."
            );
        }

        if (farPlane <= nearPlane) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Far plane must be greater than the near plane."
            );
        }

        float focalLength = (float) (
                1.0 / Math.tan(
                        verticalFieldOfViewRadians / 2.0
                )
        );

        float depthA = -(
                farPlane + nearPlane
        ) / (
                farPlane - nearPlane
        );

        float depthB = -(
                2.0f * farPlane * nearPlane
        ) / (
                farPlane - nearPlane
        );

        return new Matrix4(
                new float[] {
                        focalLength / aspectRatio,
                        0.0f,
                        0.0f,
                        0.0f,

                        0.0f,
                        focalLength,
                        0.0f,
                        0.0f,

                        0.0f,
                        0.0f,
                        depthA,
                        -1.0f,

                        0.0f,
                        0.0f,
                        depthB,
                        0.0f
                },
                true
        );
    }

    /**
     * Multiplies this matrix by another matrix.
     *
     * The result is this matrix multiplied by the supplied
     * matrix: {@code this * other}.
     *
     * @param other matrix to multiply by
     * @return a new matrix containing the multiplication result
     */
    public Matrix4 multiply(Matrix4 other) {

        Objects.requireNonNull(
                other,
                "Matrix to multiply cannot be null."
        );

        float[] result = new float[ELEMENT_COUNT];

        for (int column = 0; column < 4; column++) {

            for (int row = 0; row < 4; row++) {

                float value = 0.0f;

                for (int index = 0; index < 4; index++) {

                    value +=
                            elements[index * 4 + row]
                                    * other.elements[column * 4 + index];
                }

                result[column * 4 + row] = value;
            }
        }

        return new Matrix4(result, true);
    }

    /**
     * Returns the element at the specified row and column.
     *
     * Both indices range from zero to three.
     */
    public float get(
            int row,
            int column) {

        if (row < 0 || row >= 4
                || column < 0 || column >= 4) {

            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Matrix row and column indices must be between 0 and 3."
            );
        }

        return elements[column * 4 + row];
    }

    /**
     * Returns a defensive copy of the matrix elements
     * in column-major order.
     */
    public float[] toArray() {

        return elements.clone();
    }

    private static void validateFiniteElements(float[] elements) {

        for (int index = 0; index < elements.length; index++) {

            if (!Float.isFinite(elements[index])) {
                throw new GraphicsException(
                        GraphicsError.INVALID_ARGUMENT,
                        "Matrix element at index " + index
                                + " must be finite."
                );
            }
        }
    }

    private static void requireFinite(
            float value,
            String parameterName) {

        if (!Float.isFinite(value)) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    parameterName + " must be finite."
            );
        }
    }

    @Override
    public boolean equals(Object object) {

        if (this == object) {
            return true;
        }

        if (!(object instanceof Matrix4 other)) {
            return false;
        }

        return Arrays.equals(elements, other.elements);
    }

    @Override
    public int hashCode() {

        return Arrays.hashCode(elements);
    }
}
