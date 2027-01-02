package me.aap.fermata.auto;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.RecognitionListener;
import org.vosk.android.SpeechService;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Calendar;
import java.util.Locale;

import me.aap.utils.log.Log;

/**
 * Araç Medya sesli asistanı.
 * - Arabaya bağlıyken adını ("Asistan", "Hey Mehmet") duyunca uyanır: internetsiz Vosk modeliyle, telefonda.
 * - "Efendim?" der, komutu dinler; bilinen komutları (radyo aç, eve git, YouTube'da …) uygulama yapar.
 * - Bilmediği soruları isteğe bağlı Gemini anahtarıyla yapay zekâya sorar ve kısa cevabı sesli okur.
 * - "Bunu hatırla …" dediklerini yalnızca telefonda saklar.
 */
public final class Asistan {
	private static final Handler ANA = new Handler(Looper.getMainLooper());
	private static final Locale TR = new Locale("tr", "TR");
	private static volatile SpeechService uyandirma;
	private static volatile boolean calisiyor, mesgul;
	private static Context app;
	private static int hataSay;

	/** Uygulamanın bilinen komutu işleyen kısmı (MainActivityDelegate.sesliKomutIsle). true: anlaşıldı. */
	public static volatile java.util.function.Predicate<String> komutIsleyici;
	/** Ekrandaki konuşma görseli: (durum, metin). durum: karsila, dinliyor, kismi, dusunuyor, konusuyor, kapat */
	public static volatile java.util.function.BiConsumer<String, String> gorselDinleyici;
	/** Mikrofon ses seviyesi 0..1 (konuşma görseli için). */
	public static volatile java.util.function.DoubleConsumer seviyeDinleyici;

	static void gorsel(String durum, String metin) {
		java.util.function.BiConsumer<String, String> g = gorselDinleyici;
		if (g == null) return;
		ANA.post(() -> {
			try {
				g.accept(durum, (metin == null) ? "" : metin);
			} catch (Throwable ignore) {
			}
		});
	}

	static void seviye(float rmsdB) {
		java.util.function.DoubleConsumer d = seviyeDinleyici;
		if (d != null) d.accept(Math.max(0, Math.min(1, (rmsdB + 2) / 12.0)));
	}
	/** komutIsleyici araba ekranından mı geldi (telefon ekranı onu ezmesin). */
	public static volatile boolean arabaIsleyici;

	private Asistan() {
	}

	public static SharedPreferences prefs(Context c) {
		return c.getSharedPreferences("arac_asistan", Context.MODE_PRIVATE);
	}

	public static boolean acik(Context c) {
		return prefs(c).getBoolean("acik", false);
	}

	/** Adıyla (sürekli dinleyerek) uyanma açık mı? Kapalıyken 🎤 düğmesi ve direksiyon tuşuyla çağrılır. */
	public static boolean kelimeAcik(Context c) {
		return prefs(c).getBoolean("kelime", false);
	}

	/** Direksiyon tuşu: "kapali", "cift" (Sonraki'ye iki kez), "sonraki", "onceki". */
	public static String tusModu(Context c) {
		return prefs(c).getString("tus", "cift");
	}

	private static Runnable bekleyenTus;
	private static long bekleyenTusZaman;

	/**
	 * Direksiyon/medya tuşu basıldı (ileri: Sonraki, değilse Önceki). Asistan bu tuşa atanmışsa uyandırır ve
	 * true döner. "cift" modunda ilk basış 0,65 sn bekletilir: ikinci basış gelirse asistan, gelmezse normal
	 * işlem (normal) çalışır. Ana iş parçacığında çağrılır.
	 */
	/** Ekrandaki önceki/sonraki düğmesi (direksiyon tuşu değil): asistana atanmaz. */
	public static volatile boolean ekranTusu;

	/* ---------- Direksiyon tuşu tanıtma ---------- */
	private static volatile long tanitBitis;
	/** Tanıtmadan sonra öğrenilen tuş için kısa süre (aynı basışın devamı) tuş yutulur. */
	private static volatile long tanitYut;
	/** Araca bağlanma anı: Android Auto'nun kendi "oynat" isteği asistanı çağırmasın. */
	public static volatile long baglantiZamani;

	/** Ayarlardaki "Tuşu tanıt": sonraki 15 sn içinde basılan ilk direksiyon tuşu asistana atanır. */
	public static void tanitBasla(Context c) {
		app = c.getApplicationContext();
		tanitBitis = android.os.SystemClock.uptimeMillis() + 15000;
		android.util.Log.w("AracTani", "asistan: tus tanitma basladi");
	}

	public static boolean tanitiliyor() {
		return android.os.SystemClock.uptimeMillis() < tanitBitis;
	}

	/** Tuşun kalıcı adı: medya tuşları komut adıyla (iki yoldan da aynı gelir), diğerleri "tus:KOD". */
	public static String kimlik(android.view.KeyEvent e) {
		return switch (e.getKeyCode()) {
			case android.view.KeyEvent.KEYCODE_MEDIA_NEXT -> "Sonraki";
			case android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "Önceki";
			case android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, android.view.KeyEvent.KEYCODE_HEADSETHOOK,
					 android.view.KeyEvent.KEYCODE_MEDIA_PLAY, android.view.KeyEvent.KEYCODE_MEDIA_PAUSE -> "Oynat/Duraklat";
			case android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> "İleri sar";
			case android.view.KeyEvent.KEYCODE_MEDIA_REWIND -> "Geri sar";
			default -> "tus:" + e.getKeyCode();
		};
	}

