package me.aap.fermata.auto;

import androidx.annotation.Nullable;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import me.aap.fermata.media.lib.MediaLib;
import me.aap.fermata.vfs.m3u.HazirListeler;
import me.aap.utils.async.FutureSupplier;
import me.aap.utils.log.Log;

/**
 * Araç Medya: söylenen addan TV kanalını ya da radyoyu bulur.
 * "power fm", "kral pop radyosunu aç", "trt bir", "show tv'yi aç" gibi.
 * Arka planda çağrılmalı (listeyi beklerken bekler).
 */
public final class KanalBulucu {
	public static final int HEPSI = 0, RADYO = 1, TV = 2;
	private static final Locale TR = new Locale("tr", "TR");
	private static final String[] SAYI = {"sıfır", "bir", "iki", "üç", "dört", "beş", "altı", "yedi", "sekiz", "dokuz", "on"};
	private static final String[] SAYI_EN = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten"};
	private static List<MediaLib.PlayableItem> onbellek;
	private static volatile List<String> onbellekAd;
	private static long onbellekZaman;

	private KanalBulucu() {
	}

	/** Komuttan istenen türü çıkar: "radyo" geçiyorsa RADYO, "kanal/tv/izle" geçiyorsa TV. */
	public static int tur(String cmd) {
		String c = cmd.toLowerCase(TR);
		if (c.matches(".*\\bradyo.*|.*\\bdinle.*|.*\\bfm\\b.*")) return RADYO;
		if (c.matches(".*\\bkanal.*|.*\\btv\\b.*|.*\\btelevizyon.*|.*\\bizle.*")) return TV;
		return HEPSI;
	}

	/** "kral pop radyosunu aç" -> "kral pop". */
	public static String temizle(String cmd) {
		return adaylar(cmd).get(0);
	}

	/**
	 * Söylenenden olası adlar: fiiller atılır; "radyo/kanal" kelimesi ve ek ("-yı", "-nı") hem
	 * atılmış hem atılmamış hâlleri denenir ("radyo 7", "kanal d", "radyo şiran" adın parçası).
	 */
	static List<String> adaylar(String cmd) {
		String c = " " + cmd.toLowerCase(TR).replace('’', '\'') + " ";
		c = c.replaceAll("\\s(lütfen|bana|şu|şunu)\\s", " ");
		c = c.replaceAll("\\s(aç|açar mısın|açsana|çal|çalar mısın|çalsana|başlat|oynat|dinle|dinlet|dinleyelim|izle|izleyelim|koy|aç bakalım)\\s*$", " ");
		String kelimesiz = c.replaceAll("\\s(radyo|radyoyu|radyosu|radyosunu|kanal|kanalı|kanalını|televizyon|televizyonu)\\s", " ");
		List<String> l = new ArrayList<>();
		for (String v : new String[]{kelimesiz, c}) {
			String eksiz = v.replaceAll("'?(yı|yi|yu|yü|nı|ni|nu|nü)\\s*$", " ").replaceAll("'(ı|i|u|ü|a|e)\\s*$", " ");
			String ekli = v.replaceAll("'", " ");
			// Kesmesiz yazılmış belirtme eki: "power türkü", "trt biri"
			String tekEk = v.replaceAll("(\\p{L}{3,})(?:y?[ıiuü])\\s*$", "$1 ");
			for (String x : new String[]{eksiz, ekli, tekEk}) {
				x = x.trim().replaceAll("\\s+", " ");
				if (!x.isEmpty() && !l.contains(x)) l.add(x);
			}
		}
		if (l.isEmpty()) l.add("");
		return l;
	}

	@Nullable
	public static MediaLib.PlayableItem bul(MediaLib lib, String cmd) {
		int tur = tur(cmd);
		MediaLib.PlayableItem en = null;
		double enPuan = 0;
		for (String a : adaylar(cmd)) {
			Object[] r = ara(lib, a, tur);
			if ((r != null) && ((double) r[1] > enPuan)) {
				enPuan = (double) r[1];
				en = (MediaLib.PlayableItem) r[0];
			}
		}
		Log.i("Kanal arama: '", cmd, "' -> ", (en == null) ? "yok" : en.getName(), " (", enPuan, ")");
		return (enPuan >= 0.72) ? en : null;
	}

	@Nullable
	private static synchronized Object[] ara(MediaLib lib, String ad, int tur) {
		String q = norm(ad);
		if (q.isEmpty()) return null;
		List<MediaLib.PlayableItem> l = liste(lib);
		List<String> adlar = onbellekAd;
		MediaLib.PlayableItem en = null;
		double enPuan = 0;
		for (int i = 0; i < l.size(); i++) {
			MediaLib.PlayableItem p = l.get(i);
			boolean video = videoMu(p);
			if ((tur == RADYO) && video) continue;
			if ((tur == TV) && !video) continue;
			String pad = ((adlar != null) && (adlar.size() == l.size())) ? adlar.get(i) : norm(p.getName());
			double s = puan(q, pad);
			if (s > enPuan) {
				enPuan = s;
				en = p;
			}
		}
		return (en == null) ? null : new Object[]{en, enPuan};
	}

