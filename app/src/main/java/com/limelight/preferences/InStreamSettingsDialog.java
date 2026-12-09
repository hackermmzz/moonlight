package com.limelight.preferences;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Build;
import android.preference.PreferenceManager;
import android.view.Display;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import com.limelight.R;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

public final class InStreamSettingsDialog {
    // Match the range and increments of the bitrate preference in preferences.xml.
    private static final int MIN_BITRATE_KBPS = 500;
    private static final int MAX_BITRATE_KBPS = 150000;
    private static final int BITRATE_STEP_KBPS = 500;

    private InStreamSettingsDialog() {
    }

    public static AlertDialog create(Activity activity, Runnable onApply) {
        PreferenceConfiguration current = PreferenceConfiguration.readPreferences(activity);
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(activity);
        String currentResolution = current.width + "x" + current.height;
        String currentFps = Integer.toString(current.fps);
        String currentPacing = preferences.getString(PreferenceConfiguration.FRAME_PACING_PREF_STRING,
                PreferenceConfiguration.DEFAULT_FRAME_PACING);

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        View content = LayoutInflater.from(builder.getContext()).inflate(R.layout.in_stream_video_settings, null);
        Spinner resolution = content.findViewById(R.id.stream_video_resolution);
        Spinner frameRate = content.findViewById(R.id.stream_video_fps);
        Spinner pacing = content.findViewById(R.id.stream_video_pacing);
        CheckBox reduceRefreshRate = content.findViewById(R.id.stream_video_reduce_refresh_rate);
        SeekBar bitrate = content.findViewById(R.id.stream_video_bitrate);
        TextView bitrateValue = content.findViewById(R.id.stream_video_bitrate_value);

        Display display = activity.getWindowManager().getDefaultDisplay();
        int maxWidth = StreamSettings.getMaxSupportedResolutionWidth(activity, display);
        List<String> resolutionValues = configureSpinner(resolution, R.array.resolution_names,
                R.array.resolution_values, currentResolution, value -> maxWidth == 0 ||
                        Integer.parseInt(value.substring(0, value.indexOf('x'))) <= maxWidth);

        float maxFps = display.getRefreshRate();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            for (Display.Mode mode : display.getSupportedModes()) {
                maxFps = Math.max(maxFps, mode.getRefreshRate());
            }
        }
        // Keep 30 and 60 FPS available and leave room for rounded refresh rates, as in StreamSettings.
        float supportedFps = Math.max(60, maxFps + 2);
        List<String> frameRateValues = configureSpinner(frameRate, R.array.fps_names,
                R.array.fps_values, currentFps, value -> current.unlockFps || Integer.parseInt(value) <= supportedFps);
        List<String> pacingValues = configureSpinner(pacing, R.array.video_frame_pacing_names,
                R.array.video_frame_pacing_values, currentPacing, value -> true);
        reduceRefreshRate.setChecked(current.reduceRefreshRate);

        int maxProgress = (MAX_BITRATE_KBPS - MIN_BITRATE_KBPS) / BITRATE_STEP_KBPS;
        int initialProgress = Math.max(0, Math.min(maxProgress,
                Math.round((current.bitrate - MIN_BITRATE_KBPS) / (float) BITRATE_STEP_KBPS)));
        bitrate.setMax(maxProgress);
        bitrate.setKeyProgressIncrement(2);
        bitrate.setProgress(initialProgress);
        bitrateValue.setText(activity.getString(R.string.in_stream_bitrate_value, current.bitrate / 1000f));
        bitrate.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                int bitrateKbps = getBitrate(progress, initialProgress, current.bitrate);
                bitrateValue.setText(activity.getString(R.string.in_stream_bitrate_value, bitrateKbps / 1000f));
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
            }
        });

        return builder.setTitle(R.string.stream_menu_settings)
                .setView(content)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.in_stream_settings_apply, (dialog, which) -> {
                    String newResolution = resolutionValues.get(resolution.getSelectedItemPosition());
                    String newFps = frameRateValues.get(frameRate.getSelectedItemPosition());
                    String newPacing = pacingValues.get(pacing.getSelectedItemPosition());
                    int newBitrate = getBitrate(bitrate.getProgress(), initialProgress, current.bitrate);
                    boolean newReduceRefreshRate = reduceRefreshRate.isChecked();
                    if (newResolution.equals(currentResolution) && newFps.equals(currentFps) &&
                            newPacing.equals(currentPacing) && newBitrate == current.bitrate &&
                            newReduceRefreshRate == current.reduceRefreshRate) {
                        return;
                    }

                    preferences.edit()
                            .putString(PreferenceConfiguration.RESOLUTION_PREF_STRING, newResolution)
                            .putString(PreferenceConfiguration.FPS_PREF_STRING, newFps)
                            .putInt(PreferenceConfiguration.BITRATE_PREF_STRING, newBitrate)
                            .putString(PreferenceConfiguration.FRAME_PACING_PREF_STRING, newPacing)
                            .putBoolean(PreferenceConfiguration.REDUCE_REFRESH_RATE_PREF_STRING, newReduceRefreshRate)
                            .apply();
                    onApply.run();
                })
                .create();
    }

    private static List<String> configureSpinner(Spinner spinner, int namesId, int valuesId,
                                                  String currentValue, Predicate<String> supported) {
        String[] names = spinner.getResources().getStringArray(namesId);
        String[] values = spinner.getResources().getStringArray(valuesId);
        List<String> availableNames = new ArrayList<>();
        List<String> availableValues = new ArrayList<>();
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(currentValue) || supported.test(values[i])) {
                availableNames.add(names[i]);
                availableValues.add(values[i]);
            }
        }
        // Preserve saved native or custom values even if they aren't part of the preset arrays.
        if (!availableValues.contains(currentValue)) {
            availableNames.add(currentValue);
            availableValues.add(currentValue);
        }

        ArrayAdapter<String> adapter = new ArrayAdapter<>(spinner.getContext(),
                android.R.layout.simple_spinner_item, availableNames);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(availableValues.indexOf(currentValue));
        return availableValues;
    }

    private static int getBitrate(int progress, int initialProgress, int initialBitrate) {
        // Keep an existing custom bitrate unchanged until the slider moves to a different step.
        return progress == initialProgress ? initialBitrate : MIN_BITRATE_KBPS + progress * BITRATE_STEP_KBPS;
    }
}
