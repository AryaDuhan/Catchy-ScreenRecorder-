package com.mystudio.screencam.services;

import android.app.Service;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;

import com.mystudio.screencam.R;

public class FloatingControlService extends Service {
    private static final String TAG = "FloatingControlService";
    private WindowManager windowManager;
    private View floatingView;
    private boolean isViewAdded = false;

    @Override
    public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "SHOW".equals(intent.getAction())) {
            showFloatingButton();
        } else if (intent != null && "HIDE".equals(intent.getAction())) {
            hideFloatingButton();
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        hideFloatingButton();
    }

    private void showFloatingButton() {
        if (isViewAdded) {
            return;
        }

        // Check if we have overlay permission
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (!android.provider.Settings.canDrawOverlays(this)) {
                Log.w(TAG, "Overlay permission not granted, cannot show floating button");
                return;
            }
        }

        try {
            LayoutInflater inflater = LayoutInflater.from(this);
            floatingView = inflater.inflate(R.layout.floating_stop_button, null);

            Button stopButton = floatingView.findViewById(R.id.floating_stop_button);
            if (stopButton == null) {
                Log.e(TAG, "Stop button not found in layout");
                return;
            }
            
            stopButton.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent stopIntent = new Intent(FloatingControlService.this, ScreenRecorderService.class);
                    stopIntent.setAction(ScreenRecorderService.ACTION_STOP_RECORDING);
                    startService(stopIntent);
                }
            });

            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                            : WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
            );

            params.gravity = Gravity.TOP | Gravity.END;
            params.x = 0;
            params.y = 100;

            windowManager.addView(floatingView, params);
            isViewAdded = true;
            Log.d(TAG, "Floating button shown successfully");
        } catch (Exception e) {
            Log.e(TAG, "Error showing floating button: " + e.getMessage(), e);
            e.printStackTrace();
        }
    }

    private void hideFloatingButton() {
        if (floatingView != null && isViewAdded) {
            try {
                windowManager.removeView(floatingView);
                isViewAdded = false;
                Log.d(TAG, "Floating button hidden");
            } catch (Exception e) {
                Log.e(TAG, "Error hiding floating button", e);
            }
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}

