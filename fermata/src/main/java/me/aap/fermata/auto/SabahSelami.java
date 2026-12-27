package me.aap.fermata.auto;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.location.LocationManager;
import android.media.AudioAttributes;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Calendar;
import java.util.Locale;

import me.aap.fermata.media.lib.MediaLib;
import me.aap.fermata.media.service.MediaSessionCallback;
import me.aap.utils.log.Log;

/**
 * Araç Medya: Sabah selamı. Telefon arabaya bağlanınca (Android Auto uygulamayı açınca)
 * saate göre selam verir, havayı ve buzlanma riskini söyler, sonra son dinlenen yayını başlatır.
 */
public final class SabahSelami {
	private static final String PREFS = "sabah_selami";
	private static final long ARALIK = 2L * 60 * 60 * 1000; // aynı bağlantıda tekrar konuşmasın
	private static final Handler ANA = new Handler(Looper.getMainLooper());
	private static boolean konusuyor;
	private static TextToSpeech tts;

	private SabahSelami() {
	}

	public static SharedPreferences prefs(Context ctx) {
		return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
	}

	public static boolean acik(Context ctx) {
		return prefs(ctx).getBoolean("acik", true);
	}

	public static boolean kaldigiYer(Context ctx) {
		return prefs(ctx).getBoolean("kaldigi", true);
	}

	/** Arabaya bağlanınca çağrılır. zorla=true: Ayarlar'daki "Dene" düğmesi (süre sınırı yok). */
	public static void tetikle(Context c, MediaSessionCallback cb, MediaLib lib, boolean zorla) {
		Context ctx = c.getApplicationContext();
		SharedPreferences p = prefs(ctx);
		if (!zorla) {
			// Android Auto'nun otomatik çalması her bağlantıda animasyon bitene kadar beklesin
			if ((bekleyen == null) && !konusuyor) {
				bekleyen = () -> bitir(cb, false);
				enErken = System.currentTimeMillis() + 2500;
				ANA.postDelayed(SabahSelami::bekleyeniCalistir,
						(System.currentTimeMillis() - acilisZamani < 60000) ? 2500 : 25000);
				konusuyor = true;
			}
			android.util.Log.w("AracTani", "araba baglandi");
			Asistan.baglantiZamani = System.currentTimeMillis();
			KanalBulucu.isit(lib);
			if (!acik(ctx) && !kaldigiYer(ctx)) return;
			long simdi = System.currentTimeMillis();
			if (simdi - p.getLong("son", 0) < ARALIK) return;
			p.edit().putLong("son", simdi).apply();
			konusuyor = false;
		}
		if (konusuyor) return;
		konusuyor = true;
		if (zorla) {
			ANA.postDelayed(() -> hazirla(ctx, cb, lib, true), 300);
			return;
		}
		// Selam ve kaldığı yerden çalma, araba ekranındaki açılış animasyonu bitince başlar.
		// Uygulama ekranda açılmazsa 25 sn sonra yine de başlar.
		bekleyen = () -> hazirla(ctx, cb, lib, false);
		enErken = System.currentTimeMillis() + 2500;
		if (System.currentTimeMillis() - acilisZamani < 60000) {
			// Animasyon zaten bitmiş (sayfa önce açıldı)
			ANA.postDelayed(SabahSelami::bekleyeniCalistir, 2500);
		} else {
			ANA.postDelayed(SabahSelami::bekleyeniCalistir, 25000);
		}
	}

	private static Runnable bekleyen;
	private static long enErken;
	private static volatile long acilisZamani;

	/** Açılış animasyonu bitti (sayfadan çağrılır). */
	public static void acilisBitti() {
		acilisZamani = System.currentTimeMillis();
		ANA.post(() -> {
			if (bekleyen == null) return;
			long kalan = enErken - System.currentTimeMillis();
			if (kalan > 0) ANA.postDelayed(SabahSelami::bekleyeniCalistir, kalan);
			else bekleyeniCalistir();
		});
	}

	private static boolean ertelendi;

	/** Android Auto'nun otomatik "çal" isteği: animasyon bekleniyorsa ertele (sonra çalınır). */
	public static boolean ertele() {
		if (bekleyen == null) return false;
		ertelendi = true;
		return true;
	}