	/** "Radyoyu aç": Power FM varsa o, yoksa listedeki ilk radyo. Arka planda çağrılmalı. */
	@Nullable
	public static MediaLib.PlayableItem herhangiRadyo(MediaLib lib) {
		List<MediaLib.PlayableItem> l = liste(lib);
		if (radyoYok(l)) {
			unut(); // radyo listesi önbelleğe alındıktan sonra eklenmiş olabilir
			l = liste(lib);
		}
		MediaLib.PlayableItem ilk = null, adli = null;
		int ses = 0;
		for (MediaLib.PlayableItem p : l) {
			String n = norm(p.getName());
			if (n.contains("power fm") || n.equals("power")) return p;
			if (!videoMu(p)) {
				ses++;
				if (ilk == null) ilk = p;
			}
			if ((adli == null) && !videoMu(p) && (n.matches(".*\\b(fm|radyo|radio)\\b.*"))) adli = p;
		}
		android.util.Log.w("AracTani", "sesli: radyo arama liste=" + l.size() + " ses=" + ses + " klasorler=" + klasorAdlari(lib));
		return (ilk != null) ? ilk : adli;
	}

	/** "Hangi radyolar var": listeden birkaç radyo adı. */
	public static List<String> radyoAdlari(MediaLib lib, int n) {
		List<String> r = new ArrayList<>();
		for (MediaLib.PlayableItem p : liste(lib)) {
			if (videoMu(p)) continue;
			r.add(p.getName());
			if (r.size() >= n) break;
		}
		return r;
	}

	private static boolean radyoYok(List<MediaLib.PlayableItem> l) {
		for (MediaLib.PlayableItem p : l) if (!videoMu(p)) return false;
		return true;
	}

	private static String klasorAdlari(MediaLib lib) {
		try {
			List<MediaLib.Item> kl = bekle(() -> lib.getFolders().<MediaLib.Item>getUnsortedChildren());
			StringBuilder sb = new StringBuilder("[");
			if (kl != null) for (MediaLib.Item i : kl) sb.append(i.getName()).append(", ");
			return sb.append(']').toString();
		} catch (Exception ex) {
			return "? " + ex;
		}
	}

	/** Uzantısız M3U yayınları (radyolar) Fermata'da video sayılır; biz onları ses sayarız. */
	public static boolean videoMu(MediaLib.PlayableItem i) {
		if ((i == null) || !i.isVideo()) return false;
		return !(i.getId().startsWith(me.aap.fermata.media.lib.M3uTrackItem.SCHEME + ":") && i.isStream());
	}

	/** Araca bağlanınca kanal listesini arka planda hazırlar; ilk sesli komut beklemesin. */
	public static void isit(MediaLib lib) {
		if ((lib == null) || ((onbellek != null) && (System.currentTimeMillis() - onbellekZaman < 50 * 60 * 1000))) return;
		new Thread(() -> {
			long t = System.currentTimeMillis();
			synchronized (KanalBulucu.class) {
				unut();
				liste(lib);
			}
			android.util.Log.w("AracTani", "kanal listesi hazir: " + onbellek.size() + " (" + (System.currentTimeMillis() - t) + " ms)");
		}, "AracKanalIsit").start();
	}

	/** Bir sonraki aramada listeyi yeniden topla (yeni IPTV listesi eklenince). */
	public static synchronized void unut() {
		onbellek = null;
	}

	private static List<MediaLib.PlayableItem> liste(MediaLib lib) {
		if ((onbellek != null) && (System.currentTimeMillis() - onbellekZaman < 60 * 60 * 1000)) return onbellek;
		List<MediaLib.PlayableItem> out = new ArrayList<>();
		try {
			// Önce radyolar ve favoriler: TV listesi çok büyük olabilir (10 000+ kanal), sınıra takılmasınlar
			List<MediaLib.Item> kl = bekle(() -> lib.getFolders().<MediaLib.Item>getUnsortedChildren());
			if (kl != null) for (MediaLib.Item i : kl) {
				if (HazirListeler.TURK_RADYOLARI_ADI.equals(i.getName()) || norm(i.getName()).contains("radyo")
						|| norm(i.getName()).contains("radio")) topla(i, out, 0, out.size() + 5000);
			}
			topla(lib.getFavorites(), out, 0, out.size() + 2000);
			@SuppressWarnings("unchecked") MediaLib.Item tv = bekle(() -> (FutureSupplier<MediaLib.Item>) lib.getItem("TV"));
			if (tv != null) topla(tv, out, 0, out.size() + 20000);
		} catch (Exception ex) {
			Log.e(ex, "Kanal listesi toplanamadi");
		}
		// Adlar bir kez sadeleştirilir (norm() pahalı; 20 000 kanalda her aramada yapılınca 10 sn sürüyordu)
		List<String> adlar = new ArrayList<>(out.size());
		for (MediaLib.PlayableItem p : out) adlar.add(norm(p.getName()));
		onbellekAd = adlar;
		onbellek = out;
		onbellekZaman = System.currentTimeMillis();
		return out;
	}

