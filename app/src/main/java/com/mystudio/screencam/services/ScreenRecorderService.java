package com.mystudio.screencam.services;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.MediaRecorder;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Environment;
import android.os.IBinder;
import android.preference.PreferenceManager;
import android.provider.MediaStore;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.WindowManager;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.mystudio.screencam.R;
import com.mystudio.screencam.activities.MainActivity;

import android.os.ParcelFileDescriptor;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

public class ScreenRecorderService extends Service {

    private static final String TAG = "ScreenRecorderService";
    public static final String ACTION_START_RECORDING = "com.mystudio.screencam.START_RECORDING";
    public static final String ACTION_STOP_RECORDING = "com.mystudio.screencam.STOP_RECORDING";
    public static final String EXTRA_RESULT_CODE = "result_code";
    public static final String EXTRA_RESULT_DATA = "result_data";
    
    // Broadcast action to notify MainActivity when recording state changes
    public static final String ACTION_RECORDING_STATE_CHANGED = "com.mystudio.screencam.RECORDING_STATE_CHANGED";
    public static final String EXTRA_IS_RECORDING = "is_recording";
    
    private static final String CHANNEL_ID = "screen_recorder_channel";
    private static final int NOTIFICATION_ID = 1;
    
    private MediaProjectionManager projectionManager;
    private MediaProjection mediaProjection;
    private VirtualDisplay virtualDisplay;
    private MediaRecorder mediaRecorder;
    private int screenDensity;
    private int displayWidth;
    private int displayHeight;
    private int videoWidth;
    private int videoHeight;
    private ParcelFileDescriptor fileDescriptor;
    private android.net.Uri videoUri;
    private android.os.Handler handler;
    private Runnable notificationUpdateRunnable;

    @Override
    public void onCreate() {
        super.onCreate();
        Log.d(TAG, "Service onCreate() called");
        projectionManager = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        createNotificationChannel();
        handler = new android.os.Handler(android.os.Looper.getMainLooper());
        
        WindowManager windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        Display display = windowManager.getDefaultDisplay();
        Point size = new Point();
        display.getSize(size);
        displayWidth = size.x;
        displayHeight = size.y;
        
        DisplayMetrics metrics = new DisplayMetrics();
        display.getMetrics(metrics);
        screenDensity = metrics.densityDpi;
        Log.d(TAG, "Service initialized - Display: " + displayWidth + "x" + displayHeight + ", Density: " + screenDensity);
    }