	private static void bekleyeniCalistir() {
		android.util.Log.w("AracTani", "bekleyen calisiyor, ertelendi=" + ertelendi);
		Runnable r = bekleyen;
		bekleyen = null;
		if (r != null) r.run();
	}

	private static void hazirla(Context ctx, MediaSessionCallback cb, MediaLib lib, boolean zorla) {
		boolean caliyor = cb.isPlaying();
		lib.getLastPlayedItem().main().onCompletion((son, err) -> {
			String sonAd = ((son != null) && !caliyor) ? temiz(son.getName()) : null;
			Location konum = konum(ctx);
			new Thread(() -> {
				// Son çalan YouTube videosuysa adresini şimdiden çöz (kaldığı yerden başlarken hazır olsun)
				if ((son != null) && YtKaynak.ytMi(son)) {
					try {
						String id = YtKaynak.sahteId(son.getResource().getRid().toAndroidUri());
						if (id != null) YtKaynak.cozumle(id);
					} catch (Throwable ignore) {
					}
				}
				String hava = (konum == null) ? null : hava(konum.getLatitude(), konum.getLongitude());
				String ev = evOneri(ctx, konum);
				if (ev != null) hava = ((hava == null) ? "" : hava + " ") + ev;
				try {
					String il = (konum == null) ? null : KgmYol.konumIli(ctx, konum.getLatitude(), konum.getLongitude());
					if (il == null) il = "Bolu";
					JSONObject k = KgmYol.il(il);
					if (k.optBoolean("tamam") && (k.optJSONArray("kapali") != null) && (k.getJSONArray("kapali").length() > 0)) {
						hava = ((hava == null) ? "" : hava + " ") + il + " ilinde trafiğe kapalı yol var, Yol Kalkanı ekranına bak.";
					}
				} catch (Exception ignore) {
				}
				final String havaSon = hava;
				ANA.post(() -> konus(ctx, cb, cumle(ctx, havaSon, sonAd, zorla), !caliyor && (son != null), zorla));
			}, "SabahSelami").start();
		});
	}

	/** Akşamüstü evden uzaktaysan eve dönüş hatırlatması. */
	private static String evOneri(Context ctx, Location k) {
		if (k == null) return null;
		SharedPreferences sp = ctx.getSharedPreferences("arac_surus", Context.MODE_PRIVATE);
		if (!sp.contains("evLat")) return null;
		int s = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
		if ((s < 16) || (s >= 22)) return null;
		float[] d = new float[1];
		Location.distanceBetween(k.getLatitude(), k.getLongitude(), sp.getFloat("evLat", 0), sp.getFloat("evLon", 0), d);
		if (d[0] < 2000) return null;
		int km = Math.round(d[0] / 1000f);
		return "Ev " + km + " kilometre uzakta. Rota için eve götür demen yeter.";
	}

	private static String temiz(String ad) {
		if (ad == null) return null;
		return ad.replaceAll("^\\s*\\d+\\s*[.)-]\\s*", "").replaceAll("(?i)^(HD|FHD|UHD|4K|SD|TR)\\s*[:|]\\s*", "").trim();
	}

	private static String cumle(Context ctx, String hava, String sonAd, boolean zorla) {
		StringBuilder sb = new StringBuilder();
		if (acik(ctx) || zorla) {
			int s = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
			if (s >= 5 && s < 11) sb.append("Günaydın! ");
			else if (s >= 11 && s < 17) sb.append("İyi günler! ");
			else if (s >= 17 && s < 22) sb.append("İyi akşamlar! ");
			else sb.append("İyi geceler! ");
			if (hava != null) sb.append(hava).append(' ');
		}
		if ((sonAd != null) && !sonAd.isEmpty() && kaldigiYer(ctx)) sb.append(sonAd).append(" açılıyor.");
		else if (sb.length() > 0) sb.append("İyi yolculuklar.");
		return sb.toString().trim();
	}

	@SuppressLint("MissingPermission")
	private static Location konum(Context ctx) {
		try {
			LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
			Location en = null;
			for (String p : lm.getProviders(true)) {
				Location l = lm.getLastKnownLocation(p);
				if ((l != null) && ((en == null) || (l.getTime() > en.getTime()))) en = l;
			}
			return en;
		} catch (Exception ex) {
			return null;
		}
	}