	/** Kullanıcıya gösterilecek tuş adı. */
	public static String tusAdi(String k) {
		if ((k == null) || k.isEmpty()) return "";
		if (!k.startsWith("tus:")) return k;
		try {
			return android.view.KeyEvent.keyCodeToString(Integer.parseInt(k.substring(4))).replace("KEYCODE_", "");
		} catch (Exception e) {
			return k;
		}
	}

	/** {hedef tuş, "tek" | "cift"} ya da null (kapalı). */
	private static String[] atama(Context c) {
		SharedPreferences p = prefs(c);
		return switch (tusModu(c)) {
			case "cift" -> new String[]{"Sonraki", "cift"};
			case "sonraki" -> new String[]{"Sonraki", "tek"};
			case "onceki" -> new String[]{"Önceki", "tek"};
			case "ozel" -> {
				String k = p.getString("tusKimlik", "");
				yield k.isEmpty() ? null : new String[]{k, p.getString("tusSayi", "cift")};
			}
			default -> null;
		};
	}

	/**
	 * Direksiyon/medya tuşu (kimlik: "Sonraki", "Önceki", "Oynat/Duraklat", "İleri sar", "Geri sar" ya da
	 * "tus:KOD"). Tanıtma sürüyorsa tuşu kaydeder; asistan bu tuşa atanmışsa uyandırır ve true döner.
	 * "cift"te ilk basış 0,65 sn bekletilir: ikinci basış gelirse asistan, gelmezse normal işlem çalışır.
	 * Bir şey çalmıyorken de çalışır. Ana iş parçacığında çağrılır.
	 */
	public static boolean tus(Context c, String kimlik, Runnable normal) {
		if (ekranTusu || (kimlik == null)) return false;
		long simdi = android.os.SystemClock.uptimeMillis();
		String[] at0 = atama(c);
		olay("tuş " + kimlik + (tanitiliyor() ? " (tanıtma)" : "") + " atama=" + ((at0 == null) ? "-" : at0[0] + "/" + at0[1]) + " arabada=" + calisiyor);
		android.util.Log.w("AracTani", "tus geldi: " + kimlik + " atama=" + ((at0 == null) ? "-" : at0[0] + "/" + at0[1])
				+ " acik=" + acik(c) + " arabada=" + calisiyor);
		if (tanitiliyor()) {
			tanitBitis = 0;
			tanitYut = simdi + 1200;
			SharedPreferences p = prefs(c);
			String sayi = p.getString("tusSayi", "");
			if (sayi.isEmpty()) sayi = "cift";
			p.edit().putString("tus", "ozel").putString("tusKimlik", kimlik).putString("tusSayi", sayi).apply();
			android.util.Log.w("AracTani", "asistan: tus tanitildi " + kimlik);
			Konusucu.soyle(c, "Not ettim."); // kayıtlı doğal ses
			return true;
		}
		if (simdi < tanitYut) return true;
		if (!acik(c) || !calisiyor) return false;
		String[] a = atama(c);
		if ((a == null) || !a[0].equals(kimlik)) return false;
		if ("tek".equals(a[1])) {
			android.util.Log.w("AracTani", "asistan: direksiyon tusu " + kimlik);
			olay("→ asistan açıldı");
			uyandir(c);
			return true;
		}
		if ((bekleyenTus != null) && (simdi - bekleyenTusZaman < 700)) {
			ANA.removeCallbacks(bekleyenTus);
			bekleyenTus = null;
			android.util.Log.w("AracTani", "asistan: direksiyon cift basis " + kimlik);
			olay("→ çift basış: asistan açıldı");
			uyandir(c);
			return true;
		}
		Runnable r = new Runnable() {
			@Override
			public void run() {
				if (bekleyenTus == this) bekleyenTus = null;
				if (normal != null) normal.run();
			}
		};
		bekleyenTus = r;
		bekleyenTusZaman = simdi;
		ANA.postDelayed(r, 650);
		return true;
	}

	/** Tanı raporu için son tuşlar ve yapay zekâ denemeleri. */
	private static final java.util.ArrayDeque<String> SON_OLAYLAR = new java.util.ArrayDeque<>();

	public static void olay(String s) {
		synchronized (SON_OLAYLAR) {
			SON_OLAYLAR.addLast(new java.text.SimpleDateFormat("HH:mm:ss", TR).format(new java.util.Date()) + " " + s);
			while (SON_OLAYLAR.size() > 15) SON_OLAYLAR.removeFirst();
		}
	}

	static String olaylar() {
		synchronized (SON_OLAYLAR) {
			return SON_OLAYLAR.isEmpty() ? " -" : "\n  " + String.join("\n  ", SON_OLAYLAR);
		}
	}

	/** Bu tuş asistana atanmış mı (ya da şu an tanıtılıyor mu). */
	public static boolean tusAsistanin(Context c, String kimlik) {
		if (tanitiliyor()) return true;
		if (!acik(c) || !calisiyor) return false;
		String[] a = atama(c);
		return (a != null) && a[0].equals(kimlik);
	}

	public static String ad(Context c) {
		String a = prefs(c).getString("ad", "Asistan").trim();
		return a.isEmpty() ? "Asistan" : a;
	}

	/* ---------------- uyandırma ---------------- */

