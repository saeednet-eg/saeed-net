package com.saeed.monabbeh;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;

/**
 * The phone's own speech recognition, in Arabic. Nothing is sent to a service of
 * ours: either the on-device recogniser (Android 12+) or the system one.
 */
public class Voice {

    public interface Callback {
        void partial(String text);

        void result(String text);

        void error(String arabic, boolean fatal);
    }

    private SpeechRecognizer rec;
    private Callback cb;
    private boolean listening;

    public static boolean available(Context c) {
        try {
            return SpeechRecognizer.isRecognitionAvailable(c);
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean onDevice(Context c) {
        try {
            return Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(c);
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean isListening() {
        return listening;
    }

    public void start(Context c, Callback callback) {
        cb = callback;
        stop();
        try {
            if (Build.VERSION.SDK_INT >= 31 && onDevice(c)) {
                rec = SpeechRecognizer.createOnDeviceSpeechRecognizer(c);
            } else {
                rec = SpeechRecognizer.createSpeechRecognizer(c);
            }
            rec.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                    listening = true;
                }

                @Override
                public void onBeginningOfSpeech() {
                }

                @Override
                public void onRmsChanged(float rms) {
                }

                @Override
                public void onBufferReceived(byte[] buffer) {
                }

                @Override
                public void onEndOfSpeech() {
                    listening = false;
                }

                @Override
                public void onError(int error) {
                    listening = false;
                    if (cb != null) cb.error(message(error), fatal(error));
                }

                @Override
                public void onResults(Bundle results) {
                    listening = false;
                    String text = first(results);
                    if (cb != null) {
                        if (text.length() == 0) cb.error(Tr.t("مسمعتش كلام واضح. جرّب تاني."), false);
                        else cb.result(text);
                    }
                }

                @Override
                public void onPartialResults(Bundle partial) {
                    String text = first(partial);
                    if (cb != null && text.length() > 0) cb.partial(text);
                }

                @Override
                public void onEvent(int type, Bundle params) {
                }
            });
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG");
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar-EG");
            i.putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false);
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
            if (Build.VERSION.SDK_INT >= 23) i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, onDevice(c));
            rec.startListening(i);
        } catch (Throwable t) {
            listening = false;
            if (cb != null) cb.error(Tr.t("التعرف على الكلام مش شغال على الموبايل ده. اكتب الجملة بدل ما تتكلم."), true);
        }
    }

    private static String first(Bundle b) {
        if (b == null) return "";
        ArrayList<String> list = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (list == null || list.isEmpty()) return "";
        String best = list.get(0);
        return best == null ? "" : best.trim();
    }

    /** One clear Arabic line per recogniser error, and whether trying again can help. */
    static String message(int error) {
        switch (error) {
            case SpeechRecognizer.ERROR_NO_MATCH:
                return Tr.t("مسمعتش كلام واضح. جرّب تاني واتكلم أقرب للمايك.");
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return Tr.t("مسمعتش حاجة. اضغط المايك واتكلم.");
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return Tr.t("التعرف محتاج إنترنت على الموبايل ده. جرّب والنت شغال، أو اكتب الجملة.");
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return Tr.t("محتاج إذن المايك عشان أسمعك. من الإعدادات ← أذونات مهمة.");
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                return Tr.t("المايك مشغول بحاجة تانية. جرّب تاني بعد لحظة.");
            case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:
            case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE:
                return Tr.t("الموبايل ده مش بينزل العربي للتعرف على الكلام. اكتب الجملة وأنا هفهمها.");
            case SpeechRecognizer.ERROR_AUDIO:
                return Tr.t("فيه مشكلة في الصوت. جرّب تاني.");
            default:
                return Tr.t("حصلت مشكلة وأنا بسمعك. جرّب تاني أو اكتب الجملة.");
        }
    }

    static boolean fatal(int error) {
        return error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                || error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED
                || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE;
    }

    public void stop() {
        listening = false;
        if (rec != null) {
            try {
                rec.stopListening();
                rec.destroy();
            } catch (Throwable ignored) {
            }
            rec = null;
        }
    }
}
