package org.lineageos.duo.posture;

import static com.android.internal.policy.DuoPanelGeometry.DUO2;

/** Microsoft Surface Posture classifier values from the Duo 2 sensor HAL. */
enum Posture {
    CLOSED(2), PEEK_RIGHT(2), PEEK_LEFT(2), BOTH(2), LEFT(0), RIGHT(1);

    static final int NATURAL_SPAN_WIDTH = 2 * DUO2.panel + DUO2.hinge;

    final int composition;

    Posture(int composition) {
        this.composition = composition;
    }

    static Posture from(float value) {
        if (!Float.isFinite(value) || value != (int) value) return null;
        return switch ((int) value) {
            case 0 -> CLOSED;
            case 1 -> PEEK_RIGHT;
            case 2 -> PEEK_LEFT;
            case 3, 4, 5, 6 -> BOTH;
            case 7, 8, 9, 10, 15 -> RIGHT;
            case 11, 12, 13, 14, 16 -> LEFT;
            default -> null;
        };
    }

    static final int AUTOMATIC = 0;
    static final int MANUAL_LEFT = 1;
    static final int MANUAL_RIGHT = 2;
    static final int MANUAL_BOTH = 3;

    static int nextSide(int side) {
        return switch (side) {
            case AUTOMATIC -> MANUAL_LEFT;
            case MANUAL_LEFT -> MANUAL_BOTH;
            case MANUAL_BOTH -> MANUAL_RIGHT;
            default -> AUTOMATIC;
        };
    }

    Posture selected(int side, int angle) {
        if (this == CLOSED) return CLOSED;
        if (isPeek() && (angle < 0 || angle < 50)) return this;
        return switch (side) {
            case MANUAL_LEFT -> LEFT;
            case MANUAL_RIGHT -> RIGHT;
            case MANUAL_BOTH -> BOTH;
            default -> isPeek() ? BOTH : this;
        };
    }

    static int[] peekCenter(int edge, int rotation, int width, int height, int thickness) {
        int span = (rotation % 2 == 0) ? width : height;
        int panel = Math.round(span * ((float) DUO2.panel / NATURAL_SPAN_WIDTH));
        int padding = (thickness + 1) / 2;
        int x = switch (edge) {
            case 0 -> padding;
            case 1 -> panel - padding;
            case 2 -> span - panel + padding;
            case 3 -> span - padding;
            default -> throw new IllegalArgumentException("Unknown glass edge");
        };
        return switch (rotation) {
            case 0 -> new int[]{x, height / 2};
            case 1 -> new int[]{width / 2, height - x};
            case 2 -> new int[]{width - x, height / 2};
            case 3 -> new int[]{width / 2, x};
            default -> throw new IllegalArgumentException("Unknown display rotation");
        };
    }

    boolean isPeek() {
        return this == PEEK_RIGHT || this == PEEK_LEFT;
    }
}