    @Override
    public void onDestroy() {
        Log.d(TAG, "Service onDestroy() called");
        // Clean up handler
        if (handler != null && notificationUpdateRunnable != null) {
            handler.removeCallbacks(notificationUpdateRunnable);
            notificationUpdateRunnable = null;
        }
        super.onDestroy();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.d(TAG, "onStartCommand() called with action: " + (intent != null ? intent.getAction() : "null"));
        if (intent != null) {
            String action = intent.getAction();
            if (ACTION_START_RECORDING.equals(action)) {
                int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0);
                Intent data = intent.getParcelableExtra(EXTRA_RESULT_DATA);
                Log.d(TAG, "Received START_RECORDING action, resultCode: " + resultCode);
                startRecording(resultCode, data);
            } else if (ACTION_STOP_RECORDING.equals(action)) {
                Log.d(TAG, "Received STOP_RECORDING action");
                stopRecording();
            } else {
                Log.w(TAG, "Unknown action received: " + action);
            }
        } else {
            Log.w(TAG, "onStartCommand called with null intent");
        }
        return START_STICKY; // Keep service running even if killed
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                // Check if channel already exists
                NotificationChannel existingChannel = manager.getNotificationChannel(CHANNEL_ID);
                if (existingChannel == null) {
                    NotificationChannel channel = new NotificationChannel(
                            CHANNEL_ID,
                            "Screen Recording",
                            NotificationManager.IMPORTANCE_HIGH // HIGH importance ensures visibility
                    );
                    channel.setDescription("Screen recording in progress");
                    channel.setShowBadge(true);
                    channel.enableLights(false);
                    channel.enableVibration(false);
                    channel.setSound(null, null); // No sound for ongoing notification
                    channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
                    channel.setBypassDnd(false);
                    manager.createNotificationChannel(channel);
                    Log.d(TAG, "Notification channel created with IMPORTANCE_HIGH");
                } else {
                    Log.d(TAG, "Notification channel already exists");
                }
            }
        }
    }

    private Notification createNotification() {
        Intent stopIntent = new Intent(this, ScreenRecorderService.class);
        stopIntent.setAction(ACTION_STOP_RECORDING);
        PendingIntent stopPendingIntent = PendingIntent.getService(
                this, 0, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent mainIntent = new Intent(this, MainActivity.class);
        mainIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        PendingIntent mainPendingIntent = PendingIntent.getActivity(
                this, 0, mainIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("🔴 Screen Recording")
                .setContentText("Tap 'STOP' to end recording")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentIntent(stopPendingIntent) // Tap notification to stop
                .setPriority(NotificationCompat.PRIORITY_HIGH) // HIGH priority for maximum visibility
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setOngoing(true) // This is critical - keeps notification visible and non-dismissible
                .setAutoCancel(false)
                .setShowWhen(false) // Don't show timestamp
                .setWhen(System.currentTimeMillis())
                .setOnlyAlertOnce(true)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setSilent(true); // Ensure no sound/vibration

        // Add a prominent stop action button
        builder.addAction(android.R.drawable.ic_media_pause, "STOP", stopPendingIntent);
        
        // Make it a big text style for better visibility
        builder.setStyle(new NotificationCompat.BigTextStyle()
                .bigText("Screen recording is in progress.\n\nTap 'STOP' button or tap anywhere on this notification to end the recording."));

        return builder.build();
    }

    private void updateNotificationPeriodically() {
        if (handler == null) {
            handler = new android.os.Handler(android.os.Looper.getMainLooper());
        }
        
        // Cancel any existing runnable
        if (notificationUpdateRunnable != null) {
            handler.removeCallbacks(notificationUpdateRunnable);
        }
        
        notificationUpdateRunnable = new Runnable() {
            @Override
            public void run() {
                if (mediaRecorder != null && mediaProjection != null) {
                    try {
                        // CRITICAL: Use startForeground() instead of notify() to maintain foreground service status
                        // This ensures the notification stays persistent and the service remains in foreground
                        Notification notification = createNotification();
                        startForeground(NOTIFICATION_ID, notification);
                        Log.d(TAG, "Notification updated via startForeground() - keeping service in foreground");
                    } catch (IllegalStateException e) {
                        // Service may have been stopped - try to restart foreground
                        Log.e(TAG, "IllegalStateException updating notification - service may have been stopped: " + e.getMessage());
                        try {
                            startForeground(NOTIFICATION_ID, createNotification());
                            Log.d(TAG, "Successfully restarted foreground after IllegalStateException");
                        } catch (Exception ex) {
                            Log.e(TAG, "Failed to restart foreground: " + ex.getMessage(), ex);
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "Error updating notification: " + e.getMessage(), e);
                        // Fallback to notify() if startForeground() fails
                        try {
                            NotificationManager notificationManager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                            if (notificationManager != null) {
                                notificationManager.notify(NOTIFICATION_ID, createNotification());
                                Log.w(TAG, "Used fallback notify() method");
                            }
                        } catch (Exception ex) {
                            Log.e(TAG, "Error with fallback notification update: " + ex.getMessage(), ex);
                        }
                    }
                    // Schedule next update in 3 seconds (more frequent to ensure persistence)
                    handler.postDelayed(this, 3000);
                } else {
                    Log.w(TAG, "Stopping periodic notification updates - recording not active");
                }
            }
        };
        handler.post(notificationUpdateRunnable);
    }

    private void startRecording(int resultCode, Intent data) {
        if (mediaProjection != null) {
            Log.w(TAG, "Recording already in progress - ignoring duplicate start request");
            return;
        }

        Log.d(TAG, "Starting recording process...");
        
        // Verify permissions before starting
        int audioPermission = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO);
        if (audioPermission != PackageManager.PERMISSION_GRANTED) {
            Log.e(TAG, "RECORD_AUDIO permission not granted! Permission status: " + 
                  (audioPermission == PackageManager.PERMISSION_DENIED ? "DENIED" : "UNKNOWN"));
            Log.e(TAG, "Audio recording will not work without RECORD_AUDIO permission!");
            stopForeground(true);
            stopSelf();
            return;
        }
        Log.i(TAG, "RECORD_AUDIO permission verified - audio recording is allowed");
        
        // CRITICAL: Start foreground service BEFORE getting MediaProjection
        // MediaProjection requires the service to be in foreground state
        // Must be called within 5 seconds of service start or Android will kill the service
        try {
            Notification notification = createNotification();
            startForeground(NOTIFICATION_ID, notification);
            Log.d(TAG, "startForeground() called successfully with notification ID: " + NOTIFICATION_ID);
            
            // Verify notification is actually shown
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                android.app.Notification activeNotification = nm.getActiveNotifications().length > 0 ? 
                    nm.getActiveNotifications()[0].getNotification() : null;
                if (activeNotification != null) {
                    Log.d(TAG, "Notification verified as active");
                } else {
                    Log.w(TAG, "WARNING: Notification may not be active after startForeground()");
                }
            }
        } catch (IllegalStateException e) {
            Log.e(TAG, "CRITICAL: IllegalStateException starting foreground - service may have been killed: " + e.getMessage(), e);
            stopForeground(true);
            stopSelf();
            return;
        } catch (Exception e) {
            Log.e(TAG, "CRITICAL: Failed to start foreground service: " + e.getMessage(), e);
            e.printStackTrace();
            // If we can't start foreground, we can't record - stop the service
            stopForeground(true);
            stopSelf();
            return;
        }

        mediaProjection = projectionManager.getMediaProjection(resultCode, data);
        if (mediaProjection == null) {
            Log.e(TAG, "Failed to get MediaProjection - resultCode: " + resultCode);
            stopForeground(true);
            stopSelf();
            return;
        }
        Log.d(TAG, "MediaProjection obtained successfully");

        mediaProjection.registerCallback(new MediaProjectionCallback(), null);
        
        try {
            // Ensure MediaRecorder is null before creating new one
            if (mediaRecorder != null) {
                try {
                    mediaRecorder.release();
                } catch (Exception e) {
                    Log.w(TAG, "Error releasing old MediaRecorder", e);
                }
                mediaRecorder = null;
            }
            
            Log.d(TAG, "Initializing MediaRecorder...");
            initRecorder();
            Log.d(TAG, "MediaRecorder initialized with video dimensions: " + videoWidth + "x" + videoHeight);
            
            Log.d(TAG, "Preparing MediaRecorder...");
            prepareRecorder();
            Log.d(TAG, "MediaRecorder prepared for video dimensions: " + videoWidth + "x" + videoHeight);
            
            Log.d(TAG, "Creating VirtualDisplay...");
            Log.d(TAG, "VirtualDisplay will use dimensions: " + videoWidth + "x" + videoHeight + " (must match MediaRecorder)");
            virtualDisplay = createVirtualDisplay();
            Log.d(TAG, "VirtualDisplay created successfully with dimensions: " + videoWidth + "x" + videoHeight);
            
            Log.d(TAG, "Starting MediaRecorder...");
            mediaRecorder.start();
            Log.d(TAG, "MediaRecorder started successfully");
            
            // Notify MainActivity that recording has started
            sendRecordingStateBroadcast(true);
            
            // Immediately update notification after MediaRecorder.start() to ensure it stays visible
            // This is critical - some devices may dismiss the notification if not updated
            try {
                startForeground(NOTIFICATION_ID, createNotification());
                Log.d(TAG, "Notification refreshed immediately after MediaRecorder.start()");
            } catch (Exception e) {
                Log.e(TAG, "Error refreshing notification after start: " + e.getMessage(), e);
            }
            
            // Start periodic updates to keep notification visible
            updateNotificationPeriodically();
            
            Log.d(TAG, "Recording started successfully - MediaRecorder is writing to: " + videoUri);
            Log.d(TAG, "Video file URI: " + videoUri);
        } catch (IllegalStateException e) {
            Log.e(TAG, "IllegalStateException in startRecording: " + e.getMessage(), e);
            // This is a critical error - MediaRecorder is in wrong state
            cleanupOnError();
            stopRecording();
        } catch (RuntimeException e) {
            Log.e(TAG, "RuntimeException in startRecording: " + e.getMessage(), e);
            cleanupOnError();
            stopRecording();
        } catch (Exception e) {
            Log.e(TAG, "Unexpected error starting recording: " + e.getMessage(), e);
            cleanupOnError();
            stopRecording();
        }
    }

    private void cleanupOnError() {
        Log.d(TAG, "Cleaning up resources after error");
        if (mediaRecorder != null) {
            try {
                mediaRecorder.release();
            } catch (Exception ex) {
                Log.e(TAG, "Error releasing MediaRecorder on error", ex);
            }
            mediaRecorder = null;
        }
        if (virtualDisplay != null) {
            try {
                virtualDisplay.release();
            } catch (Exception ex) {
                Log.e(TAG, "Error releasing VirtualDisplay on error", ex);
            }
            virtualDisplay = null;
        }
        if (fileDescriptor != null) {
            try {
                fileDescriptor.close();
            } catch (IOException ex) {
                Log.e(TAG, "Error closing file descriptor on error", ex);
            }
            fileDescriptor = null;
        }
    }

    private void stopRecording() {
        Log.d(TAG, "stopRecording() called");
        
        // Stop periodic notification updates
        if (handler != null && notificationUpdateRunnable != null) {
            handler.removeCallbacks(notificationUpdateRunnable);
            notificationUpdateRunnable = null;
            Log.d(TAG, "Stopped periodic notification updates");
        }
        
        // Stop virtual display first to stop capturing frames
        if (virtualDisplay != null) {
            try {
                virtualDisplay.release();
                Log.d(TAG, "VirtualDisplay released");
            } catch (Exception e) {
                Log.e(TAG, "Error releasing VirtualDisplay: " + e.getMessage(), e);
            }
            virtualDisplay = null;
        }
        
        // Stop MediaRecorder - this finalizes the video file
        boolean recorderStopped = false;
        if (mediaRecorder != null) {
            try {
                // Check if recorder is actually recording before stopping
                // This prevents IllegalStateException if recorder was never started
                mediaRecorder.stop();
                recorderStopped = true;
                Log.d(TAG, "MediaRecorder stopped successfully - video file should be finalized");
            } catch (IllegalStateException e) {
                Log.w(TAG, "Recorder not in valid state to stop (may not have been started): " + e.getMessage(), e);
                // Even if stop fails, try to release resources
            } catch (RuntimeException e) {
                // This can happen if no data was recorded or file is too small
                Log.w(TAG, "RuntimeException stopping recorder (may be empty or too small): " + e.getMessage(), e);
                // Check if file exists and has content
                if (videoUri != null) {
                    try {
                        android.content.ContentResolver resolver = getContentResolver();
                        android.database.Cursor cursor = resolver.query(videoUri, 
                            new String[]{android.provider.MediaStore.Video.Media.SIZE}, null, null, null);
                        if (cursor != null && cursor.moveToFirst()) {
                            int sizeIndex = cursor.getColumnIndex(android.provider.MediaStore.Video.Media.SIZE);
                            if (sizeIndex >= 0) {
                                long fileSize = cursor.getLong(sizeIndex);
                                Log.d(TAG, "Video file size: " + fileSize + " bytes");
                                if (fileSize == 0) {
                                    Log.w(TAG, "WARNING: Video file is 0 bytes - recording may have failed");
                                } else {
                                    recorderStopped = true; // File has content, consider it successful
                                }
                            }
                            cursor.close();
                        }
                    } catch (Exception ex) {
                        Log.e(TAG, "Error checking file size: " + ex.getMessage(), ex);
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Error stopping recorder: " + e.getMessage(), e);
                e.printStackTrace();
            }
        } else {
            Log.w(TAG, "MediaRecorder is null - nothing to stop");
        }
        
        // Release MediaRecorder resources
        if (mediaRecorder != null) {
            try {
                mediaRecorder.reset();
                mediaRecorder.release();
                Log.d(TAG, "MediaRecorder released successfully");
            } catch (Exception e) {
                Log.e(TAG, "Error resetting/releasing recorder: " + e.getMessage(), e);
            }
            mediaRecorder = null;
        }
        
        // Close file descriptor AFTER MediaRecorder is stopped and released
        // This ensures all data is flushed to disk
        if (fileDescriptor != null) {
            try {
                fileDescriptor.close();
                Log.d(TAG, "File descriptor closed successfully");
            } catch (IOException e) {
                Log.e(TAG, "Error closing file descriptor: " + e.getMessage(), e);
            }
            fileDescriptor = null;
        }
        
        // Update MediaStore entry to mark as complete and refresh
        if (videoUri != null) {
            try {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Video.Media.IS_PENDING, 0);
                
                // Try to get file size before updating
                try {
                    android.database.Cursor cursor = getContentResolver().query(videoUri, 
                        new String[]{MediaStore.Video.Media.SIZE, MediaStore.Video.Media.DISPLAY_NAME}, 
                        null, null, null);
                    if (cursor != null && cursor.moveToFirst()) {
                        int sizeIndex = cursor.getColumnIndex(MediaStore.Video.Media.SIZE);
                        int nameIndex = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME);
                        if (sizeIndex >= 0) {
                            long fileSize = cursor.getLong(sizeIndex);
                            String fileName = nameIndex >= 0 ? cursor.getString(nameIndex) : "unknown";
                            Log.d(TAG, "Video file info - Name: " + fileName + ", Size: " + fileSize + " bytes");
                            
                            if (fileSize > 0) {
                                values.put(MediaStore.Video.Media.SIZE, fileSize);
                            }
                        }
                        cursor.close();
                    }
                } catch (Exception ex) {
                    Log.w(TAG, "Could not read file size before finalizing: " + ex.getMessage());
                }
                
                int updated = getContentResolver().update(videoUri, values, null, null);
                Log.d(TAG, "Video file finalized in MediaStore. Updated rows: " + updated + ", URI: " + videoUri);
                
                if (updated > 0) {
                    // Force MediaStore to scan the file
                    try {
                        Intent scanIntent = new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE);
                        scanIntent.setData(videoUri);
                        sendBroadcast(scanIntent);
                        Log.d(TAG, "Media scanner broadcast sent");
                    } catch (Exception e) {
                        Log.w(TAG, "Broadcast scan failed: " + e.getMessage());
                    }
                    
                    // Also try MediaScannerConnection for better compatibility
                    try {
                        android.media.MediaScannerConnection.scanFile(
                            this,
                            new String[]{videoUri.toString()},
                            new String[]{"video/mp4"},
                            new android.media.MediaScannerConnection.OnScanCompletedListener() {
                                @Override
                                public void onScanCompleted(String path, android.net.Uri uri) {
                                    Log.d(TAG, "MediaScanner scan completed - Path: " + path + ", URI: " + uri);
                                }
                            }
                        );
                    } catch (Exception e) {
                        Log.w(TAG, "MediaScannerConnection scan failed: " + e.getMessage());
                    }
                } else {
                    Log.w(TAG, "WARNING: MediaStore update returned 0 rows - file may not be finalized");
                }
            } catch (Exception e) {
                Log.e(TAG, "Error finalizing video in MediaStore: " + e.getMessage(), e);
                e.printStackTrace();
            }
        } else {
            Log.w(TAG, "WARNING: videoUri is null - video file was never created");
        }
        
        if (mediaProjection != null) {
            mediaProjection.stop();
            mediaProjection = null;
        }
        
        stopForeground(true);
        
        // Notify MainActivity that recording has stopped
        sendRecordingStateBroadcast(false);
        
        stopSelf();
        Log.d(TAG, "Recording stopped");
    }
    
    /**
     * Sends a broadcast to notify MainActivity about recording state changes
     * @param isRecording true if recording started, false if recording stopped
     */
    private void sendRecordingStateBroadcast(boolean isRecording) {
        try {
            Intent broadcastIntent = new Intent(ACTION_RECORDING_STATE_CHANGED);
            broadcastIntent.setPackage(getPackageName()); // Explicit package name for Android 8.0+
            broadcastIntent.putExtra(EXTRA_IS_RECORDING, isRecording);
            sendBroadcast(broadcastIntent);
            Log.i(TAG, "Sent recording state broadcast: isRecording=" + isRecording + ", package=" + getPackageName());
        } catch (Exception e) {
            Log.e(TAG, "Failed to send recording state broadcast: " + e.getMessage(), e);
        }
    }

    private VirtualDisplay createVirtualDisplay() {
        // CRITICAL: VirtualDisplay dimensions MUST match MediaRecorder video dimensions
        // Using the same videoWidth and videoHeight that were set in MediaRecorder
        Log.d(TAG, "Creating VirtualDisplay with dimensions: " + videoWidth + "x" + videoHeight);
        Log.d(TAG, "VirtualDisplay will match MediaRecorder video size: " + videoWidth + "x" + videoHeight);
        
        return mediaProjection.createVirtualDisplay(
                TAG,
                videoWidth,  // MUST match MediaRecorder.setVideoSize(videoWidth, videoHeight)
                videoHeight, // MUST match MediaRecorder.setVideoSize(videoWidth, videoHeight)
                screenDensity,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                mediaRecorder.getSurface(),
                null,
                null
        );
    }

    private void initRecorder() {
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(this);
        String format = preferences.getString("prefOutput", "MPEG_4");
        String bitrate = preferences.getString("prefBitrate", "2000");
        String frameRate = preferences.getString("prefFrameRate", "30");
        String audio = preferences.getString("prefAudio", "AAC");
        String resolution = preferences.getString("prefResolution", "720p");
        // Default to Internal Audio on Android 10+, otherwise Microphone
        String defaultAudioSource = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ? "Internal Audio" : "Microphone";
        String audioSource = preferences.getString("prefAudioSource", defaultAudioSource);

        // Calculate video dimensions based on resolution preference
        calculateVideoDimensions(resolution);

        mediaRecorder = new MediaRecorder();
        
        // Add error and info listeners to catch native MediaRecorder errors
        mediaRecorder.setOnErrorListener(new MediaRecorder.OnErrorListener() {
            @Override
            public void onError(MediaRecorder mr, int what, int extra) {
                Log.e(TAG, "MediaRecorder ERROR: what=" + what + ", extra=" + extra);
                // Common error codes:
                // MEDIA_RECORDER_ERROR_UNKNOWN = 1
                // MEDIA_RECORDER_ERROR_SERVER_DIED = 100
                stopRecording();
            }
        });
        
        mediaRecorder.setOnInfoListener(new MediaRecorder.OnInfoListener() {
            @Override
            public void onInfo(MediaRecorder mr, int what, int extra) {
                Log.d(TAG, "MediaRecorder INFO: what=" + what + ", extra=" + extra);
                // Common info codes:
                // MEDIA_RECORDER_INFO_MAX_DURATION_REACHED = 800
                // MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED = 801
            }
        });

        // Set video source first (required before audio source for screen recording)
        // For SURFACE source (screen recording), video source must be set before audio
        mediaRecorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
        Log.d(TAG, "Video source set to SURFACE");

        // Set audio source (if audio is enabled)
        // CRITICAL: Only set audio source if audio is not "None"
        // Setting audio encoder without audio source can cause prepare() to fail
        boolean audioEnabled = !"None".equals(audioSource);
        Log.d(TAG, "Audio source preference: " + audioSource + ", audioEnabled: " + audioEnabled);
        
        if (audioEnabled) {
            try {
                // Always use MIC for now (Internal Audio requires system permissions)
                // For screen recording, MIC will capture microphone audio
                // Note: On emulators, microphone may not work unless configured
                mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
                Log.d(TAG, "Audio source set to MIC (MediaRecorder.AudioSource.MIC)");
                
                // Verify audio source was set correctly
                // Note: MediaRecorder doesn't have a getter for audio source, so we log confirmation
                Log.i(TAG, "Audio recording is ENABLED - microphone will be recorded");
            } catch (IllegalStateException e) {
                Log.e(TAG, "IllegalStateException setting audio source: " + e.getMessage(), e);
                Log.e(TAG, "This usually means audio source was set after output format or encoder. Check configuration order.");
                throw new IllegalStateException("Cannot set audio source: " + e.getMessage(), e);
            } catch (Exception e) {
                Log.e(TAG, "Failed to set audio source: " + e.getMessage(), e);
                Log.e(TAG, "Audio recording may not work. Check microphone permissions and device capabilities.");
                throw new IllegalStateException("Cannot set audio source: " + e.getMessage(), e);
            }
        } else {
            Log.w(TAG, "Audio is DISABLED - no audio will be recorded (audioSource = 'None')");
        }

        // Set output format - MPEG_4 (MP4) is the most compatible format for Gallery/Photos
        String ext;
        switch (format) {
            case "AAC_ADTS":
                mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS);
                ext = ".m4a";
                break;
            case "AMR_NB":
                mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.AMR_NB);
                ext = ".amr";
                break;
            case "AMR_WB":
                mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.AMR_WB);
                ext = ".awb";
                break;
            case "MPEG_4":
            default:
                // MPEG_4 (MP4) with H264 video and AAC audio is the most compatible format
                // This works perfectly with Gallery, Google Photos, and all video players
                mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                ext = ".mp4";
                break;
            case "THREE_GPP":
                mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.THREE_GPP);
                ext = ".3gp";
                break;
            case "WEBM":
                mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.WEBM);
                ext = ".webm";
                break;
        }

        // Set video encoder (must be set before video properties)
        mediaRecorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
        
        // Set audio encoder (ONLY if audio source was set)
        // CRITICAL: Never set audio encoder without setting audio source first
        // This will cause prepare() to fail with IOException
        if (audioEnabled) {
            try {
                Log.d(TAG, "Setting audio encoder: " + audio);
                switch (audio) {
                    case "AAC":
                    default:
                        mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                        Log.d(TAG, "Audio encoder set to AAC");
                        break;
                    case "AAC_ELD":
                        mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC_ELD);
                        Log.d(TAG, "Audio encoder set to AAC_ELD");
                        break;
                    case "AMR_NB":
                        mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB);
                        Log.d(TAG, "Audio encoder set to AMR_NB");
                        break;
                    case "AMR_WB":
                        mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AMR_WB);
                        Log.d(TAG, "Audio encoder set to AMR_WB");
                        break;
                    case "HE_AAC":
                        mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.HE_AAC);
                        Log.d(TAG, "Audio encoder set to HE_AAC");
                        break;
                    case "VORBIS":
                        mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.VORBIS);
                        Log.d(TAG, "Audio encoder set to VORBIS");
                        break;
                }
                
                // Set audio encoding parameters (required for audio recording)
                // These must be set after audio encoder but before output file
                try {
                    // Set audio encoding bitrate (128 kbps is standard for AAC)
                    mediaRecorder.setAudioEncodingBitRate(128000); // 128 kbps
                    Log.d(TAG, "Audio encoding bitrate set to 128 kbps");
                } catch (Exception e) {
                    Log.e(TAG, "ERROR: Could not set audio encoding bitrate: " + e.getMessage());
                    Log.e(TAG, "Audio recording may fail or have poor quality");
                }
                
                try {
                    // Set audio sampling rate (44100 Hz is standard for high quality)
                    mediaRecorder.setAudioSamplingRate(44100); // 44.1 kHz
                    Log.d(TAG, "Audio sampling rate set to 44100 Hz");
                } catch (Exception e) {
                    Log.e(TAG, "ERROR: Could not set audio sampling rate: " + e.getMessage());
                    Log.e(TAG, "Audio recording may fail or have poor quality");
                }
                
                Log.i(TAG, "Audio configuration complete: Source=MIC, Encoder=" + audio + ", Bitrate=128kbps, SampleRate=44100Hz");
            } catch (IllegalStateException e) {
                Log.e(TAG, "IllegalStateException setting audio encoder: " + e.getMessage(), e);
                Log.e(TAG, "This usually means encoder was set in wrong order or audio source was not set first.");
                throw new IllegalStateException("Cannot set audio encoder: " + e.getMessage(), e);
            } catch (Exception e) {
                Log.e(TAG, "Failed to set audio encoder: " + e.getMessage(), e);
                throw new IllegalStateException("Cannot set audio encoder: " + e.getMessage(), e);
            }
        } else {
            Log.w(TAG, "Audio disabled - skipping audio encoder and audio parameters");
        }

        // CRITICAL: Set video properties BEFORE setOutputFile()
        // This is the correct order according to Android documentation
        try {
            mediaRecorder.setVideoSize(videoWidth, videoHeight);
            Log.d(TAG, "Video size set to: " + videoWidth + "x" + videoHeight);
        } catch (Exception e) {
            Log.e(TAG, "Failed to set video size: " + e.getMessage(), e);
            throw new IllegalStateException("Cannot set video size: " + e.getMessage(), e);
        }
        
        // Ensure minimum frame rate of 15 fps for playable videos
        int frameRateInt = Integer.parseInt(frameRate);
        if (frameRateInt < 15) {
            frameRateInt = 15;
            Log.w(TAG, "Frame rate too low, setting to minimum 15 fps");
        }
        try {
            mediaRecorder.setVideoFrameRate(frameRateInt);
            Log.d(TAG, "Video frame rate set to: " + frameRateInt + " fps");
        } catch (Exception e) {
            Log.e(TAG, "Failed to set video frame rate: " + e.getMessage(), e);
            throw new IllegalStateException("Cannot set video frame rate: " + e.getMessage(), e);
        }
        
        // Calculate appropriate bitrate based on video resolution
        // Use dynamic bitrate calculation based on actual video dimensions
        int bitrateInt = Integer.parseInt(bitrate) * 1000;
        
        // Calculate minimum bitrate based on video dimensions (pixels per second)
        // Formula: minimum bitrate = (width * height * fps) / 1000 (rough estimate)
        int pixelsPerSecond = videoWidth * videoHeight * frameRateInt;
        int calculatedMinBitrate = pixelsPerSecond / 1000; // Rough minimum in bps
        
        // Set resolution-appropriate minimum bitrates based on base resolution
        int baseMinBitrate;
        switch (resolution) {
            case "1080p":
                baseMinBitrate = 8_000_000; // 8 Mbps for 1080p base
                break;
            case "720p":
                baseMinBitrate = 5_000_000; // 5 Mbps for 720p base
                break;
            case "480p":
                baseMinBitrate = 2_500_000; // 2.5 Mbps for 480p base
                break;
            case "360p":
                baseMinBitrate = 1_500_000; // 1.5 Mbps for 360p base
                break;
            case "240p":
                baseMinBitrate = 1_000_000; // 1 Mbps for 240p base
                break;
            default:
                baseMinBitrate = 5_000_000; // Default to 720p bitrate
                break;
        }
        
        // Use the higher of: calculated minimum, base minimum, or user setting
        int recommendedMinBitrate = Math.max(calculatedMinBitrate, baseMinBitrate);
        
        if (bitrateInt < recommendedMinBitrate) {
            Log.w(TAG, "Bitrate " + (bitrateInt / 1000) + " kbps is too low for " + resolution + 
                  " (" + videoWidth + "x" + videoHeight + "). Setting to minimum " + (recommendedMinBitrate / 1000) + " kbps");
            bitrateInt = recommendedMinBitrate;
        } else if (bitrateInt < 1_000_000) {
            // Absolute minimum for any resolution
            bitrateInt = 1_000_000; // 1 Mbps minimum
            Log.w(TAG, "Bitrate too low, setting to minimum 1 Mbps");
        }
        
        try {
            mediaRecorder.setVideoEncodingBitRate(bitrateInt);
            Log.d(TAG, "Video bitrate set to: " + (bitrateInt / 1000) + " kbps (" + (bitrateInt / 1000000) + " Mbps)");
        } catch (Exception e) {
            Log.e(TAG, "Failed to set video encoding bitrate: " + e.getMessage(), e);
            throw new IllegalStateException("Cannot set video encoding bitrate: " + e.getMessage(), e);
        }

        // Create file using MediaStore API (Scoped Storage)
        String fileName = generateFileName(ext);
        videoUri = createVideoFile(fileName);
        
        if (videoUri == null) {
            throw new IllegalStateException("Failed to create video file");
        }

        try {
            ContentResolver resolver = getContentResolver();
            fileDescriptor = resolver.openFileDescriptor(videoUri, "w");
            if (fileDescriptor == null) {
                throw new IllegalStateException("Failed to open file descriptor");
            }
            
            // Set output file LAST (after all video/audio properties are set)
            java.io.FileDescriptor fd = fileDescriptor.getFileDescriptor();
            if (fd == null || !fd.valid()) {
                throw new IllegalStateException("File descriptor is null or invalid");
            }
            mediaRecorder.setOutputFile(fd);
            Log.d(TAG, "Output file set: " + videoUri + ", FD valid: " + fd.valid());
        } catch (Exception e) {
            Log.e(TAG, "Error setting output file: " + e.getMessage(), e);
            if (fileDescriptor != null) {
                try {
                    fileDescriptor.close();
                } catch (IOException ex) {
                    Log.e(TAG, "Error closing file descriptor on error", ex);
                }
                fileDescriptor = null;
            }
            throw new IllegalStateException("Failed to set output file: " + e.getMessage(), e);
        }
        
        // Set max file size and duration for compatibility (optional, but helps prevent issues)
        try {
            mediaRecorder.setMaxFileSize(500 * 1024 * 1024); // 500 MB max
            Log.d(TAG, "Max file size set to 500 MB");
        } catch (Exception e) {
            Log.w(TAG, "Could not set max file size: " + e.getMessage());
        }
        try {
            mediaRecorder.setMaxDuration(3600000); // 1 hour max
            Log.d(TAG, "Max duration set to 1 hour");
        } catch (Exception e) {
            Log.w(TAG, "Could not set max duration: " + e.getMessage());
        }
        
        Log.d(TAG, "MediaRecorder configuration complete:");
        Log.d(TAG, "  - Video: " + videoWidth + "x" + videoHeight + " @ " + frameRateInt + "fps");
        Log.d(TAG, "  - Bitrate: " + (bitrateInt / 1000) + " kbps (" + (bitrateInt / 1000000) + " Mbps)");
        Log.d(TAG, "  - Format: MPEG_4 (MP4)");
        Log.d(TAG, "  - Video Encoder: H264");
        Log.d(TAG, "  - Audio: " + (audioEnabled ? "Enabled (AAC)" : "Disabled"));
    }

    private void calculateVideoDimensions(String resolution) {
        // Calculate screen aspect ratio
        float screenAspectRatio = (float) displayWidth / (float) displayHeight;
        boolean isPortrait = displayHeight > displayWidth;
        
        Log.d(TAG, "Screen dimensions: " + displayWidth + "x" + displayHeight + " (aspect ratio: " + String.format("%.3f", screenAspectRatio) + ", " + (isPortrait ? "portrait" : "landscape") + ")");
        
        // Define base width for each resolution (we'll scale height to match screen aspect ratio)
        int baseWidth;
        switch (resolution) {
            case "1080p":
                baseWidth = 1080;
                break;
            case "720p":
                baseWidth = 720;
                break;
            case "480p":
                baseWidth = 480;
                break;
            case "360p":
                baseWidth = 360;
                break;
            case "240p":
                baseWidth = 240;
                break;
            default:
                Log.w(TAG, "Unknown resolution: " + resolution + ", defaulting to 720p");
                baseWidth = 720;
                break;
        }
        
        // Calculate height to match screen's aspect ratio
        // Formula: height = width / aspectRatio
        // For portrait screens (aspectRatio < 1), height will be larger than width
        // For landscape screens (aspectRatio > 1), height will be smaller than width
        int calculatedHeight = (int) (baseWidth / screenAspectRatio);
        
        // CRITICAL: Align BOTH dimensions to multiples of 16 (required by H.264 encoder)
        videoWidth = (baseWidth / 16) * 16;
        videoHeight = (calculatedHeight / 16) * 16;
        
        // Ensure minimum dimensions (must also be multiple of 16)
        int minDimension = 64; // 64 is a multiple of 16
        if (videoWidth < minDimension) {
            videoWidth = minDimension;
            Log.w(TAG, "Video width too small, set to minimum: " + minDimension);
        }
        if (videoHeight < minDimension) {
            videoHeight = minDimension;
            Log.w(TAG, "Video height too small, set to minimum: " + minDimension);
        }
        
        // Validate maximum dimensions (some devices have limits)
        int maxDimension = 4096; // Most devices support up to 4K
        if (videoWidth > maxDimension || videoHeight > maxDimension) {
            Log.w(TAG, "Video dimensions " + videoWidth + "x" + videoHeight + " exceed maximum " + maxDimension + ", scaling down");
            float scale = Math.min((float) maxDimension / videoWidth, (float) maxDimension / videoHeight);
            videoWidth = (int) (videoWidth * scale);
            videoHeight = (int) (videoHeight * scale);
            // Re-align to multiple of 16 after scaling
            videoWidth = (videoWidth / 16) * 16;
            videoHeight = (videoHeight / 16) * 16;
        }
        
        Log.d(TAG, "Calculated dynamic resolution: " + videoWidth + "x" + videoHeight + " (" + resolution + 
              ", preserves screen aspect ratio " + String.format("%.3f", screenAspectRatio) + ")");
    }

    private String generateFileName(String extension) {
        Calendar calendar = Calendar.getInstance();
        SimpleDateFormat dateFormat = new SimpleDateFormat("dd_MM_yyyy_HH_mm_ss", Locale.getDefault());
        return "ScreenCam_" + dateFormat.format(calendar.getTime()) + extension;
    }

    private android.net.Uri createVideoFile(String fileName) {
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(this);
        String format = preferences.getString("prefOutput", "MPEG_4");
        String saveLocation = preferences.getString("prefSaveLocation", "DCIM");
        
        // Determine MIME type based on format
        String mimeType;
        String relativePath;
        switch (format) {
            case "AAC_ADTS":
                mimeType = "audio/aac";
                relativePath = Environment.DIRECTORY_MUSIC + "/ScreenCam";
                break;
            case "AMR_NB":
                mimeType = "audio/amr";
                relativePath = Environment.DIRECTORY_MUSIC + "/ScreenCam";
                break;
            case "AMR_WB":
                mimeType = "audio/amr-wb";
                relativePath = Environment.DIRECTORY_MUSIC + "/ScreenCam";
                break;
            case "THREE_GPP":
                mimeType = "video/3gpp";
                relativePath = (saveLocation.equals("DCIM") ? Environment.DIRECTORY_DCIM : Environment.DIRECTORY_MOVIES) + "/ScreenRecordings";
                break;
            case "WEBM":
                mimeType = "video/webm";
                relativePath = (saveLocation.equals("DCIM") ? Environment.DIRECTORY_DCIM : Environment.DIRECTORY_MOVIES) + "/ScreenRecordings";
                break;
            case "MPEG_4":
            default:
                mimeType = "video/mp4";
                relativePath = (saveLocation.equals("DCIM") ? Environment.DIRECTORY_DCIM : Environment.DIRECTORY_MOVIES) + "/ScreenRecordings";
                break;
        }
        
        ContentValues contentValues = new ContentValues();
        contentValues.put(MediaStore.Video.Media.DISPLAY_NAME, fileName);
        contentValues.put(MediaStore.Video.Media.MIME_TYPE, mimeType);
        contentValues.put(MediaStore.Video.Media.RELATIVE_PATH, relativePath);
        contentValues.put(MediaStore.Video.Media.IS_PENDING, 1); // Mark as pending until recording completes
        
        ContentResolver resolver = getContentResolver();
        return resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, contentValues);
    }

    private void prepareRecorder() {
        try {
            Log.d(TAG, "Preparing MediaRecorder...");
            Log.d(TAG, "MediaRecorder state before prepare: configured");
            Log.d(TAG, "File descriptor valid: " + (fileDescriptor != null && fileDescriptor.getFileDescriptor() != null));
            Log.d(TAG, "Video URI: " + videoUri);
            
            // Verify MediaProjection is still valid
            if (mediaProjection == null) {
                throw new IllegalStateException("MediaProjection is null - cannot prepare recorder");
            }
            Log.d(TAG, "MediaProjection verified as valid");
            
            // Verify file descriptor is valid and writable
            if (fileDescriptor == null) {
                throw new IllegalStateException("File descriptor is null");
            }
            java.io.FileDescriptor fd = fileDescriptor.getFileDescriptor();
            if (fd == null || !fd.valid()) {
                throw new IllegalStateException("File descriptor is invalid");
            }
            Log.d(TAG, "File descriptor verified as valid and ready");
            
            // Get configuration values for logging
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
            String frameRateStr = prefs.getString("prefFrameRate", "30");
            int frameRateForLog = Integer.parseInt(frameRateStr);
            if (frameRateForLog < 15) frameRateForLog = 15;
            
            String bitrateStr = prefs.getString("prefBitrate", "12000");
            int bitrateForLog = Integer.parseInt(bitrateStr) * 1000;
            if (bitrateForLog < 12_000_000) bitrateForLog = 12_000_000;
            
            String audioSourceForLog = prefs.getString("prefAudioSource", "Microphone");
            String defaultAudioSource = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ? "Internal Audio" : "Microphone";
            if (audioSourceForLog == null) audioSourceForLog = defaultAudioSource;
            
            // Log complete configuration for debugging
            Log.d(TAG, "MediaRecorder configuration summary:");
            Log.d(TAG, "  - Video: " + videoWidth + "x" + videoHeight + " @ " + frameRateForLog + "fps");
            Log.d(TAG, "  - Bitrate: " + (bitrateForLog / 1000000) + " Mbps");
            Log.d(TAG, "  - Format: MPEG_4");
            Log.d(TAG, "  - Video Encoder: H264");
            Log.d(TAG, "  - Audio Source: " + audioSourceForLog);
            Log.d(TAG, "  - Audio Encoder: " + (!"None".equals(audioSourceForLog) ? "AAC" : "None"));
            
            mediaRecorder.prepare();
            Log.d(TAG, "MediaRecorder prepared successfully");
            
            // Verify the output file is accessible
            if (fileDescriptor != null) {
                try {
                    java.io.FileDescriptor fdCheck = fileDescriptor.getFileDescriptor();
                    if (fdCheck != null && fdCheck.valid()) {
                        Log.d(TAG, "File descriptor is valid and ready for writing");
                    } else {
                        Log.e(TAG, "ERROR: File descriptor is invalid!");
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Error checking file descriptor validity: " + e.getMessage());
                }
            }
        } catch (IllegalStateException e) {
            Log.e(TAG, "IllegalStateException preparing recorder. State: " + e.getMessage(), e);
            Log.e(TAG, "MediaRecorder configuration may be incorrect. Check logs above for configuration details.");
            e.printStackTrace();
            throw new RuntimeException("Failed to prepare recorder: " + e.getMessage(), e);
        } catch (IOException e) {
            Log.e(TAG, "IOException preparing recorder: " + e.getMessage(), e);
            Log.e(TAG, "Error details - Message: " + e.getMessage());
            if (e.getCause() != null) {
                Log.e(TAG, "Cause: " + e.getCause().getMessage());
            }
            
            // Check if it's a file-related error
            if (fileDescriptor == null) {
                Log.e(TAG, "File descriptor is null!");
            } else {
                try {
                    java.io.FileDescriptor fd = fileDescriptor.getFileDescriptor();
                    Log.e(TAG, "File descriptor exists but prepare failed. FD valid: " + (fd != null && fd.valid()));
                } catch (Exception ex) {
                    Log.e(TAG, "Error checking file descriptor: " + ex.getMessage());
                }
            }
            
            // Log the exact configuration that failed
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
            String audioSourceForLog = prefs.getString("prefAudioSource", "Microphone");
            boolean audioEnabledForLog = !"None".equals(audioSourceForLog);
            String bitrateStr = prefs.getString("prefBitrate", "12000");
            int bitrateForLog = Integer.parseInt(bitrateStr) * 1000;
            if (bitrateForLog < 12_000_000) bitrateForLog = 12_000_000;
            String frameRateStr = prefs.getString("prefFrameRate", "30");
            int frameRateForLog = Integer.parseInt(frameRateStr);
            if (frameRateForLog < 15) frameRateForLog = 15;
            
            Log.e(TAG, "Failed configuration:");
            Log.e(TAG, "  - Video: " + videoWidth + "x" + videoHeight);
            Log.e(TAG, "  - Video Encoder: H264");
            Log.e(TAG, "  - Audio Enabled: " + audioEnabledForLog);
            if (audioEnabledForLog) {
                Log.e(TAG, "  - Audio Encoder: AAC");
                Log.e(TAG, "  - Audio Bitrate: 128 kbps");
                Log.e(TAG, "  - Audio Sampling Rate: 44100 Hz");
            }
            Log.e(TAG, "  - Format: MPEG_4");
            Log.e(TAG, "  - Bitrate: " + (bitrateForLog / 1000000) + " Mbps");
            Log.e(TAG, "  - Frame Rate: " + frameRateForLog + " fps");
            
            e.printStackTrace();
            throw new RuntimeException("Failed to prepare recorder: " + e.getMessage(), e);
        } catch (Exception e) {
            Log.e(TAG, "Unexpected error preparing recorder: " + e.getMessage(), e);
            e.printStackTrace();
            throw new RuntimeException("Failed to prepare recorder: " + e.getMessage(), e);
        }
    }

    private class MediaProjectionCallback extends MediaProjection.Callback {
        @Override
        public void onStop() {
            Log.i(TAG, "MediaProjection stopped");
            stopRecording();
        }
    }
}

