package org.lineageos.duo.posture;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public final class ActiveScreenTile extends TileService {
    @Override
    public void onStartListening() {
        super.onStartListening();
        update();
    }

    @Override
    public void onClick() {
        ((PostureApp) getApplication()).cycleSide();
        update();
    }

    private void update() {
        Tile tile = getQsTile();
        if (tile == null) return;
        int side = ((PostureApp) getApplication()).side();
        String selection = getString(switch (side) {
            case Posture.MANUAL_LEFT -> R.string.left;
            case Posture.MANUAL_RIGHT -> R.string.right;
            case Posture.MANUAL_BOTH -> R.string.both;
            default -> R.string.automatic;
        });
        tile.setState(side == 0 ? Tile.STATE_INACTIVE : Tile.STATE_ACTIVE);
        tile.setSubtitle(selection);
        tile.setStateDescription(selection);
        tile.updateTile();
    }
}
