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

	private static final Pattern YT = Pattern.compile("(?U)^(?:youtube'?(?:da|ta|dan|den)?|yutup'?(?:ta|da)?) (.+?)(?: (?:ara|aç|izle|bul|çal|oynat|dinle))?$");
	private static final Pattern EVE = Pattern.compile("(?U)^(eve|evime|ev) (götür|git|gidelim|dön|dönelim|yol tarifi|rota)$");
	private static final Pattern YAKIN = Pattern.compile("(?U)^(?:en )?yakın(?:daki)? (.+?)(?: (?:nerede|bul|göster|ara|neresi|var mı))?$");
	private static final Pattern GOTUR = Pattern.compile("(?U)^(.+?) (götür|git|gidelim|yol tarifi|rota|rota oluştur|navigasyon|yol tarifi ver)$");
	private static final Pattern NAV_BAS = Pattern.compile("(?U)^(?:navigasyon|yol tarifi|rota) (.+)$");

	private AracSesli() {
	}

	/** Komut bizimse işler ve true döner. Arayüz iş parçacığında çağrılır. */
	public static boolean isle(MainActivityDelegate a, String cmd) {
		if (cmd == null) return false;
		String c = cmd.trim().toLowerCase(TR).replace('’', '\'');
		if (c.isEmpty()) return false;

		Matcher y = YT.matcher(c);
		if (y.matches() && !y.group(1).isBlank()) {
			harita(a, "sayfa:youtube.html?q=" + android.net.Uri.encode(y.group(1).trim()));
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
				soyle(a, "En yakın " + m.group(1).replaceAll("(?U)(ler|lar)$", "") + " aranıyor");
				return true;
			}
		}
		m = GOTUR.matcher(c);
		boolean yonelme = m.matches();
		if (!yonelme) m = NAV_BAS.matcher(c);
		if (m.matches()) {
			String yer = yerAdi(m.group(1), yonelme);
			if (!yer.isEmpty()) {
				harita(a, "git:" + yer);
				soyle(a, yer + " için rota hesaplanıyor");
				return true;
			}
		}

		// Kanal / radyo: "power fm aç", "kral pop radyosunu çal"
		if (c.matches("(?U).*\\b(aç|çal|başlat|oynat|dinle|dinlet|izle|koy)$") || c.matches("(?U).*\\b(radyo\\S*|kanal\\S*|fm)\\b.*")) {
			MediaLib lib = a.getLib();
			new Thread(() -> {
				MediaLib.PlayableItem p = KanalBulucu.bul(lib, c);
				a.post(() -> {
					if (p == null) {
						soyle(a, "\"" + KanalBulucu.temizle(c) + "\" bulunamadı");
						return;
					}
					if (KanalBulucu.videoMu(p)) a.getBody().playItem(p);
					else a.getMediaServiceBinder().playItem(p);
				});
			}, "AracSesli").start();
			// Yerel bir şeyi kaçırmamak için: bilinen fermata komutlarını ("dur", "devam") bu noktaya gelmeden
			// işleyici zaten yakalar; buraya gelen "... aç" komutlarının çoğu kanaldır.
			return !c.matches("(?U)^(youtube|tv|televizyon|tarayıcı|klasörler|favoriler|çalma listeleri)( aç)?$");
		}
		return false;
	}

	private static void harita(MainActivityDelegate a, String komut) {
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
		String y = s.trim().replaceAll("(?U)^(beni|bizi|hemen|lütfen) ", "");
		if (y.contains("'")) return y.substring(0, y.lastIndexOf('\'')).trim();
		if (!yonelme) return y;
		// İnternetsiz tanıma eki ayrı yazabilir: "abant a" -> "abanta"
		y = y.replaceAll("(?U)(\\p{L}) (y?[ae]|n[ae])$", "$1$2");
		if (y.length() < 5) return y;
		if (y.matches("(?U).*[aeıioöuü]y[ae]$")) return y.substring(0, y.length() - 2);
		if (y.matches("(?U).*[ıiuü]n[ae]$")) return y.substring(0, y.length() - 2);
		if (y.matches("(?U).*[^aeıioöuü][ae]$")) return y.substring(0, y.length() - 1);
		return y;
	}

	static String kategori(String s) {
		if (s.matches("(?U)(benzin|akaryakıt|petrol|yakıt|istasyon).*")) return "Benzinlik";
		if (s.matches("(?U)(şarj|elektrik).*")) return "Şarj";
		if (s.matches("(?U)eczane.*")) return "Eczane";
		if (s.matches("(?U)(otopark|park).*")) return "Otopark";
		if (s.matches("(?U)(hastane|acil|sağlık).*")) return "Hastane";
		if (s.matches("(?U)(market|bakkal|süpermarket).*")) return "Market";
		if (s.matches("(?U)(atm|bankamatik|banka).*")) return "ATM";
		if (s.matches("(?U)(lokanta|restoran|yemek|kafe|cafe|mola|dinlenme|tesis).*")) return "Yemek";
		Log.d("Bilinmeyen kategori: ", s);
		return null;
	}
}