	/** Araba bağlanınca / ayar açılınca çağrılır. */
	public static synchronized void basla(Context c) {
		app = c.getApplicationContext();
		DogalSes.hazirla(app);
		calisiyor = true;
		hataSay = 0;
		dinlemeyeDon(1500);
	}

	public static synchronized void bitir() {
		calisiyor = false;
		uyandirmaDurdur();
	}

	/** Mikrofon başka işte (elle sesli komut): uyandırmayı bırak. */
	public static void uyandirmaDurdur() {
		SpeechService s = uyandirma;
		uyandirma = null;
		CevrimdisiSes.kapat(s); // arka planda: ana iş parçacığı donmasın
	}

	/** Bir süre sonra yeniden adını dinlemeye başla. */
	private static final Runnable BASLAT = Asistan::uyandirmaBasla;

	public static void dinlemeyeDon(long gecikme) {
		ANA.removeCallbacks(BASLAT);
		ANA.postDelayed(BASLAT, gecikme);
	}

	/**
	 * Mikrofon izni "uygulama kullanılırken" türünde: Araç Medya ekranda değilken başlatılan kayıt
	 * Android tarafından sessize alınır (hiçbir şey duyulmaz). Arabaya bağlanınca uygulama yeniden
	 * başlatılıp ekran açılmadan dinleme başlarsa asistan sağır kalıyordu. Bu yüzden yalnızca uygulama
	 * görünürken dinlenir; arka plana geçerse dinleme durur, ekran gelince yeniden başlar.
	 */
	private static volatile int onem;

	static boolean onde() {
		try {
			android.app.ActivityManager.RunningAppProcessInfo i = new android.app.ActivityManager.RunningAppProcessInfo();
			android.app.ActivityManager.getMyMemoryState(i);
			onem = i.importance;
			return i.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE;
		} catch (Throwable e) {
			return true;
		}
	}

	private static final Runnable BEKCI = new Runnable() {
		@Override
		public void run() {
			if (uyandirma == null) return;
			if (!onde()) {
				neden = "Araç Medya arka planda (ekrana gelince dinler)";
				uyandirmaDurdur();
				dinlemeyeDon(3000);
				return;
			}
			ANA.postDelayed(this, 20000);
		}
	};

	/** Tanı için: asistan neden dinlemiyor, en son ne duydu. */
	private static volatile String neden = "başlamadı", sonDuyulan = "";
	private static volatile long sonDuyulanZaman, baslamaZaman;

