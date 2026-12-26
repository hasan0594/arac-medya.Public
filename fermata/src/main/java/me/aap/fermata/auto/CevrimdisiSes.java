package me.aap.fermata.auto;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.RecognitionListener;
import org.vosk.android.SpeechService;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import me.aap.utils.log.Log;

/**
 * Araç Medya: internetsiz Türkçe ses tanıma (Vosk, Apache 2.0).
 * Model (~35 MB) bir kez indirilir, sonra internet olmadan çalışır.
 */
public final class CevrimdisiSes {
	private static final String MODEL_ADRES = "https://alphacephei.com/vosk/models/vosk-model-small-tr-0.3.zip";
	private static final Handler ANA = new Handler(Looper.getMainLooper());
	private static volatile String durum = "";
	private static Model model;
	private static SpeechService dinleyici;

	private CevrimdisiSes() {
	}

	private static File klasor(Context c) {
		return new File(c.getFilesDir(), "vosk-tr");
	}

	public static boolean hazir(Context c) {
		return new File(klasor(c), ".tamam").isFile();
	}

	private static SharedPreferences prefs(Context c) {
		return c.getSharedPreferences("arac_ses", Context.MODE_PRIVATE);
	}

	/** Mikrofon düğmesi internetsiz tanımayı kullansın mı (model hazırsa)? */
	public static boolean kullan(Context c) {
		return hazir(c) && prefs(c).getBoolean("acik", true);
	}

	public static void ayarla(Context c, boolean acik) {
		prefs(c).edit().putBoolean("acik", acik).apply();
	}

	/** "yok", "hazir", "indiriliyor 45", "aciliyor", "hata: …" */
	public static String durum(Context c) {
		if (!durum.isEmpty()) return durum;
		return hazir(c) ? "hazir" : "yok";
	}