	/** Open-Meteo'dan anlık hava; buzlanma ve tuz uyarısıyla birlikte konuşma cümlesi. */
	private static String hava(double lat, double lon) {
		try {
			URL u = new URL(String.format(Locale.US,
					"https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,precipitation,weather_code,relative_humidity_2m&timezone=auto",
					lat, lon));
			HttpURLConnection c = (HttpURLConnection) u.openConnection();
			c.setConnectTimeout(5000);
			c.setReadTimeout(5000);
			try (InputStream in = c.getInputStream()) {
				ByteArrayOutputStream b = new ByteArrayOutputStream();
				byte[] buf = new byte[4096];
				for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
				JSONObject cur = new JSONObject(b.toString("UTF-8")).getJSONObject("current");
				int t = (int) Math.round(cur.getDouble("temperature_2m"));
				int kod = cur.optInt("weather_code", 0);
				double yagis = cur.optDouble("precipitation", 0);
				int nem = cur.optInt("relative_humidity_2m", 0);
				StringBuilder sb = new StringBuilder("Hava ");
				sb.append(t < 0 ? "eksi " + (-t) : String.valueOf(t)).append(" derece");
				String d = durum(kod);
				if (d != null) sb.append(", ").append(d);
				sb.append('.');
				boolean islak = (yagis > 0) || ((kod >= 45) && (kod != 0)) || (nem >= 90);
				if ((t <= 1) && islak) sb.append(" Dikkat, yollarda buzlanma olabilir.");
				else if (t <= 1) sb.append(" Gölgeli yerlerde buzlanmaya dikkat.");
				if (t <= -9) sb.append(" Bu soğukta yollara atılan tuz da işe yaramaz, yavaş git.");
				return sb.toString();
			}
		} catch (Exception ex) {
			Log.d("Hava alinamadi: ", ex);
			return null;
		}
	}

	private static String durum(int k) {
		if (k == 0) return "açık";
		if (k <= 2) return "parçalı bulutlu";
		if (k == 3) return "kapalı";
		if (k == 45 || k == 48) return "sisli";
		if (k >= 51 && k <= 57) return "çisentili";
		if ((k >= 61 && k <= 67) || (k >= 80 && k <= 82)) return "yağmurlu";
		if ((k >= 71 && k <= 77) || k == 85 || k == 86) return "karlı";
		if (k >= 95) return "fırtınalı";
		return null;
	}

	private static void konus(Context ctx, MediaSessionCallback cb, String metin, boolean devam, boolean zorla) {
		boolean baslat = devam && kaldigiYer(ctx);
		if (metin.isEmpty() || (!acik(ctx) && !zorla)) {
			bitir(cb, baslat);
			return;
		}
		if (tts != null) tts.shutdown();
		tts = new TextToSpeech(ctx, st -> {
			if ((st != TextToSpeech.SUCCESS) || (tts == null)) {
				bitir(cb, baslat);
				return;
			}
			int dil = tts.setLanguage(new Locale("tr", "TR"));
			if ((dil == TextToSpeech.LANG_MISSING_DATA) || (dil == TextToSpeech.LANG_NOT_SUPPORTED)) {
				Log.w("Turkce ses yok");
				bitir(cb, baslat);
				return;
			}
			tts.setAudioAttributes(new AudioAttributes.Builder()
					.setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
					.setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
			tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
				@Override
				public void onStart(String id) {
				}

				@Override
				public void onDone(String id) {
					ANA.post(() -> bitir(cb, baslat));
				}

				@Override
				public void onError(String id) {
					ANA.post(() -> bitir(cb, baslat));
				}
			});
			tts.speak(metin, TextToSpeech.QUEUE_FLUSH, new Bundle(), "selam");
		});
		// Ses motoru hiç cevap vermezse yayını yine de başlat
		ANA.postDelayed(() -> {
			if (konusuyor) bitir(cb, baslat);
		}, 30000);
	}

	private static void bitir(MediaSessionCallback cb, boolean baslat) {
		if (!konusuyor) return;
		konusuyor = false;
		if (tts != null) {
			TextToSpeech t = tts;
			tts = null;
			ANA.postDelayed(t::shutdown, 500);
		}
		boolean e = ertelendi;
		ertelendi = false;
		if ((baslat || e) && !cb.isPlaying()) cb.onPlay();
	}
}
