package me.aap.fermata.auto;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import me.aap.fermata.R;
import me.aap.fermata.media.lib.MediaLib;
import me.aap.fermata.ui.activity.MainActivityDelegate;
import me.aap.utils.log.Log;

/**
 * Araç Medya: Türkçe sesli komutlar.
 * - "eve götür", "Abant'a götür", "Bolu otogarına yol tarifi"  -> navigasyon
 * - "en yakın benzinlik / eczane / otopark / şarj / hastane"   -> yakındakiler
 * - "Power FM aç", "Kral Pop radyosunu çal", "TRT 1'i aç"        -> kanal / radyo
 */
public final class AracSesli {
	private static final Locale TR = new Locale("tr", "TR");
	/** Harita sayfası açıksa sayfaya "#ev", "#git:abant" gibi komut verir (web modülü doldurur). */
	public static volatile Consumer<String> haritaKomutu;
	/** Harita sayfası henüz açılmamışsa açılınca uygulanacak komut. */
	public static volatile String bekleyen;

	private static final Pattern YT = Pattern.compile("^(?:youtube'?(?:da|ta|dan|den)?|yutup'?(?:ta|da)?) (.+?)(?: (?:ara|aç|izle|bul|çal|oynat|dinle))?$");
	/* "Melike Şahin YouTube", "Melike Şahin'i YouTube'da aç", "Tarkan YouTube'dan çal" */
	private static final Pattern YT_SON = Pattern.compile("^(.+?)(?:'y?[ıiuü])? (?:youtube|yutup)'?(?:da|ta|dan|den|tan|ten)?(?: (?:ara|aç|izle|bul|çal|oynat|dinle|aç bakalım))?$");
	/* "YouTube aç", "YouTube'u aç": arama değil, YouTube sayfası */
	private static final Pattern YT_BOS = Pattern.compile("^(?:aç|açar mısın|aç bakalım|izle|ara|bul|çal|oynat|dinle|açılsın)$");
	private static final Pattern EVE = Pattern.compile("^(eve|evime|ev) (götür|git|gidelim|dön|dönelim|yol tarifi|rota)$");
	private static final Pattern YAKIN = Pattern.compile("^(?:en )?yakın(?:daki)? (.+?)(?: (?:nerede|bul|göster|ara|neresi|var mı))?$");
	private static final Pattern GOTUR = Pattern.compile("^(.+?) (götür|git|gidelim|yol tarifi|rota|rota oluştur|navigasyon|yol tarifi ver)$");
	/* "Bolu-İzmir arası rota", "Bolu ile İzmir arasında yol tarifi" -> varış ikinci yer */
	private static final Pattern ARASI = Pattern.compile("^(.+?)\\s*(?:-|–| ile | ve )\\s*(.+?) aras[ıi](?:nda|na)? (?:rota|yol tarifi|yol|navigasyon)$");
	/* "Bolu'dan İzmir'e rota", "Bolu'dan İzmir'e götür" */
	private static final Pattern DAN_YE = Pattern.compile("^(.+?)'?(?:dan|den|tan|ten) (.+?) (?:rota|yol tarifi|götür|git|gidelim|navigasyon)$");
	/* Nazik sonlar: "... rota oluşturur musun", "... yol tarifi verir misin", "lütfen" */
	private static final Pattern NAZIK = Pattern.compile("(?:\\s+(?:lütfen|hadi|bana))*(?:\\s+(?:oluştur|oluşturur|oluştursana|oluşturabilir|çiz|çizer|yap|yapar|yapabilir|aç|açar|ver|verir|verebilir|göster|gösterir|başlat|başlatır)(?:\\s*m[ıiuü](?:s[ıiuü]n)?)?)?(?:\\s+lütfen)?$");
	private static final Pattern NAV_BAS = Pattern.compile("^(?:navigasyon|yol tarifi|rota) (.+)$");

	private AracSesli() {
	}

