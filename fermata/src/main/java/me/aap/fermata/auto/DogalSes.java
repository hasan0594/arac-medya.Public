package me.aap.fermata.auto;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Araç Medya: asistanın sık söylediği cümleler için önceden seslendirilmiş doğal Türkçe ses.
 * Cümle → ses dosyası adresi listesi assets/dogal_ses.json içinde. Dosyalar ilk kullanımda (arabaya
 * bağlanınca) bir kez indirilip telefonda saklanır; listede olmayan ya da henüz inmemiş cümleler
 * telefonun sesiyle okunur.
 */
public final class DogalSes {
	private static final Handler ANA = new Handler(Looper.getMainLooper());
	private static Map<String, String> liste;
	private static volatile boolean indiriliyor;
	private static MediaPlayer calan;
	private static AudioFocusRequest odak;

	private DogalSes() {
	}

	public static boolean acik(Context c) {
		return Asistan.prefs(c).getBoolean("dogal", true);
	}

	private static synchronized Map<String, String> liste(Context c) {
		if (liste != null) return liste;
		Map<String, String> m = new HashMap<>();
		try (InputStream in = c.getAssets().open("dogal_ses.json")) {
			java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
			kopyala(in, b);
			JSONObject o = new JSONObject(b.toString("UTF-8"));
			for (Iterator<String> it = o.keys(); it.hasNext(); ) {
				String k = it.next();
				m.put(anahtar(k), o.getString(k));
			}
		} catch (Throwable ignore) {
		}
		liste = m;
		return m;
	}

	private static void kopyala(InputStream in, java.io.OutputStream out) throws java.io.IOException {
		byte[] buf = new byte[16384];
		for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
	}

	private static String anahtar(String metin) {
		return metin.trim().toLowerCase(new java.util.Locale("tr", "TR")).replaceAll("[^\\p{L}\\p{N} ]", "").replaceAll("\\s+", " ");
	}

	private static File dosya(Context c, String url) {
		File d = new File(c.getFilesDir(), "dogal_ses");
		return new File(d, Integer.toHexString(url.hashCode()) + ".mp3");
	}

	/** Kaç cümlenin sesi hazır (ayarlar için). */
	public static String durum(Context c) {
		Map<String, String> m = liste(c);
		int n = 0;
		for (String u : m.values()) if (dosya(c, u).length() > 0) n++;
		return n + "/" + m.size();
	}

	/** Eksik ses dosyalarını arka planda indirir. */
	public static void hazirla(Context c) {
		if (!acik(c) || indiriliyor) return;
		Context a = c.getApplicationContext();
		Map<String, String> m = liste(a);
		if (m.isEmpty()) return;
		indiriliyor = true;
		new Thread(() -> {
			int ok = 0;
			try {
				for (String u : m.values()) {
					File f = dosya(a, u);
					if (f.length() > 0) continue;
					try {
						f.getParentFile().mkdirs();
						HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
						h.setConnectTimeout(10000);
						h.setReadTimeout(20000);
						File g = new File(f.getPath() + ".tmp");
						try (InputStream in = h.getInputStream(); FileOutputStream out = new FileOutputStream(g)) {
							kopyala(in, out);
						}
						if ((h.getResponseCode() == 200) && (g.length() > 0) && g.renameTo(f)) ok++;
						else g.delete();
					} catch (Throwable e) {
						android.util.Log.w("AracTani", "dogal ses inmedi: " + e);
					}
				}
				// Artık listede olmayan eski ses dosyalarını sil (ses seviyesi düzeltilince adresler değişti)
				java.util.Set<String> gecerli = new java.util.HashSet<>();
				for (String u : m.values()) gecerli.add(dosya(a, u).getName());
				File[] hepsi = new File(a.getFilesDir(), "dogal_ses").listFiles();
				if (hepsi != null) for (File x : hepsi) if (!gecerli.contains(x.getName())) x.delete();
			} finally {
				indiriliyor = false;
				android.util.Log.w("AracTani", "dogal ses indirildi: " + ok + " yeni, toplam " + durum(a));
			}
		}, "AracDogalSes").start();
	}

	/**
	 * Cümlenin doğal sesi hazırsa çalar ve true döner; değilse false (telefon sesi kullanılır).
	 * Birden çok cümle ("Bunu bulamadım. Başka bir isim söyler misin?") her biri kayıtlıysa art arda çalınır.
	 */
	public static boolean cal(Context c, String metin) {
		if (!acik(c)) return false;
		Map<String, String> m = liste(c);
		java.util.List<File> sira = new java.util.ArrayList<>();
		String u = m.get(anahtar(metin));
		if (u != null) sira.add(dosya(c, u));
		else {
			for (String par : metin.trim().split("(?<=[.!?])\\s+")) {
				if (anahtar(par).isEmpty()) continue;
				String pu = m.get(anahtar(par));
				if (pu == null) return false;
				sira.add(dosya(c, pu));
			}
			if (sira.isEmpty()) return false;
		}
		for (File f : sira) {
			if (f.length() <= 0) {
				hazirla(c);
				return false;
			}
		}
		Context a = c.getApplicationContext();
		ANA.post(() -> {
			durdur(a);
			AudioAttributes aa = new AudioAttributes.Builder()
					.setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
					.setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
			AudioManager am = a.getSystemService(AudioManager.class);
			if (am != null) {
				odak = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(aa).build();
				am.requestAudioFocus(odak);
			}
			calSira(a, aa, sira, 0);
		});
		return true;
	}

	private static void calSira(Context a, AudioAttributes aa, java.util.List<File> sira, int i) {
		if (i >= sira.size()) {
			durdur(a);
			Konusucu.bitti();
			return;
		}
		try {
			MediaPlayer eski = calan;
			calan = null;
			if (eski != null) eski.release();
			MediaPlayer mp = new MediaPlayer();
			mp.setAudioAttributes(aa);
			mp.setDataSource(sira.get(i).getPath());
			mp.setOnCompletionListener(p -> {
				if (calan == p) calSira(a, aa, sira, i + 1);
			});
			mp.setOnErrorListener((p, w, e) -> {
				durdur(a);
				Konusucu.bitti();
				return true;
			});
			mp.prepare();
			mp.start();
			calan = mp;
		} catch (Throwable e) {
			durdur(a);
			Konusucu.bitti();
			android.util.Log.w("AracTani", "dogal ses calinamadi: " + e);
		}
	}

	private static void durdur(Context a) {
		MediaPlayer mp = calan;
		calan = null;
		if (mp != null) {
			try {
				mp.release();
			} catch (Throwable ignore) {
			}
		}
		if (odak != null) {
			AudioManager am = a.getSystemService(AudioManager.class);
			if (am != null) am.abandonAudioFocusRequest(odak);
			odak = null;
		}
	}
}