	private static void topla(MediaLib.Item i, List<MediaLib.PlayableItem> out, int d, int sinir) throws Exception {
		if (out.size() >= sinir) return;
		if (i instanceof MediaLib.PlayableItem p) {
			out.add(p);
		} else if ((i instanceof MediaLib.BrowsableItem b) && (d < 4)) {
			List<MediaLib.Item> l = bekle(() -> b.<MediaLib.Item>getUnsortedChildren());
			if (l != null) for (MediaLib.Item c : l) topla(c, out, d + 1, sinir);
		}
	}

	/** Kütüphane işlemleri ana iş parçacığında başlatılır, sonuç burada beklenir. */
	private static <T> T bekle(java.util.concurrent.Callable<FutureSupplier<T>> c) throws Exception {
		java.util.concurrent.FutureTask<FutureSupplier<T>> t = new java.util.concurrent.FutureTask<>(c);
		me.aap.utils.app.App.get().run(t);
		FutureSupplier<T> f = t.get(10, TimeUnit.SECONDS);
		return (f == null) ? null : f.get(30, TimeUnit.SECONDS);
	}

	/** Küçük harf, Türkçe harfler sadeleşmiş, sayı kelimeleri rakam, sadece harf/rakam/boşluk. */
	static String norm(String s) {
		if (s == null) return "";
		String c = s.toLowerCase(TR);
		c = c.replaceAll("\\b(hd|fhd|uhd|4k|sd|tr|türk|turk|canlı|live|\\[.*?]|\\(.*?\\))\\b", " ");
		for (int i = SAYI.length - 1; i >= 0; i--) {
			c = c.replaceAll("\\b" + SAYI[i] + "\\b", String.valueOf(i));
			c = c.replaceAll("\\b" + SAYI_EN[i] + "\\b", String.valueOf(i));
		}
		c = c.replace('ı', 'i').replace('ş', 's').replace('ğ', 'g').replace('ç', 'c').replace('ö', 'o').replace('ü', 'u');
		c = Normalizer.normalize(c, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
		c = c.replaceAll("[^a-z0-9 ]", " ").replaceAll("(\\d)\\s+(?=\\d)", "$1").trim().replaceAll("\\s+", " ");
		return c;
	}

	static double puan(String q, String ad) {
		if (ad.isEmpty()) return 0;
		if (q.equals(ad)) return 1.0;
		String qs = q.replace(" ", ""), as = ad.replace(" ", "");
		if (qs.equals(as)) return 0.98;
		double p = 0;
		// "power" -> "power fm", "trt 1" -> "trt 1 hd": baştan uyuşma güçlü
		if (as.startsWith(qs) && qs.length() >= 3) p = Math.max(p, 0.8 + 0.15 * qs.length() / as.length());
		if (as.contains(qs) && qs.length() >= 4) p = Math.max(p, 0.74 + 0.15 * qs.length() / as.length());
		// Yazım benzerliği (ses tanıma küçük hatalar yapar)
		int mesafe = levenshtein(qs, as);
		p = Math.max(p, 1.0 - (double) mesafe / Math.max(qs.length(), as.length()));
		// Kelime kelime: söylenen her kelime adda varsa
		String[] qk = q.split(" ");
		int var = 0;
		for (String k : qk) if ((" " + ad + " ").contains(" " + k + " ")) var++;
		if (var == qk.length) p = Math.max(p, 0.75 + 0.2 * var / ad.split(" ").length);
		return p;
	}

	private static int levenshtein(String a, String b) {
		int[] o = new int[b.length() + 1], y = new int[b.length() + 1];
		for (int j = 0; j <= b.length(); j++) o[j] = j;
		for (int i = 1; i <= a.length(); i++) {
			y[0] = i;
			for (int j = 1; j <= b.length(); j++) {
				int c = (a.charAt(i - 1) == b.charAt(j - 1)) ? 0 : 1;
				y[j] = Math.min(Math.min(y[j - 1] + 1, o[j] + 1), o[j - 1] + c);
			}
			int[] t = o;
			o = y;
			y = t;
		}
		return o[b.length()];
	}
}
