package org.lineageos.duo.posture;

final class FoldConfirmation {
    static final long REVEAL_MS = 200;
    static final long PROMPT_MS = 5200;
    static final long ACCESSIBLE_PROMPT_MS = 10000;
    static final long TURN_STABLE_MS = 2500;
    private Posture selected;
    private Posture lastFacing;
    private long turnAt = -1;
    private long promptUntil = -1;
    private boolean offered;
    private boolean turnAfterWake;

    Posture update(Posture observed, int manual, int angle, boolean interactive, boolean faceMe,
            boolean accessible, long now) {
        Posture target = observed.selected(manual, angle);
        if (manual != Posture.AUTOMATIC || (target != Posture.LEFT && target != Posture.RIGHT)) {
            reset();
            return target;
        }
        if (selected == null) {
            selected = faceMe ? target : Posture.RIGHT;
            if (interactive) open(now, accessible);
            lastFacing = target;
        }
        if (!interactive) {
            dismiss();
            lastFacing = target;
            offered = false;
            return selected;
        }
        if (promptUntil >= 0 && now >= promptUntil) dismiss();
        if (target != lastFacing) {
            lastFacing = target;
            offered = false;
            turnAt = target != selected && (turnAfterWake || accessible) ? now + TURN_STABLE_MS : -1;
        }
        if (promptUntil >= 0) {
            offered = true;
            turnAt = -1;
        } else if (!offered && turnAt >= 0 && now >= turnAt) {
            open(now, accessible);
        }
        return selected;
    }

    private void open(long now, boolean accessible) {
        turnAfterWake = false;
        offered = true;
        turnAt = -1;
        promptUntil = now + (accessible ? ACCESSIBLE_PROMPT_MS : PROMPT_MS);
    }

    Posture prompt() {
        return promptUntil < 0 ? null : selected == Posture.LEFT ? Posture.RIGHT : Posture.LEFT;
    }

    boolean confirm(Posture touched, long now) {
        if (touched == null || touched != prompt() || now >= promptUntil) return false;
        selected = touched;
        dismiss();
        return true;
    }

    long deadline() {
        return promptUntil >= 0 ? promptUntil : turnAt;
    }

    void dismiss() {
        promptUntil = -1;
        turnAt = -1;
        offered = true;
    }

    void reset() {
        dismiss();
        selected = null;
        lastFacing = null;
        turnAfterWake = false;
    }

    void onWake() {
        turnAfterWake = true;
    }

    static boolean inside(float x, float y, int width, int height, float xdpi, float ydpi) {
        float dx = 16f * xdpi / 25.4f;
        float dy = 16f * ydpi / 25.4f;
        return x > dx && x < width - dx && y > dy && y < height - dy;
    }
}
