package org.lineageos.duo.posture;

import static com.android.internal.policy.DuoPanelGeometry.DUO2;

final class GlanceState {
    enum Kind {
        CLOCK(1, 10000), MESSAGE(1, 5000), MISSED_CALL(1, 5000),
        VOLUME(2, 3000), BATTERY(3, 3000), RING(4, 30000);
        final int priority;
        final int millis;
        Kind(int priority, int millis) {
            this.priority = priority;
            this.millis = millis;
        }
    }

    static final class RingLease {
        private long token;
        private long expires;

        void start(long id, long now) {
            token = id;
            expires = now + Kind.RING.millis;
        }

        boolean matches(long id) { return id > 0 && id == token; }

        boolean renew(long id, long now) {
            if (!matches(id) || now >= expires) return false;
            expires = now + Kind.RING.millis;
            return true;
        }

        void clear() { token = 0; }
    }

    static boolean closed(boolean classifierClosed, Integer hall, int angle) {
        return classifierClosed && Integer.valueOf(0).equals(hall) && angle >= 0 && angle < 8;
    }

    static boolean canReplace(Kind current, Kind next) {
        return current == null || next.priority >= current.priority;
    }

    static int[] innerEdges(int width, int height) {
        if (width != Posture.NATURAL_SPAN_WIDTH || height != DUO2.height) return null;
        return new int[]{DUO2.panel, width - DUO2.panel};
    }
}