	public static String tani(Context c) {
		String d = (uyandirma != null) ? ("dinliyor (" + ((System.currentTimeMillis() - baslamaZaman) / 1000) + " sn)") : neden;
		String sd = sonDuyulan.isEmpty() ? "-" : sonDuyulan + " (" + ((System.currentTimeMillis() - sonDuyulanZaman) / 1000) + " sn önce)";
		StringBuilder g = new StringBuilder();
		synchronized (DUYULANLAR) {
			for (String x : DUYULANLAR) g.append("\n  · ").append(x);
		}
		return "açık=" + acik(c) + " ad=" + ad(c) + " adlaUyanma=" + kelimeAcik(c) + " tuş=" + tusModu(c) + ("ozel".equals(tusModu(c)) ? "(" + tusAdi(prefs(c).getString("tusKimlik", "")) + "," + prefs(c).getString("tusSayi", "cift") + ")" : "") + " doğalSes=" + DogalSes.durum(c) + " anahtar=" + !anahtar(c).isEmpty() + (sonYzHata.isEmpty() ? "" : " yzHata=" + sonYzHata) + "\ntelefon sesi: " + Konusucu.secili + " · Türkçe sesler: " + Konusucu.sesler(c) + " arabada=" + calisiyor + " durum=" + d
				+ " sesModeli=" + CevrimdisiSes.durum(c)
				+ " mikrofonİzni=" + (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
				+ " hata=" + hataSay + " önem=" + onem + "\nson duyulan: " + sd + "\nduyduğu son cümleler:" + (g.length() == 0 ? " -" : g) + "\nson tuşlar ve yapay zekâ:" + olaylar();
	}

	/** Tanı için duyulan son cümleler (saatleriyle). */
	private static final java.util.ArrayDeque<String> DUYULANLAR = new java.util.ArrayDeque<>();

	private static void duyuldu(String t) {
		String z = new java.text.SimpleDateFormat("HH:mm:ss", TR).format(new java.util.Date());
		synchronized (DUYULANLAR) {
			DUYULANLAR.addLast(z + " " + (t.length() > 70 ? t.substring(0, 70) : t));
			while (DUYULANLAR.size() > 10) DUYULANLAR.removeFirst();
		}
	}

	/** Ad, duyulan metinde geçiyor mu? */
	static boolean adVar(String t, String ad) {
		return adSonu(t, ad) >= 0;
	}

	/**
	 * Duyulan metinde adın bittiği kelime sırası (sonrası komut), yoksa -1.
	 * Ses modeli kısa adları farklı yazabiliyor ("Kia" → "kiya", "kiyiya"); bu yüzden kelimeler sesçe
	 * sadeleştirilip karşılaştırılır (araya giren y/h atılır, g→k, tekrarlanan harfler teke iner).
	 * Uzun adlarda bir harf hata ve bölünme ("a sis tan") de kabul edilir.
	 */
	static int adSonu(String t, String ad) {
		if (t.isEmpty() || ad.isEmpty()) return -1;
		String[] aw = ad.split(" "), tw = t.split(" ");
		for (int i = 0; i + aw.length <= tw.length; i++) {
			boolean ok = true;
			for (int j = 0; j < aw.length && ok; j++) ok = kelimeUyar(aw[j], tw[i + j]);
			if (ok) return i + aw.length;
		}
		// bölünmüş ad: "a sis tan" → "asistan"
		String ab = ses(ad.replace(" ", ""));
		if (ab.length() >= 4) {
			for (int i = 0; i < tw.length; i++) {
				StringBuilder b = new StringBuilder();
				for (int j = i; j < Math.min(tw.length, i + 4); j++) {
					b.append(tw[j]);
					if (ses(b.toString()).equals(ab)) return j + 1;
				}
			}
		}
		return -1;
	}

	private static boolean kelimeUyar(String a, String b) {
		if (a.equals(b)) return true;
		String sa = ses(a), sb = ses(b);
		if (sa.equals(sb)) return true;
		if ((sa.length() >= 4) && (uzaklik(sa, sb) <= 1)) return true;
		return false;
	}

	/** Sesçe sadeleştirme: g→k, ünlüler arasındaki/yanındaki y ve h atılır, art arda aynı harf teke iner. */
	static String ses(String w) {
		String x = w.replace('g', 'k');
		StringBuilder b = new StringBuilder();
		String unlu = "aeiou";
		for (int i = 0; i < x.length(); i++) {
			char ch = x.charAt(i);
			if (((ch == 'y') || (ch == 'h')) && (b.length() > 0) && (unlu.indexOf(b.charAt(b.length() - 1)) >= 0)) continue;
			if ((b.length() > 0) && (b.charAt(b.length() - 1) == ch)) continue;
			b.append(ch);
		}
		return b.toString();
	}

	private static int uzaklik(String a, String b) {
		if (Math.abs(a.length() - b.length()) > 1) return 2;
		int[] d = new int[b.length() + 1];
		for (int j = 0; j <= b.length(); j++) d[j] = j;
		for (int i = 1; i <= a.length(); i++) {
			int on = d[0];
			d[0] = i;
			for (int j = 1; j <= b.length(); j++) {
				int t = d[j];
				d[j] = Math.min(Math.min(d[j] + 1, d[j - 1] + 1), on + ((a.charAt(i - 1) == b.charAt(j - 1)) ? 0 : 1));
				on = t;
			}
		}
		return d[b.length()];
	}

	private static void uyandirmaBasla() {
		Context c = app;
		if (c == null) { neden = "uygulama hazır değil"; return; }
		if (!calisiyor) { neden = "arabaya bağlı değil"; return; }
		if (mesgul || (uyandirma != null)) return;
		if (!acik(c)) { neden = "ayarlardan kapalı"; return; }
		if (!kelimeAcik(c)) { neden = "bas-konuş (🎤 ya da direksiyon tuşuyla çağrılır)"; return; }
		if (!CevrimdisiSes.hazir(c)) {
			neden = "ses modeli yok (indiriliyor)";
			CevrimdisiSes.indir(c);
			dinlemeyeDon(15000);
			return;
		}
		if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { neden = "mikrofon izni yok"; return; }
		if (!onde()) {
			neden = "Araç Medya arka planda (ekrana gelince dinler)";
			dinlemeyeDon(3000);
			return;
		}
		new Thread(() -> {
			CevrimdisiSes.kapanmayiBekle();
			try {
				Model m = CevrimdisiSes.model(c);
				Recognizer r = new Recognizer(m, 16000f);
				ANA.post(() -> {
					if (!calisiyor || mesgul || (uyandirma != null)) {
						r.close();
						return;
					}
					try {
						SpeechService s = new SpeechService(r, 16000f);
						uyandirma = s;
						baslamaZaman = System.currentTimeMillis();
						ANA.removeCallbacks(BEKCI);
						ANA.postDelayed(BEKCI, 20000);
						String ad = sade(ad(c));
						s.startListening(new RecognitionListener() {
							boolean oldu;

							private void kontrol(String json, String alan) {
								if (oldu) return;
								String t = sade(alanAl(json, alan));
								if (t.isEmpty()) return;
								sonDuyulan = t.length() > 60 ? t.substring(t.length() - 60) : t;
								sonDuyulanZaman = System.currentTimeMillis();
								if (adVar(t, ad)) {
									oldu = true;
									android.util.Log.w("AracTani", "asistan uyandi: " + t);
									// Adın ardından komut da söylendiyse ("Mehmet radyo aç") hemen işle
									int k = adSonu(t, ad);
									String[] tw = t.split(" ");
									String sonra = ((k > 0) && (k < tw.length)) ? String.join(" ", java.util.Arrays.copyOfRange(tw, k, tw.length)).trim() : "";
									ANA.post(() -> uyandi(c, alan.equals("text") && sonra.length() > 2 ? sonra : null));
								}
							}

							@Override
							public void onPartialResult(String json) {
								kontrol(json, "partial");
							}

							@Override
							public void onResult(String json) {
								String t = sade(alanAl(json, "text"));
								if (!t.isEmpty()) duyuldu(t);
								kontrol(json, "text");
							}

							@Override
							public void onFinalResult(String json) {
								kontrol(json, "text");
							}

							@Override
							public void onError(Exception e) {
								neden = "mikrofon hatası: " + e.getMessage();
								uyandirmaDurdur();
								// Telefon görüşmesi ya da başka uygulama mikrofonu tutuyor: sonra yeniden dene
								hataSay++;
								dinlemeyeDon(Math.min(60000, 5000L * hataSay));
							}

							@Override
							public void onTimeout() {
								uyandirmaDurdur();
								dinlemeyeDon(300);
							}
						});
						hataSay = 0;
					} catch (Throwable err) {
						Log.e(err, "Asistan dinleyemedi");
						uyandirma = null;
						hataSay++;
						dinlemeyeDon(Math.min(60000, 5000L * hataSay));
					}
				});
			} catch (Throwable err) {
				neden = "ses modeli açılamadı: " + err.getMessage();
				Log.e(err, "Asistan modeli acilamadi");
			}
		}, "AracAsistan").start();
	}

	/** Elle (düğmeyle) uyandırma: ayarlardaki "Şimdi dene" ve mikrofon düğmesi. */
	public static void uyandir(Context c) {
		olay("asistan dinlemeye başladı");
		app = c.getApplicationContext();
		uyandi(app, null);
	}

	private static void komutDinle(Context c, CevrimdisiSes.Dinleyici d) {
		if (GoogleDinle.olur(c)) GoogleDinle.dinle(c, d, () -> CevrimdisiSes.dinle(c, d));
		else CevrimdisiSes.dinle(c, d);
	}

	private static void uyandi(Context c, String hazirKomut) {
		if (mesgul) return;
		mesgul = true;
		uyandirmaDurdur();
		if (hazirKomut != null) {
			isle(c, hazirKomut);
			return;
		}
		String kar = karsilama();
		gorsel("karsila", ad(c));
		// karşılama bitince dinle (konuşmayı mikrofon duymasın). İnternet varsa Google'ın Türkçe tanıması
		// (uzun komutları çok daha doğru anlar), yoksa çevrimdışı model.
		Konusucu.soyle(c, kar, () -> ANA.postDelayed(() -> { gorsel("dinliyor", ad(c)); komutDinle(c, new CevrimdisiSes.Dinleyici() {
			@Override
			public void kismi(String metin) {
				gorsel("kismi", metin);
			}

			@Override
			public void bitti(String metin, String hata) {
				if ((hata != null) || (metin == null) || metin.isBlank()) {
					if (hata != null) soyle(c, hata);
					Asistan.bitti(c, 500);
					return;
				}
				// Asistan kendi karşılamasını duyduysa (yankı) komut sayma
				if (sade(metin).equals(sade(kar))) {
					android.util.Log.w("AracTani", "asistan kendi sesini duydu, yok sayildi");
					Asistan.bitti(c, 500);
					return;
				}
				isle(c, metin);
			}
		}); }, 250), 4000);
	}

	private static void bitti(Context c, long gecikme) {
		mesgul = false;
		ANA.postDelayed(() -> { if (!mesgul) gorsel("kapat", ""); }, Math.min(gecikme, 6000));
		if (calisiyor) dinlemeyeDon(Math.max(gecikme, 1500));
	}

	/* ---------------- komut ---------------- */

	/** Komutu işler: hafıza, bilinen komutlar, sonra yapay zekâ. */
	public static void isle(Context c, String metin) {
		gorsel("dusunuyor", metin);
		olay("duydu: " + ((metin == null) ? "-" : metin));
		String m = metin.trim(), k = m.toLowerCase(TR);
		android.util.Log.w("AracTani", "asistan komut: " + m);
		if (k.matches("^(bunu )?hatırla[:,]? .+") || k.matches("^.+ (olduğunu )?hatırla$")) {
			String not = k.replaceFirst("^(bunu )?hatırla[:,]? ", "").replaceFirst(" (olduğunu )?hatırla$", "").trim();
			hafizaEkle(c, not);
			soyle(c, sec("hatirla", "Tamam, hatırlayacağım.", "Not ettim.", "Tamam, aklımda tutacağım."));
			bitti(c, 3000);
			return;
		}
		if (k.matches(".*(ne|neleri) hatırlıyorsun.*") || k.matches(".*hafızanda ne var.*")) {
			JSONArray h = hafiza(c);
			if (h.length() == 0) soyle(c, "Henüz bana bir şey hatırlatmadın.");
			else {
				StringBuilder sb = new StringBuilder("Hatırladıklarım: ");
				for (int i = 0; i < h.length(); i++) sb.append(h.optJSONObject(i).optString("t")).append(i + 1 < h.length() ? ". " : ".");
				soyle(c, sb.toString());
			}
			bitti(c, 4000);
			return;
		}
		if (k.matches(".*(hafızanı|hafızayı|hepsini) (sil|temizle|unut).*") || k.equals("her şeyi unut")) {
			prefs(c).edit().remove("hafiza").apply();
			soyle(c, "Hafızamı temizledim.");
			bitti(c, 2500);
			return;
		}
		if (k.matches("^(saat kaç|saati söyle).*")) {
			Calendar t = Calendar.getInstance();
			soyle(c, String.format(TR, "Saat %d %02d.", t.get(Calendar.HOUR_OF_DAY), t.get(Calendar.MINUTE)));
			bitti(c, 2500);
			return;
		}
		if (k.matches("^(tamam|teşekkürler|teşekkür ederim|sağ ol|sağol|vazgeç|iptal|boş ver|sus)$")) {
			soyle(c, k.startsWith("teşekkür") || k.startsWith("sağ")
					? sec("rica", "Rica ederim.", "Ne demek.", "Her zaman.", "Ne zaman istersen.")
					: sec("tamam", "Tamam.", "Peki.", "Anlaşıldı."));
			bitti(c, 1500);
			return;
		}
		if (k.matches(".*\\b(bana )?(bir şey|bişey|bir şarkı|şarkı|müzik|bir şeyler|birşey) öner.*") || k.matches(".*ne dinleyeyim.*")
				|| k.matches("^(sen seç|canım sıkıldı|bir şey aç|bişey aç|müzik aç|şarkı aç)$")) {
			if (oner(c)) {
				bitti(c, 4000);
				return;
			}
		}
		java.util.function.Predicate<String> ki = komutIsleyici;
		boolean anlasildi = false;
		if (ki != null) {
			try {
				anlasildi = ki.test(m);
			} catch (Throwable err) {
				Log.e(err, "Asistan komutu");
			}
		}
		if (anlasildi) {
			bitti(c, 4000);
			return;
		}
		if (anahtar(c).isEmpty()) {
			soyle(c, sec("anlamadim", "Bunu anlayamadım.", "Kusura bakma, anlayamadım.", "Bunu bilmiyorum.", "Tam anlayamadım, bir daha söyler misin?")
					+ (RASTGELE.nextInt(3) == 0 ? " Yapay zekâ anahtarı girersen bilmediğim soruları da cevaplayabilirim." : ""));
			bitti(c, 5000);
			return;
		}
		sor(c, m, (cevap, hata) -> {
			soyle(c, (cevap != null) ? cevap : hata);
			bitti(c, 2000 + Math.min(20000, ((cevap != null) ? cevap.length() : 30) * 70L));
		});
	}

	/**
	 * "Bana bir şey öner": YouTube'da izlediklerinden (son çalan hariç, son izlenenlere ağırlık vererek)
	 * birini, yoksa radyoyu açar.
	 */
	private static boolean oner(Context c) {
		JSONArray g = YtKaynak.gecmis(c);
		java.util.function.Consumer<JSONObject> o = YtKaynak.oynatici;
		if ((o != null) && (g.length() >= 2)) {
			int n = Math.min(g.length(), 30);
			// 1..n-1 arası; küçük sıralar (yakın zamanda izlenen) daha olası
			int i = 1 + (int) (Math.pow(RASTGELE.nextDouble(), 1.6) * (n - 1));
			JSONObject v = g.optJSONObject(Math.min(i, n - 1));
			if (v != null) {
				String ad = v.optString("ad", "").replaceAll("\\s*[\\(\\[].*?[\\)\\]]", "").trim();
				if (ad.length() > 60) ad = ad.substring(0, 60);
				int s = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
				// Adı söylenmez: cevap tek doğal sesle (adı ekranda zaten görünür)
				String on = (s >= 22 || s < 5) ? sec("oner", "Gece için güzel bir parça seçtim.", "Bunu senin için seçtim.", "Şuna ne dersin?")
						: sec("oner", "Bunu seversin bence.", "Bunu senin için seçtim.", "Sana bir şarkı seçtim.", "Şuna ne dersin?");
				soyle(c, on);
				ANA.postDelayed(() -> o.accept(v), 1800);
				android.util.Log.w("AracTani", "asistan oneri: " + ad);
				return true;
			}
		}
		java.util.function.Predicate<String> ki = komutIsleyici;
		if (ki != null) {
			soyle(c, sec("oner_radyo", "Radyoyu açıyorum.", "Biraz radyo dinleyelim."));
			try {
				return ki.test("radyo aç");
			} catch (Throwable e) {
				return false;
			}
		}
		return false;
	}

	/* ---------------- yapay zekâ (Gemini) ---------------- */

	public static String anahtar(Context c) {
		return prefs(c).getString("anahtar", "").trim();
	}

	/** Son yapay zekâ hatası (tanı raporu için). */
	static volatile String sonYzHata = "";

	public interface Cevap {
		void geldi(String cevap, String hata);
	}

	/** Yapay zekâya sorar; sonuç ana iş parçacığında döner. */
	public static void sor(Context c, String soru, Cevap cb) {
		String key = anahtar(c);
		if (key.isEmpty()) {
			cb.geldi(null, "Yapay zekâ anahtarı girilmemiş.");
			return;
		}
		new Thread(() -> {
			String cevap = null, hata = null;
			String ozel = prefs(c).getString("model", "").trim();
			String[] modeller = ozel.isEmpty() ? new String[]{"gemini-3.5-flash-lite", "gemini-flash-lite-latest", "gemini-flash-latest"} : new String[]{ozel};
			outer:
			for (String model : modeller) {
				for (int deneme = 0; deneme < 2; deneme++) {
					try {
						cevap = gemini(c, key, model, soru);
						hata = null;
						olay("yapay zekâ cevap verdi (" + model + ")");
						sonYzHata = "";
						break outer;
					} catch (Throwable err) {
						String e = String.valueOf(err.getMessage());
						sonYzHata = model + ": " + err.getClass().getSimpleName() + " " + e;
						android.util.Log.w("AracTani", "yapay zeka hata " + sonYzHata);
						olay("yapay zekâ hata " + sonYzHata.substring(0, Math.min(160, sonYzHata.length())));
						if (e.contains("403") || e.contains("API_KEY_INVALID") || e.contains("API key not valid")) {
							hata = "Yapay zekâ anahtarı kabul edilmedi. Ayarlardan anahtarı kontrol et.";
							break outer;
						}
						if (err instanceof java.net.UnknownHostException) {
							hata = "İnternet bağlantısı yok.";
							break outer;
						}
						if (e.contains("429")) {
							hata = "Yapay zekâ kotası doldu, biraz sonra tekrar dene.";
							continue outer; // başka modelin kotası olabilir
						}
						hata = "Yapay zekâya ulaşılamadı.";
						// Sunucu yoğunsa / zaman aşımıysa aynı modeli bir kez daha dene
						boolean gecici = e.contains("HTTP 5") || (err instanceof java.net.SocketTimeoutException);
						if (!gecici) break;
						try {
							Thread.sleep(1200);
						} catch (InterruptedException ignore) {
						}
					}
				}
			}
			String c2 = cevap, h2 = hata;
			ANA.post(() -> cb.geldi(c2, h2));
		}, "AracYapayZeka").start();
	}

	private static String gemini(Context c, String key, String model, String soru) throws Exception {
		Calendar t = Calendar.getInstance();
		StringBuilder sys = new StringBuilder();
		sys.append("Sen arabadaki sürücüye yardım eden Türkçe sesli asistansın. Adın ").append(ad(c)).append(". ");
		sys.append("Cevabın sesli okunacak: en fazla üç kısa cümle kur; madde işareti, emoji, tablo ya da işaretleme kullanma. ");
		sys.append("Sıcak, kibar ve nazik konuş: samimi ama saygılı ol, sürücüye 'sen' diye hitap et. "
				+ "Uygun yerde 'tabii', 'memnuniyetle', 'hemen bakayım' gibi yumuşak ifadeler kullan; asla sert, kuru ya da emir verir gibi konuşma. "
				+ "Bir şeyi yapamıyorsan ya da bilmiyorsan bunu kibarca söyle ve özür dile. ");
		sys.append("Sürücünün dikkatini dağıtacak uzun açıklamalardan kaçın. Bilmediğin bir şeyi uydurma. ");
		sys.append(String.format(TR, "Şu an %1$td.%1$tm.%1$tY, saat %1$tH:%1$tM. ", t));
		String isim = c.getSharedPreferences("arac_surus", Context.MODE_PRIVATE).getString("isim", "");
		if (!isim.isEmpty()) sys.append("Sürücünün adı ").append(isim).append(". ");
		JSONArray h = hafiza(c);
		if (h.length() > 0) {
			sys.append("Sürücünün sana hatırlattıkları: ");
			for (int i = 0; i < h.length(); i++) sys.append(h.optJSONObject(i).optString("t")).append("; ");
		}
		JSONObject govde = new JSONObject()
				.put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", sys.toString()))))
				.put("contents", new JSONArray().put(new JSONObject().put("role", "user")
						.put("parts", new JSONArray().put(new JSONObject().put("text", soru)))))
				.put("generationConfig", yzAyar(model));
		HttpURLConnection h2 = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/v1beta/models/"
				+ model + ":generateContent").openConnection();
		h2.setRequestMethod("POST");
		h2.setConnectTimeout(10000);
		// Hızlı model önce; yavaş "düşünen" model sürücüyü bekletmesin
		h2.setReadTimeout(model.contains("lite") ? 12000 : 15000);
		h2.setDoOutput(true);
		h2.setRequestProperty("Content-Type", "application/json; charset=utf-8");
		h2.setRequestProperty("x-goog-api-key", key);
		try (OutputStream o = h2.getOutputStream()) {
			o.write(govde.toString().getBytes(StandardCharsets.UTF_8));
		}
		int kod = h2.getResponseCode();
		String yanit = oku((kod >= 400) ? h2.getErrorStream() : h2.getInputStream());
		if (kod >= 400) throw new java.io.IOException("HTTP " + kod + " " + yanit.substring(0, Math.min(200, yanit.length())));
		JSONObject j = new JSONObject(yanit);
		JSONArray cand = j.optJSONArray("candidates");
		JSONObject icerik = ((cand == null) || (cand.length() == 0)) ? null : cand.getJSONObject(0).optJSONObject("content");
		JSONArray parts = (icerik == null) ? null : icerik.optJSONArray("parts");
		if (parts == null) throw new java.io.IOException("metin yok " + yanit.substring(0, Math.min(200, yanit.length())));
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < parts.length(); i++) sb.append(parts.getJSONObject(i).optString("text"));
		String s = sb.toString().replaceAll("[*#_`>]+", "").replaceAll("\\s+", " ").trim();
		if (s.isEmpty()) throw new java.io.IOException("bos cevap");
		return s;
	}

	/** 2.5 modellerinde "düşünme" kapalı: yoksa kısa çıktı sınırını düşünmeye harcayıp boş döner. */
	private static JSONObject yzAyar(String model) throws org.json.JSONException {
		JSONObject g = new JSONObject().put("maxOutputTokens", 1024).put("temperature", 0.6);
		if (model.contains("2.5")) g.put("thinkingConfig", new JSONObject().put("thinkingBudget", 0));
		return g;
	}

	private static String oku(InputStream in) throws java.io.IOException {
		if (in == null) return "";
		ByteArrayOutputStream b = new ByteArrayOutputStream();
		byte[] buf = new byte[8192];
		for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
		in.close();
		return b.toString("UTF-8");
	}

	/* ---------------- hafıza ---------------- */

	public static JSONArray hafiza(Context c) {
		try {
			return new JSONArray(prefs(c).getString("hafiza", "[]"));
		} catch (Exception e) {
			return new JSONArray();
		}
	}

	private static void hafizaEkle(Context c, String not) {
		if (not.isEmpty()) return;
		JSONArray h = hafiza(c), y = new JSONArray();
		try {
			y.put(new JSONObject().put("t", not).put("z", System.currentTimeMillis()));
		} catch (Exception ignore) {
		}
		for (int i = 0; (i < h.length()) && (y.length() < 30); i++) y.put(h.opt(i));
		prefs(c).edit().putString("hafiza", y.toString()).apply();
	}

	public static void hafizaSil(Context c) {
		prefs(c).edit().remove("hafiza").apply();
	}

	/* ---------------- konuşma çeşitliliği ---------------- */

	private static final java.util.Map<String, String> SON_SECILEN = new java.util.HashMap<>();
	private static final java.util.Random RASTGELE = new java.util.Random();

	/** Seçeneklerden birini seçer; aynı gruptan bir önceki cümleyi tekrarlamaz. */
	static String sec(String grup, String... secenekler) {
		if (secenekler.length == 1) return secenekler[0];
		String son = SON_SECILEN.get(grup), x;
		do {
			x = secenekler[RASTGELE.nextInt(secenekler.length)];
		} while (x.equals(son));
		SON_SECILEN.put(grup, x);
		return x;
	}

	/** Uyanınca kısa karşılama: sabah, öğle, akşam, gece ayrı; her seferinde farklı. */
	static String karsilama() {
		int s = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
		if ((s >= 5) && (s < 11)) return sec("karsilama", "Günaydın, buyur.", "Efendim?", "Dinliyorum.", "Günaydın, seni dinliyorum.", "Buyur.");
		if ((s >= 11) && (s < 17)) return sec("karsilama", "Efendim?", "Buyur.", "Dinliyorum.", "Söyle bakalım.", "Evet?");
		if ((s >= 17) && (s < 22)) return sec("karsilama", "İyi akşamlar, buyur.", "Efendim?", "Dinliyorum.", "Buyur.", "Söyle.");
		return sec("karsilama", "Efendim?", "Buyur, gece yolculuğu.", "Dinliyorum.", "Söyle, buradayım.", "Buyur.");
	}

	/* ---------------- yardımcılar ---------------- */

	private static void soyle(Context c, String t) {
		gorsel("konusuyor", t);
		Konusucu.soyle(c, t);
	}

	private static String alanAl(String json, String ad) {
		try {
			return new JSONObject(json).optString(ad, "");
		} catch (Exception e) {
			return "";
		}
	}

	/** Küçük harf, Türkçe harfleri sadeleştirilmiş (eşleştirme için). */
	static String sade(String s) {
		if (s == null) return "";
		String l = s.toLowerCase(TR).replace('ı', 'i');
		l = Normalizer.normalize(l, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
		return l.replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
	}

	/** Ayarlar sayfası için durum. */
	public static String durum(Context c) {
		try {
			return new JSONObject().put("acik", acik(c)).put("ad", ad(c)).put("kelime", kelimeAcik(c)).put("tus", tusModu(c)).put("tusKimlik", prefs(c).getString("tusKimlik", "")).put("tusAdi", tusAdi(prefs(c).getString("tusKimlik", "")))
					.put("tusSayi", prefs(c).getString("tusSayi", "cift")).put("tanitiliyor", tanitiliyor()).put("dogal", DogalSes.acik(c)).put("dogalDurum", DogalSes.durum(c)).put("anahtarVar", !anahtar(c).isEmpty())
					.put("model", prefs(c).getString("model", "")).put("sesModeli", CevrimdisiSes.durum(c))
					.put("dinliyor", uyandirma != null).put("arabada", calisiyor)
					.put("mikrofon", c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
					.put("hafiza", hafiza(c)).toString();
		} catch (Exception e) {
			return "{}";
		}
	}

	public static void ayarla(Context c, String json) {
		try {
			JSONObject o = new JSONObject(json);
			SharedPreferences.Editor e = prefs(c).edit();
			if (o.has("acik")) e.putBoolean("acik", o.getBoolean("acik"));
			if (o.has("ad")) e.putString("ad", o.getString("ad").trim());
			if (o.has("kelime")) e.putBoolean("kelime", o.getBoolean("kelime"));
			if (o.has("dogal")) e.putBoolean("dogal", o.getBoolean("dogal"));
			if (o.has("tus")) e.putString("tus", o.getString("tus"));
			if (o.has("tusSayi")) e.putString("tusSayi", o.getString("tusSayi"));
			if (o.optBoolean("tanit")) tanitBasla(c);
			if (o.has("anahtar")) e.putString("anahtar", o.getString("anahtar").trim());
			if (o.has("model")) e.putString("model", o.getString("model").trim());
			e.apply();
			app = c.getApplicationContext();
			uyandirmaDurdur();
			if (acik(c) && calisiyor) dinlemeyeDon(800);
		} catch (Exception err) {
			Log.e(err, "Asistan ayari");
		}
	}
}
