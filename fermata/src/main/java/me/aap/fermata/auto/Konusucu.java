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

	/** Konuşma bitince bir kez çalışacak iş (asistan karşılamadan sonra dinlemeye başlar). */
	private static Runnable bitince;

	static void bitti() {
		Runnable r = bitince;
		bitince = null;
		if (r != null) ANA.post(r);
	}

	/**
	 * Söyler; konuşma bitince (ya da en geç azamiMs sonra) bitinceIs bir kez çalışır.
	 * Mikrofonun asistanın kendi sesini duymaması için dinleme buna bağlanır.
	 */
	public static void soyle(Context c, String metin, Runnable bitinceIs, long azamiMs) {
		final boolean[] oldu = {false};
		Runnable bir = () -> {
			if (oldu[0]) return;
			oldu[0] = true;
			bitinceIs.run();
		};
		ANA.post(() -> {
			bitince = bir;
			ANA.postDelayed(bir, azamiMs);
		});
		soyle(c, metin);
	}

	public static void soyle(Context c, String metin) {
		if ((metin == null) || metin.isBlank()) return;
		Context ctx = c.getApplicationContext();
		// Sık cümleler önceden seslendirilmiş doğal sesle
		if (DogalSes.cal(ctx, metin)) return;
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
					ayarUygula(ctx);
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
							bitti();
						}

						@Override
						public void onError(String id) {
							ANA.post(() -> odakBirak(ctx));
							bitti();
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

	/** Asistan ayarındaki sesi ve konuşma hızını uygular. */
	public static void ayarUygula(Context c) {
		if (tts == null) return;
		android.content.SharedPreferences p = c.getSharedPreferences("arac_asistan", Context.MODE_PRIVATE);
		// Biraz daha yavaş ve yumuşak (ayarda hız seçilmişse o geçerli)
		tts.setSpeechRate(p.getFloat("hiz", 0.93f));
		// Doğal ses (Hale, kadın) açıksa telefon sesi de kadın olsun: eski seçimi bir kez sıfırla
		if (DogalSes.acik(c) && !p.getBoolean("kadinSesGecis1", false)) {
			p.edit().putBoolean("kadinSesGecis1", true).remove("ses").apply();
		}
		String ad = p.getString("ses", "");
		if (ad.isEmpty()) {
			// Ses seçilmemişse telefondaki en kaliteli Türkçe sesi kullan (internet varsa Google'ın internet sesi)
			try {
				android.speech.tts.Voice en = null;
				boolean net = GoogleDinle.olur(c);
				for (android.speech.tts.Voice v : tts.getVoices()) {
					if (!"tr".equals(v.getLocale().getLanguage()) || v.getFeatures().contains("notInstalled")) continue;
					if (v.isNetworkConnectionRequired() && !net) continue;
					int q = puan(v), eq = (en == null) ? Integer.MIN_VALUE : puan(en);
					if (q > eq) en = v;
				}
				if (en != null) {
					tts.setVoice(en);
					secili = en.getName();
				}
			} catch (Throwable ignore) {
			}
			return;
		}
		try {
			for (android.speech.tts.Voice v : tts.getVoices()) {
				if (v.getName().equals(ad)) {
					tts.setVoice(v);
					secili = v.getName() + " (elle)";
					return;
				}
			}
		} catch (Throwable ignore) {
		}
	}

	/**
	 * Ses seçme puanı: kadın sesi (doğal ses Hale ile aynı olsun diye) en önemli, sonra kalite, sonra
	 * internet sesi. Android sesin cinsiyetini söylemez; motorların ad kalıplarından anlaşılır
	 * (Samsung: ...f00 / ...m00, Google: cfs, efu, ama kadın; mfm, tmc erkek).
	 */
	/** Tanı için: kullanılan telefon sesi. */
	public static volatile String secili = "-";

	private static int puan(android.speech.tts.Voice v) {
		String n = v.getName().toLowerCase(java.util.Locale.ROOT);
		int p = v.getQuality() + (v.isNetworkConnectionRequired() ? 50 : 0);
		boolean kadin = n.matches(".*(f0\\d|female|kadin|-cfs-|-efu-|-ama-|smtf).*");
		boolean erkek = n.matches(".*(m0\\d|\\bmale|erkek|-mfm-|-tmc-|smtm).*") && !n.contains("female");
		if (kadin) p += 1000;
		if (erkek) p -= 1000;
		return p;
	}

	/** Telefondaki Türkçe sesler (ad listesi). Motor hazır değilse boş döner ve hazırlamaya başlar. */
	public static java.util.List<String> sesler(Context c) {
		java.util.List<String> l = new java.util.ArrayList<>();
		if (tts == null) {
			soyle(c, " ");
			return l;
		}
		try {
			for (android.speech.tts.Voice v : tts.getVoices()) {
				if ("tr".equals(v.getLocale().getLanguage()) && !v.getFeatures().contains("notInstalled")) l.add(v.getName());
			}
		} catch (Throwable ignore) {
		}
		java.util.Collections.sort(l);
		return l;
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