	/** Komut bizimse işler ve true döner. Arayüz iş parçacığında çağrılır. */
	public static boolean isle(MainActivityDelegate a, String cmd) {
		if (cmd == null) return false;
		String c = cmd.trim().toLowerCase(TR).replace('’', '\'');
		if (c.isEmpty()) return false;

		Matcher y = YT.matcher(c);
		boolean ytVar = y.matches() && !y.group(1).isBlank() && !YT_BOS.matcher(y.group(1).trim()).matches()
				&& !y.group(1).trim().matches("^(u|yu|'u|'yu)( .*)?$");
		if (!ytVar) {
			y = YT_SON.matcher(c);
			ytVar = y.matches() && !y.group(1).isBlank() && !YT_BOS.matcher(y.group(1).trim()).matches();
		}
		if (ytVar) {
			String q = y.group(1).trim();
			android.util.Log.w("AracTani", "sesli: youtube '" + q + "'");
			// İlk sonucu doğrudan çal; çalınamazsa arama sayfasını aç
			if (!ytCal(a, q, null)) harita(a, "sayfa:youtube.html?q=" + android.net.Uri.encode(q));
			return true;
		}
		// "radyo ne açabilirsin", "hangi radyolar var": birkaç radyo adı sayar
		if (c.matches("^(radyo(lar)? ne(ler)? açabilirsin|hangi radyolar(ı)? (var|açabilirsin)|radyo listesi|hangi radyo(lar)? var)\\??$")) {
			MediaLib lib = a.getLib();
			new Thread(() -> {
				java.util.List<String> l = KanalBulucu.radyoAdlari(lib, 5);
				android.util.Log.w("AracTani", "sesli: radyo listesi -> " + l);
				a.post(() -> soyle(a, l.isEmpty() ? "Radyo listesi henüz hazır değil."
						: "Türk Radyoları listesinde yüzlerce radyo var. Radyonun adını söyle, açayım."));
			}, "AracSesli").start();
			return true;
		}
		// "radyoyu aç", "radyo aç", "fm aç": son/ilk radyo
		if (c.matches("^(radyo|radyoyu|radyo aç|radyoyu aç|radyoyu açar mısın|fm aç|fm|radyo dinle|radyo dinleyelim|radyo çal|radyoyu çal)$")) {
			MediaLib lib = a.getLib();
			new Thread(() -> {
				MediaLib.PlayableItem p = KanalBulucu.herhangiRadyo(lib);
				android.util.Log.w("AracTani", "sesli: radyo -> " + ((p == null) ? "yok" : p.getName()));
				a.post(() -> {
					if (p == null) {
						KanalBulucu.unut();
						a.radyolariYenidenEkle();
						soyle(a, "Radyo listesini yeniden yüklüyorum. Birazdan tekrar söyle.");
					} else {
						soyle(a, Asistan.sec("radyo_ac", "Radyoyu açıyorum.", "Biraz radyo dinleyelim."));
						a.getMediaServiceBinder().playItem(p);
					}
				});
			}, "AracSesli").start();
			return true;
		}
		if (EVE.matcher(c).matches()) {
			harita(a, "ev");
			return true;
		}
		Matcher m = YAKIN.matcher(c);
		if (m.matches()) {
			String k = kategori(m.group(1));
			if (k != null) {
				harita(a, "yakin:" + k);
				soyle(a, Asistan.sec("yakin", "Hemen bakıyorum.", "Yakınlarda arıyorum."));
				return true;
			}
		}
		String n = NAZIK.matcher(c).replaceFirst("").trim();
		m = ARASI.matcher(n);
		boolean ara = m.matches();
		if (!ara) m = DAN_YE.matcher(n);
		if (ara || m.matches()) {
			String yer = yerAdi(m.group(2), !ara);
			if (!yer.isEmpty()) {
				android.util.Log.w("AracTani", "sesli: rota -> " + yer);
				harita(a, "git:" + yer);
				soyle(a, Asistan.sec("rota", "Tamam, rotanı açıyorum.", "Haritayı açıyorum."));
				return true;
			}
		}
		m = GOTUR.matcher(n);
		boolean yonelme = m.matches();
		if (!yonelme) m = NAV_BAS.matcher(n);
		if (m.matches()) {
			String yer = yerAdi(m.group(1), yonelme);
			if (!yer.isEmpty()) {
				harita(a, "git:" + yer);
				soyle(a, Asistan.sec("rota", "Tamam, rotanı açıyorum.", "Haritayı açıyorum."));
				return true;
			}
		}

		// Uygulamanın kendi bölümleri ("YouTube aç", "TV aç"): Fermata'nın işleyicisi açar
		if (c.matches("^(youtube|youtube'u|youtube'a gir|tv|televizyon|tarayıcı|klasörler|favoriler|çalma listeleri)( aç| açar mısın)?$")) return false;
		// Kanal / radyo: "power fm aç", "kral pop radyosunu çal"
		if (c.matches(".*\\b(aç|çal|başlat|oynat|dinle|dinlet|izle|koy)$") || c.matches(".*\\b(radyo\\S*|kanal\\S*|fm|televizyon\\S*|tv)\\b.*")) {
			MediaLib lib = a.getLib();
			new Thread(() -> {
				MediaLib.PlayableItem p = KanalBulucu.bul(lib, c);
				String ad = KanalBulucu.temizle(c);
				android.util.Log.w("AracTani", "sesli: kanal '" + ad + "' -> " + ((p == null) ? "yok" : p.getName()));
				a.post(() -> {
					if (p == null) {
						// Listede yoksa YouTube'da dene (ör. "Dream Türk", bir şarkı adı)
						if ((ad.length() >= 3) && (KanalBulucu.tur(c) != KanalBulucu.RADYO)
								&& ytCal(a, ad, "Listede yok, YouTube'dan açıyorum.")) return;
						soyle(a, Asistan.sec("bulamadim", "Bunu bulamadım. Başka bir isim söyler misin?", "Listede bulamadım. Başka bir isim söyler misin?"));
						return;
					}
					soyle(a, Asistan.sec("ac", "Açıyorum.", "Hemen açıyorum.", "Tamam, açıyorum."));
					if (KanalBulucu.videoMu(p)) a.getBody().playItem(p);
					else a.getMediaServiceBinder().playItem(p);
				});
			}, "AracSesli").start();
			// Yerel bir şeyi kaçırmamak için: bilinen fermata komutlarını ("dur", "devam") bu noktaya gelmeden
			// işleyici zaten yakalar; buraya gelen "... aç" komutlarının çoğu kanaldır.
			return !c.matches("^(youtube|youtube'u|youtube'a gir|tv|televizyon|tarayıcı|klasörler|favoriler|çalma listeleri)( aç)?$");
		}
		return false;
	}

