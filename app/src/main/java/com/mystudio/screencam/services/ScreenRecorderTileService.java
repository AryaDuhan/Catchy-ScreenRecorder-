package com.mystudio.screencam.services;

import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

import androidx.annotation.RequiresApi;

import com.mystudio.screencam.activities.MainActivity;

@RequiresApi(24)
public class ScreenRecorderTileService extends TileService {

    private static final String TAG = "ScreenRecorderTile";
    private static final int REQUEST_CODE_MEDIA_PROJECTION = 100;

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTileState();
    }

    @Override
    public void onClick() {
        super.onClick();
        
        if (isRecording()) {
            stopRecording();
        } else {
            startRecording();
        }
    }

    private boolean isRecording() {
        // Check if the service is running by checking the tile state
        // In a production app, you might want to use a more robust method
        // like checking if the service is bound or using a shared preference
        Tile tile = getQsTile();
        return tile != null && tile.getState() == Tile.STATE_ACTIVE;
    }

    private void startRecording() {
        // Launch MainActivity to request MediaProjection permission
        // The activity will handle starting the service
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivityAndCollapse(intent);
    }

    private void stopRecording() {
        Intent serviceIntent = new Intent(this, ScreenRecorderService.class);
        serviceIntent.setAction(ScreenRecorderService.ACTION_STOP_RECORDING);
        startService(serviceIntent);
        updateTileState();
    }

    private void updateTileState() {
        Tile tile = getQsTile();
        if (tile != null) {
            // In a real implementation, you'd check if recording is actually active
            // For now, we'll set it to inactive
            tile.setState(Tile.STATE_INACTIVE);
            tile.setLabel("Screen Recorder");
            tile.setContentDescription("Tap to start screen recording");
            tile.updateTile();
        }
    }
}