	public static synchronized void indir(Context ctx) {
		if (durum.startsWith("indiriliyor") || durum.equals("aciliyor") || hazir(ctx)) return;
		Context c = ctx.getApplicationContext();
		durum = "indiriliyor 0";
		new Thread(() -> {
			File zip = new File(c.getCacheDir(), "vosk-tr.zip");
			File hedef = klasor(c);
			try {
				HttpURLConnection h = (HttpURLConnection) new URL(MODEL_ADRES).openConnection();
				h.setConnectTimeout(20000);
				h.setReadTimeout(30000);
				h.setInstanceFollowRedirects(true);
				if (h.getResponseCode() != 200) throw new Exception("sunucu " + h.getResponseCode());
				long toplam = h.getContentLengthLong(), inen = 0;
				try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(zip)) {
					byte[] b = new byte[1 << 16];
					for (int n; (n = in.read(b)) > 0; ) {
						out.write(b, 0, n);
						inen += n;
						if (toplam > 0) durum = "indiriliyor " + (inen * 100 / toplam);
					}
				}
				if ((toplam > 0) && (inen != toplam)) throw new Exception("indirme yarım kaldı");
				durum = "aciliyor";
				sil(hedef);
				//noinspection ResultOfMethodCallIgnored
				hedef.mkdirs();
				String kokKanon = hedef.getCanonicalPath() + File.separator;
				try (ZipInputStream z = new ZipInputStream(new java.io.FileInputStream(zip))) {
					for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
						String ad = e.getName();
						int i = ad.indexOf('/');
						if (i < 0) continue;
						ad = ad.substring(i + 1); // üstteki "vosk-model-small-tr-0.3/" klasörünü at
						if (ad.isEmpty()) continue;
						File f = new File(hedef, ad);
						if (!f.getCanonicalPath().startsWith(kokKanon)) continue; // güvenlik
						if (e.isDirectory()) {
							//noinspection ResultOfMethodCallIgnored
							f.mkdirs();
							continue;
						}
						//noinspection ResultOfMethodCallIgnored
						f.getParentFile().mkdirs();
						try (OutputStream out = new FileOutputStream(f)) {
							byte[] b = new byte[1 << 16];
							for (int n; (n = z.read(b)) > 0; ) out.write(b, 0, n);
						}
					}
				}
				//noinspection ResultOfMethodCallIgnored
				new File(hedef, ".tamam").createNewFile();
				durum = "";
				Log.i("Internetsiz ses modeli hazir");
			} catch (Throwable err) {
				Log.e(err, "Ses modeli indirilemedi");
				durum = "hata: " + ((err.getMessage() == null) ? "indirilemedi" : err.getMessage());
				sil(hedef);
			} finally {
				//noinspection ResultOfMethodCallIgnored
				zip.delete();
			}
		}, "AracSesModeli").start();
	}

	public static void kaldir(Context c) {
		durdur();
		synchronized (CevrimdisiSes.class) {
			if (model != null) model.close();
			model = null;
		}
		sil(klasor(c));
		durum = "";
	}

	private static void sil(File f) {
		File[] l = f.listFiles();
		if (l != null) for (File x : l) sil(x);
		//noinspection ResultOfMethodCallIgnored
		f.delete();
	}

	/** Yüklü modeli verir (yoksa açar). Arka planda çağrılmalı. */
	static Model model(Context c) throws java.io.IOException {
		synchronized (CevrimdisiSes.class) {
			if (model == null) model = new Model(klasor(c).getAbsolutePath());
			return model;
		}
	}

	public interface Dinleyici {
		/** Konuşurken anlık metin. */
		void kismi(String metin);

		/** Bitti: metin boşsa bir şey anlaşılmadı; hata null değilse sorun var. */
		void bitti(String metin, String hata);
	}

	/** Dinlemeyi başlatır (en fazla 8 sn). Ana iş parçacığından çağrılmalı. */
	public static void dinle(Context ctx, Dinleyici d) {
		Context c = ctx.getApplicationContext();
		if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
			d.bitti("", "Mikrofon izni yok. Telefonda Araç Medya'yı açıp mikrofona izin ver.");
			return;
		}
		durdur();
		Asistan.uyandirmaDurdur(); // mikrofon tek: asistanın uyanma dinlemesi bekler
		new Thread(() -> {
			kapanmayiBekle();
			try {
				Model m;
				synchronized (CevrimdisiSes.class) {
					if (model == null) model = new Model(klasor(c).getAbsolutePath());
					m = model;
				}
				Recognizer r = new Recognizer(m, 16000f);
				ANA.post(() -> {
					try {
						SpeechService s = new SpeechService(r, 16000f);
						dinleyici = s;
						s.startListening(new RecognitionListener() {
							boolean bitti;

							private void son(String metin, String hata) {
								if (bitti) return;
								bitti = true;
								durdur();
								d.bitti((metin == null) ? "" : metin.trim(), hata);
								Asistan.dinlemeyeDon(2500);
							}

							@Override
							public void onPartialResult(String json) {
								String p = alan(json, "partial");
								if (!p.isEmpty()) d.kismi(p);
							}

							@Override
							public void onResult(String json) {
								String t = alan(json, "text");
								if (!t.isEmpty()) son(t, null);
							}

							@Override
							public void onFinalResult(String json) {
								son(alan(json, "text"), null);
							}

							@Override
							public void onError(Exception e) {
								son("", "Mikrofon açılamadı");
							}

							@Override
							public void onTimeout() {
								son("", null);
							}
						}, 8000);
					} catch (Throwable err) {
						Log.e(err);
						d.bitti("", "Ses tanıma başlatılamadı");
					}
				});
			} catch (Throwable err) {
				Log.e(err, "Ses modeli yuklenemedi");
				ANA.post(() -> d.bitti("", "Ses modeli açılamadı, Ayarlar'dan yeniden indir"));
			}
		}, "AracSesDinle").start();
	}

	public static void durdur() {
		SpeechService s = dinleyici;
		dinleyici = null;
		kapat(s);
	}

	/*
	 * Mikrofonu kapatmak (SpeechService.stop) tanıma iş parçacığının bitmesini bekler; ana iş parçacığında
	 * yapılınca uygulama donuyordu ("Araç Medya yanıt vermiyor"). Kapatma sırayla arka planda yapılır,
	 * yeni dinleme başlamadan önce bitmesi beklenir.
	 */
	private static final java.util.concurrent.ExecutorService KAPATICI = java.util.concurrent.Executors.newSingleThreadExecutor();

	static void kapat(SpeechService s) {
		if (s == null) return;
		KAPATICI.execute(() -> {
			try {
				s.cancel();
			} catch (Throwable ignore) {
			}
			try {
				s.shutdown();
			} catch (Throwable ignore) {
			}
		});
	}

	/** Bekleyen kapatmalar bitene kadar bekler (en fazla 3 sn). Ana iş parçacığında çağırmayın. */
	static void kapanmayiBekle() {
		try {
			KAPATICI.submit(() -> {
			}).get(3, java.util.concurrent.TimeUnit.SECONDS);
		} catch (Throwable ignore) {
		}
	}

	private static String alan(String json, String ad) {
		try {
			return new JSONObject(json).optString(ad, "").trim();
		} catch (Exception e) {
			return "";
		}
	}
}
