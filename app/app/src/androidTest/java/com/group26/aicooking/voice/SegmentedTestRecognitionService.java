package com.group26.aicooking.voice;

import android.annotation.TargetApi;
import android.content.Intent;
import android.content.ContextParams;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.speech.RecognitionService;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import java.util.ArrayList;
import java.util.Collections;

/** Test APK only. Java keeps this separate service process independent of the target's Kotlin runtime. */
@TargetApi(33)
public class SegmentedTestRecognitionService extends RecognitionService {
    private final Handler main = new Handler(Looper.getMainLooper());

    final void attributeCaller(Callback listener) {
        // This service supplies fixed text, so it creates the caller context but opens no microphone.
        createContext(new ContextParams.Builder()
            .setNextAttributionSource(listener.getCallingAttributionSource()).build());
    }

    static Bundle result(String text) {
        Bundle result = new Bundle();
        result.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION,
            new ArrayList<>(Collections.singletonList(text)));
        return result;
    }

    @Override protected void onStartListening(Intent intent, Callback listener) {
        attributeCaller(listener);
        try {
            if (!RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS.equals(
                    intent.getStringExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION)) ||
                    intent.getLongExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 0) != 3000) {
                listener.error(SpeechRecognizer.ERROR_CLIENT);
                return;
            }
            boolean chinese = "zh-CN".equals(intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE));
            listener.readyForSpeech(new Bundle());
            listener.beginningOfSpeech();
            if (chinese) listener.endOfSpeech();
            listener.segmentResults(result(chinese ? "我有番茄，" : "I have tomatoes"));
            if (!chinese) listener.endOfSpeech();
            main.postDelayed(() -> {
                try {
                    listener.beginningOfSpeech();
                    listener.segmentResults(result(chinese ? "还有鸡蛋。" : "and eggs."));
                    sendBroadcast(new Intent("com.group26.aicooking.test.SEGMENTS_READY")
                        .setPackage("com.group26.aicooking"));
                } catch (RemoteException ignored) { /* The client may have cancelled. */ }
            }, 100);
            main.postDelayed(() -> {
                try { listener.endOfSegmentedSession(); } catch (RemoteException ignored) {}
            }, 3000);
        } catch (RemoteException ignored) {}
    }

    @Override protected void onStopListening(Callback listener) {
        try { listener.endOfSegmentedSession(); } catch (RemoteException ignored) {}
    }
    @Override protected void onCancel(Callback listener) { /* Leave delayed callbacks in flight to test cancellation. */ }

    public static class Legacy extends SegmentedTestRecognitionService {
        @Override protected void onStartListening(Intent intent, Callback listener) {
            attributeCaller(listener);
            try {
                listener.readyForSpeech(new Bundle());
                listener.beginningOfSpeech();
                listener.endOfSpeech();
                listener.results(result("Keep stirring for two minutes."));
            } catch (RemoteException ignored) {}
        }
        @Override protected void onStopListening(Callback listener) {}
    }
}