	/** YouTube'da arayıp ilk sonucu Araç Medya oynatıcısında çalar. Oynatıcı yoksa false. */
	private static boolean ytCal(MainActivityDelegate a, String q, String once) {
		Consumer<org.json.JSONObject> o = YtKaynak.oynatici;
		if (o == null) return false;
		if (once != null) soyle(a, once);
		new Thread(() -> {
			try {
				org.json.JSONArray r = YtKaynak.ara(q);
				org.json.JSONObject v = (r.length() > 0) ? r.getJSONObject(0) : null;
				android.util.Log.w("AracTani", "sesli: youtube sonuc -> " + ((v == null) ? "yok" : v.optString("ad")));
				a.post(() -> {
					if (v == null) soyle(a, "YouTube'da bulamadım.");
					else {
						if (once == null) soyle(a, Asistan.sec("ac", "Açıyorum.", "Hemen açıyorum.", "Tamam, açıyorum."));
						o.accept(v);
					}
				});
			} catch (Throwable e) {
				android.util.Log.w("AracTani", "sesli: youtube arama hatasi " + e);
				a.post(() -> soyle(a, "YouTube'a ulaşamadım. İnternetini kontrol eder misin?"));
			}
		}, "AracSesliYt").start();
		return true;
	}

	private static void harita(MainActivityDelegate a, String komut) {
		android.util.Log.w("AracTani", "sesli: harita " + komut);
		Consumer<String> h = haritaKomutu;
		bekleyen = komut;
		a.showFragment(R.id.arac_fragment);
		if (h != null) a.post(() -> {
			Consumer<String> h2 = haritaKomutu;
			if ((h2 != null) && (bekleyen != null)) {
				bekleyen = null;
				h2.accept(komut);
			}
		});
	}

	private static void soyle(MainActivityDelegate a, String t) {
		Konusucu.soyle(a.getContext(), t);
	}

	/** "abant'a" -> "abant", "bolu otogarına" -> "bolu otogarı", "ankaraya" -> "ankara", "izmire" -> "izmir". */
	static String yerAdi(String s, boolean yonelme) {
		String y = s.trim().replaceAll("^(beni|bizi|hemen|lütfen) ", "");
		if (y.contains("'")) return y.substring(0, y.lastIndexOf('\'')).trim();
		if (!yonelme) return y;
		// İnternetsiz tanıma eki ayrı yazabilir: "abant a" -> "abanta"
		y = y.replaceAll("(\\p{L}) (y?[ae]|n[ae])$", "$1$2");
		if (y.length() < 5) return y;
		if (y.matches(".*[aeıioöuü]y[ae]$")) return y.substring(0, y.length() - 2);
		if (y.matches(".*[ıiuü]n[ae]$")) return y.substring(0, y.length() - 2);
		if (y.matches(".*[^aeıioöuü][ae]$")) return y.substring(0, y.length() - 1);
		return y;
	}

	static String kategori(String s) {
		if (s.matches("(benzin|akaryakıt|petrol|yakıt|istasyon).*")) return "Benzinlik";
		if (s.matches("(şarj|elektrik).*")) return "Şarj";
		if (s.matches("eczane.*")) return "Eczane";
		if (s.matches("(otopark|park).*")) return "Otopark";
		if (s.matches("(hastane|acil|sağlık).*")) return "Hastane";
		if (s.matches("(market|bakkal|süpermarket).*")) return "Market";
		if (s.matches("(atm|bankamatik|banka).*")) return "ATM";
		if (s.matches("(lokanta|restoran|yemek|kafe|cafe|mola|dinlenme|tesis).*")) return "Yemek";
		Log.d("Bilinmeyen kategori: ", s);
		return null;
	}
}
