package com.mystudio.screencam.activities;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.mystudio.screencam.R;
import com.mystudio.screencam.databinding.ActivityMainBinding;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";
    private static final int PERMISSION_CODE = 1;
    private static final int REQUEST_CODE_PERMISSIONS = 20;
    private static final int REQUEST_CODE_OVERLAY = 21;
    
    private ActivityMainBinding binding;
    private boolean isRecording = false;
    private BroadcastReceiver recordingStateReceiver;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        
        try {
            binding = ActivityMainBinding.inflate(getLayoutInflater());
            setContentView(binding.getRoot());

            // Find the Toolbar widget - handle potential ID conflict between include and Toolbar
            android.view.View toolbarView = findViewById(R.id.toolbar);
            if (toolbarView instanceof androidx.appcompat.widget.Toolbar) {
                setSupportActionBar((androidx.appcompat.widget.Toolbar) toolbarView);
            } else if (toolbarView != null) {
                // If it's the include view, find the Toolbar inside it
                androidx.appcompat.widget.Toolbar toolbar = toolbarView.findViewById(R.id.toolbar);
                if (toolbar != null) {
                    setSupportActionBar(toolbar);
                }
            }

            if (binding.recordButton != null) {
                binding.recordButton.setOnClickListener(v -> {
                    if (isRecording) {
                        stopRecording();
                    } else {
                        startRecording();
                    }
                });
            }

            requestPermissions();
            
            // Register broadcast receiver to listen for recording state changes
            registerRecordingStateReceiver();
        } catch (Exception e) {
            Log.e(TAG, "Error in onCreate", e);
            Toast.makeText(this, "Error initializing app: " + e.getMessage(), Toast.LENGTH_LONG).show();
            e.printStackTrace();
            // Don't finish - let user see the error
        }
    }
    
    private void registerRecordingStateReceiver() {
        recordingStateReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String action = intent.getAction();
                Log.d(TAG, "BroadcastReceiver.onReceive() called with action: " + action);
                
                if (com.mystudio.screencam.services.ScreenRecorderService.ACTION_RECORDING_STATE_CHANGED.equals(action)) {
                    boolean isRecordingNow = intent.getBooleanExtra(
                        com.mystudio.screencam.services.ScreenRecorderService.EXTRA_IS_RECORDING, false);
                    Log.i(TAG, "Received recording state broadcast: isRecording=" + isRecordingNow);
                    
                    // Update on main thread to ensure UI updates work correctly
                    runOnUiThread(() -> {
                        isRecording = isRecordingNow;
                        updateUI();
                        Log.d(TAG, "UI updated from broadcast: isRecording=" + isRecording);
                    });
                } else {
                    Log.w(TAG, "Received broadcast with unexpected action: " + action);
                }
            }
        };
        
        IntentFilter filter = new IntentFilter(com.mystudio.screencam.services.ScreenRecorderService.ACTION_RECORDING_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(recordingStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(recordingStateReceiver, filter);
        }
        Log.i(TAG, "Registered recording state broadcast receiver for action: " + 
              com.mystudio.screencam.services.ScreenRecorderService.ACTION_RECORDING_STATE_CHANGED);
    }
    
    @Override
    protected void onResume() {
        super.onResume();
        // Check if service is running when activity resumes
        // This ensures UI is updated if user returns to app after stopping from notification
        checkRecordingState();
    }
    
    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (recordingStateReceiver != null) {
            try {
                unregisterReceiver(recordingStateReceiver);
                Log.d(TAG, "Unregistered recording state broadcast receiver");
            } catch (Exception e) {
                Log.e(TAG, "Error unregistering receiver", e);
            }
        }
    }
    
    /**
     * Checks if the recording service is currently running
     * This helps sync the UI state when the activity resumes
     */
    private void checkRecordingState() {
        Log.d(TAG, "Checking recording state on resume - current isRecording: " + isRecording);
        
        // Check if ScreenRecorderService is running by checking ActivityManager
        android.app.ActivityManager activityManager = (android.app.ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        if (activityManager != null) {
            boolean serviceRunning = false;
            for (android.app.ActivityManager.RunningServiceInfo service : activityManager.getRunningServices(Integer.MAX_VALUE)) {
                if (com.mystudio.screencam.services.ScreenRecorderService.class.getName().equals(service.service.getClassName())) {
                    serviceRunning = true;
                    Log.d(TAG, "ScreenRecorderService is running");
                    break;
                }
            }
            
            // Update UI state based on service status
            if (!serviceRunning && isRecording) {
                Log.d(TAG, "Service is not running but isRecording=true, updating UI");
                isRecording = false;
                updateUI();
            } else if (serviceRunning && !isRecording) {
                Log.d(TAG, "Service is running but isRecording=false, updating UI");
                isRecording = true;
                updateUI();
            }
        }
    }

    private void requestPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            List<String> permissionsToRequest = new ArrayList<>();
            
            int hasPermissionAudio = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO);
            if (hasPermissionAudio != PackageManager.PERMISSION_GRANTED) {
                permissionsToRequest.add(Manifest.permission.RECORD_AUDIO);
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                int hasPermissionNotifications = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS);
                if (hasPermissionNotifications != PackageManager.PERMISSION_GRANTED) {
                    permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS);
                }
            }

            if (!permissionsToRequest.isEmpty()) {
                ActivityCompat.requestPermissions(this,
                        permissionsToRequest.toArray(new String[0]), REQUEST_CODE_PERMISSIONS);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_CODE_PERMISSIONS) {
            for (int i = 0; i < permissions.length; i++) {
                if (grantResults[i] == PackageManager.PERMISSION_GRANTED) {
                    Log.d(TAG, "Permission Granted: " + permissions[i]);
                } else if (grantResults[i] == PackageManager.PERMISSION_DENIED) {
                    Log.d(TAG, "Permission Denied: " + permissions[i]);
                    if (Manifest.permission.RECORD_AUDIO.equals(permissions[i])) {
                        Toast.makeText(this, "Audio permission is required for recording", Toast.LENGTH_LONG).show();
                        finish();
                    }
                }
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PERMISSION_CODE) {
            if (resultCode != RESULT_OK) {
                Toast.makeText(this, R.string.screen_cast_permission_denied_error, Toast.LENGTH_SHORT).show();
                isRecording = false;
                updateUI();
                return;
            }
            // Start the recording service with the MediaProjection result
            Intent serviceIntent = new Intent(this, com.mystudio.screencam.services.ScreenRecorderService.class);
            serviceIntent.setAction(com.mystudio.screencam.services.ScreenRecorderService.ACTION_START_RECORDING);
            serviceIntent.putExtra(com.mystudio.screencam.services.ScreenRecorderService.EXTRA_RESULT_CODE, resultCode);
            serviceIntent.putExtra(com.mystudio.screencam.services.ScreenRecorderService.EXTRA_RESULT_DATA, data);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent);
            } else {
                startService(serviceIntent);
            }
            isRecording = true;
            updateUI();
        }
    }

    private void startRecording() {
        if (isRecording) {
            stopRecording();
            return;
        }
        
        android.media.projection.MediaProjectionManager projectionManager = 
            (android.media.projection.MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        startActivityForResult(projectionManager.createScreenCaptureIntent(), PERMISSION_CODE);
    }

    private void stopRecording() {
        Intent serviceIntent = new Intent(this, com.mystudio.screencam.services.ScreenRecorderService.class);
        serviceIntent.setAction(com.mystudio.screencam.services.ScreenRecorderService.ACTION_STOP_RECORDING);
        startService(serviceIntent);
        isRecording = false;
        updateUI();
    }

    private void updateUI() {
        if (binding == null) {
            return;
        }
        try {
            if (isRecording) {
                if (binding.recordButton != null) {
                    binding.recordButton.setText("Stop Recording");
                }
                if (binding.infoTextView != null) {
                    binding.infoTextView.setText("Recording in progress...");
                }
            } else {
                if (binding.recordButton != null) {
                    binding.recordButton.setText(getString(R.string.toggleButton));
                }
                if (binding.infoTextView != null) {
                    binding.infoTextView.setText("");
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error updating UI", e);
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_main, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.action_settings) {
            Intent intent = new Intent(this, UserSettings.class);
            startActivity(intent);
            return true;
        } else if (item.getItemId() == R.id.action_about) {
            new AlertDialog.Builder(this)
                    .setTitle(getString(R.string.about_dialog_title))
                    .setMessage(getString(R.string.about_dialog_message))
                    .setPositiveButton(getString(R.string.about_dialog_positive_button_text), null)
                    .show();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}

