package me.aap.fermata.auto;

import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;

/**
 * Araç Medya: asistan komutunu Google'ın Türkçe ses tanımasıyla dinler (internet varsa).
 * Çevrimdışı küçük model kısa adı ("Kaptan") iyi tanıyor ama uzun komutları ("TRT 1 aç", "Power FM aç")
 * sık yanlış anlıyordu. İnternet yoksa ya da Google tanıma kullanılamazsa çevrimdışı modele dönülür.
 */
final class GoogleDinle {
	private static final Handler ANA = new Handler(Looper.getMainLooper());

	private GoogleDinle() {
	}

	static boolean olur(Context c) {
		try {
			if (!SpeechRecognizer.isRecognitionAvailable(c)) return false;
			ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
			NetworkCapabilities nc = (cm == null) ? null : cm.getNetworkCapabilities(cm.getActiveNetwork());
			return (nc != null) && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
					&& nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Ana iş parçacığında çağrılır. Google tanıma çalışmazsa yedek (çevrimdışı) çalıştırılır. */
	static void dinle(Context c, CevrimdisiSes.Dinleyici d, Runnable yedek) {
		final SpeechRecognizer sr;
		try {
			sr = SpeechRecognizer.createSpeechRecognizer(c.getApplicationContext());
		} catch (Throwable e) {
			yedek.run();
			return;
		}
		final boolean[] bitti = {false};
		final Runnable[] zaman = new Runnable[1];
		java.util.function.BiConsumer<String, Boolean> son = (metin, yedeğeGec) -> {
			if (bitti[0]) return;
			bitti[0] = true;
			ANA.removeCallbacks(zaman[0]);
			try {
				sr.destroy();
			} catch (Throwable ignore) {
			}
			if (yedeğeGec) {
				android.util.Log.w("AracTani", "google tanima olmadi, cevrimdisi modele donuluyor");
				yedek.run();
			} else {
				android.util.Log.w("AracTani", "asistan google duydu: " + metin);
				d.bitti(metin, null);
			}
		};
		zaman[0] = () -> son.accept(null, false);
		sr.setRecognitionListener(new RecognitionListener() {
			@Override
			public void onReadyForSpeech(Bundle params) {
			}

			@Override
			public void onBeginningOfSpeech() {
			}

			@Override
			public void onRmsChanged(float rmsdB) {
				Asistan.seviye(rmsdB);
			}

			@Override
			public void onBufferReceived(byte[] buffer) {
			}

			@Override
			public void onEndOfSpeech() {
			}

			@Override
			public void onError(int error) {
				boolean sessiz = (error == SpeechRecognizer.ERROR_NO_MATCH) || (error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT);
				android.util.Log.w("AracTani", "google tanima hata=" + error);
				son.accept(null, !sessiz);
			}

			@Override
			public void onResults(Bundle results) {
				ArrayList<String> l = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
				String m = ((l == null) || l.isEmpty()) ? null : l.get(0);
				son.accept(m, false);
			}

			@Override
			public void onPartialResults(Bundle partialResults) {
				ArrayList<String> l = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
				if ((l != null) && !l.isEmpty()) d.kismi(l.get(0));
			}

			@Override
			public void onEvent(int eventType, Bundle params) {
			}
		});
		Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
		i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
		i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR");
		i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "tr-TR");
		i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
		i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
		i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, c.getPackageName());
		try {
			sr.startListening(i);
		} catch (Throwable e) {
			son.accept(null, true);
			return;
		}
		ANA.postDelayed(zaman[0], 12000);
	}
}
