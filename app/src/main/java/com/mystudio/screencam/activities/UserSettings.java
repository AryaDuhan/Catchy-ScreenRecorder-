package com.mystudio.screencam.activities;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.mystudio.screencam.R;

public class UserSettings extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getSupportFragmentManager()
                .beginTransaction()
                .replace(android.R.id.content, new UserSettingsFragment())
                .commit();
    }

    public static class UserSettingsFragment extends PreferenceFragmentCompat {
        private SharedPreferences sharedPreferences;

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            setPreferencesFromResource(R.xml.settings, rootKey);
            sharedPreferences = PreferenceManager.getDefaultSharedPreferences(requireContext());

            // Update summaries to show selected values
            updatePreferenceSummaries();

            // Handle preference changes to update summaries
            setupPreferenceChangeListeners();

            // Handle reset settings preference
            Preference prefClear = findPreference("prefClear");
            if (prefClear != null) {
                prefClear.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
                    @Override
                    public boolean onPreferenceClick(Preference preference) {
                        showResetDialog();
                        return true;
                    }
                });
            }
        }

        private void updatePreferenceSummaries() {
            // Update each ListPreference summary to show current value
            updateListPreferenceSummary("prefResolution", R.array.resolution, R.array.resolutionValues);
            updateListPreferenceSummary("prefOutput", R.array.format, R.array.formatValues);
            updateListPreferenceSummary("prefBitrate", R.array.bitrate, R.array.bitrateValues);
            updateListPreferenceSummary("prefFrameRate", R.array.framerate, R.array.framerateValues);
            updateListPreferenceSummary("prefAudioSource", R.array.audioSource, R.array.audioSourceValues);
            updateListPreferenceSummary("prefAudio", R.array.audio, R.array.audioValues);
            updateListPreferenceSummary("prefSaveLocation", R.array.saveLocation, R.array.saveLocationValues);
        }

        private void updateListPreferenceSummary(String key, int entriesResId, int entryValuesResId) {
            androidx.preference.ListPreference pref = findPreference(key);
            if (pref != null) {
                String value = sharedPreferences.getString(key, null);
                if (value != null) {
                    String[] entries = getResources().getStringArray(entriesResId);
                    String[] entryValues = getResources().getStringArray(entryValuesResId);
                    for (int i = 0; i < entryValues.length; i++) {
                        if (entryValues[i].equals(value)) {
                            pref.setSummary(entries[i]);
                            break;
                        }
                    }
                }
            }
        }

        private void setupPreferenceChangeListeners() {
            SharedPreferences.OnSharedPreferenceChangeListener listener = new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
                    if ("prefResolution".equals(key)) {
                        updateListPreferenceSummary(key, R.array.resolution, R.array.resolutionValues);
                    } else if ("prefOutput".equals(key)) {
                        updateListPreferenceSummary(key, R.array.format, R.array.formatValues);
                    } else if ("prefBitrate".equals(key)) {
                        updateListPreferenceSummary(key, R.array.bitrate, R.array.bitrateValues);
                    } else if ("prefFrameRate".equals(key)) {
                        updateListPreferenceSummary(key, R.array.framerate, R.array.framerateValues);
                    } else if ("prefAudioSource".equals(key)) {
                        updateListPreferenceSummary(key, R.array.audioSource, R.array.audioSourceValues);
                    } else if ("prefAudio".equals(key)) {
                        updateListPreferenceSummary(key, R.array.audio, R.array.audioValues);
                    } else if ("prefSaveLocation".equals(key)) {
                        updateListPreferenceSummary(key, R.array.saveLocation, R.array.saveLocationValues);
                    }
                }
            };
            sharedPreferences.registerOnSharedPreferenceChangeListener(listener);
        }

        private void showResetDialog() {
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.reset_dialog_title)
                    .setCancelable(true)
                    .setPositiveButton(R.string.reset_dialog_positive_button_text,
                            new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface dialog, int id) {
                                    SharedPreferences.Editor editor = sharedPreferences.edit();
                                    editor.clear();
                                    editor.apply();

                                    Toast.makeText(requireContext(), R.string.reset_dialog_success_text,
                                            Toast.LENGTH_SHORT).show();
                                    
                                    // Reload preferences
                                    getPreferenceScreen().removeAll();
                                    setPreferenceScreen(null);
                                    onCreatePreferences(null, null);
                                }
                            })
                    .setNegativeButton(R.string.reset_dialog_negative_button_text,
                            new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface dialog, int id) {
                                    dialog.cancel();
                                }
                            })
                    .show();
        }
    }
}


