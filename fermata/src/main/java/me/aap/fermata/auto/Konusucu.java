package me.aap.fermata.auto;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Locale;

import me.aap.utils.log.Log;

/**
 * Araç Medya: navigasyon anonsları. Türkçe konuşur; konuşurken radyonun sesi kısılır,
 * bitince eski haline döner.
 */
public final class Konusucu {
	private static final Handler ANA = new Handler(Looper.getMainLooper());
	private static TextToSpeech tts;
	private static boolean hazir;
	private static String bekleyen;
	private static AudioFocusRequest odak;

	private Konusucu() {
	}

	public static void soyle(Context c, String metin) {
		if ((metin == null) || metin.isBlank()) return;
		Context ctx = c.getApplicationContext();
		ANA.post(() -> {
			if (tts == null) {
				bekleyen = metin;
				tts = new TextToSpeech(ctx, st -> {
					if (st != TextToSpeech.SUCCESS) {
						Log.e("Konusucu baslatilamadi");
						tts = null;
						return;
					}
					tts.setLanguage(new Locale("tr", "TR"));
					tts.setAudioAttributes(new AudioAttributes.Builder()
							.setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
							.setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
					tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
						@Override
						public void onStart(String id) {
						}

						@Override
						public void onDone(String id) {
							ANA.post(() -> odakBirak(ctx));
						}

						@Override
						public void onError(String id) {
							ANA.post(() -> odakBirak(ctx));
						}
					});
					hazir = true;
					String b = bekleyen;
					bekleyen = null;
					if (b != null) konus(ctx, b);
				});
			} else if (hazir) {
				konus(ctx, metin);
			} else {
				bekleyen = metin;
			}
		});
	}

	private static void konus(Context ctx, String metin) {
		AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
		if ((am != null) && (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)) {
			odak = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
					.setAudioAttributes(new AudioAttributes.Builder()
							.setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
							.setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
					.build();
			am.requestAudioFocus(odak);
		}
		tts.speak(metin, TextToSpeech.QUEUE_FLUSH, new Bundle(), "nav");
	}

	private static void odakBirak(Context ctx) {
		if (odak == null) return;
		AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
		if ((am != null) && (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)) am.abandonAudioFocusRequest(odak);
		odak = null;
	}
}
