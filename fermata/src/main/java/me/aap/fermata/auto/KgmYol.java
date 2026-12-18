package me.aap.fermata.auto;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import me.aap.utils.log.Log;

/**
 * Araç Medya: Karayolları'nın trafiğe kapalı ve çalışma yapılan yol listelerinden
 * Bolu'yu ilgilendiren satırları çıkarır (Bolu Dağı Kalkanı ve sabah selamı için).
 */
public final class KgmYol {
	private static final Locale TR = new Locale("tr", "TR");
	private static final String KAPALI = "https://www.turkiye.gov.tr/karayollari-trafige-kapali-yol-sorgulama";
	private static final String CALISMA = "https://www.turkiye.gov.tr/karayollari-calisma-yapilan-yol-sorgulama";
	private static final String YEDEK_KAPALI = "https://www.araclo.com/kgm-yol-durumu/kapali-yollar";
	private static final Pattern SATIR = Pattern.compile("<tr[^>]*>(.*?)</tr>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
	private static final Pattern HUCRE = Pattern.compile("<t[dh][^>]*>(.*?)</t[dh]>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

	private static long sonZaman;
	private static List<String> sonKapali, sonCalisma;
	private static String sonKaynak;

	private KgmYol() {
	}

	/** Eski çağrılar için: Bolu. */
	public static JSONObject bolu() {
		return il("Bolu");
	}

	/**
	 * Verilen ilin trafiğe kapalı ve çalışma yapılan yolları. Arka planda çağrılmalı.
	 * Listeler 10 dakika önbellekte tutulur; il süzgeci her çağrıda uygulanır.
	 */
	public static synchronized JSONObject il(String il) {
		JSONObject o = new JSONObject();
		try {
			long simdi = System.currentTimeMillis();
			if ((sonKapali == null) || (simdi - sonZaman >= 10 * 60 * 1000)) {
				List<String> kapali = satirlar(KAPALI);
				String kaynak = "Karayolları (türkiye.gov.tr)";
				if (kapali == null) {
					kapali = metinSatirlari(YEDEK_KAPALI);
					kaynak = "Karayolları verisi (araclo.com)";
				}
				if (kapali != null) {
					sonKapali = kapali;
					sonCalisma = satirlar(CALISMA);
					sonKaynak = kaynak;
					sonZaman = simdi;
				}
			}
			boolean tamam = sonKapali != null;
			o.put("tamam", tamam);
			o.put("il", il);
			o.put("kaynak", (sonKaynak == null) ? "" : sonKaynak);
			o.put("kapali", new JSONArray(suz(sonKapali, il)));
			o.put("calisma", new JSONArray(suz(sonCalisma, il)));
			o.put("zaman", sonZaman);
		} catch (Exception ex) {
			Log.e(ex, "KGM");
		}
		return o;
	}

	/** Safranbolu, Tirebolu, Gelibolu gibi adlar Bolu sayılmasın: il adı tek kelime olarak aranır. */
	private static List<String> suz(List<String> l, String il) {
		List<String> out = new ArrayList<>();
		if ((l == null) || (il == null) || il.trim().isEmpty()) return out;
		Pattern p = Pattern.compile("(?<![\\p{L}])" + Pattern.quote(il.trim().toUpperCase(TR)) + "(?![\\p{L}])");
		for (String s : l) {
			if (p.matcher(s.toUpperCase(TR)).find() && (out.size() < 15)) out.add(s);
		}
		return out;
	}

	/** Konumdan il adı (telefonun kendi adres çözücüsüyle). Bulamazsa null. */
	@SuppressWarnings("deprecation")
	public static String konumIli(android.content.Context ctx, double lat, double lon) {
		try {
			android.location.Geocoder g = new android.location.Geocoder(ctx, TR);
			List<android.location.Address> l = g.getFromLocation(lat, lon, 1);
			if ((l == null) || l.isEmpty()) return null;
			String il = l.get(0).getAdminArea();
			if (il == null) return null;
			return il.replaceAll("(?i)\\s*(ili|province)$", "").trim();
		} catch (Exception ex) {
			return null;
		}
	}

	private static String indir(String adres) {
		try {
			HttpURLConnection c = (HttpURLConnection) new URL(adres).openConnection();
			c.setConnectTimeout(8000);
			c.setReadTimeout(10000);
			c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AracMedya");
			c.setRequestProperty("Accept-Language", "tr-TR,tr");
			if (c.getResponseCode() != 200) return null;
			try (InputStream in = c.getInputStream()) {
				ByteArrayOutputStream b = new ByteArrayOutputStream();
				byte[] buf = new byte[8192];
				for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
				return b.toString("UTF-8");
			}
		} catch (Exception ex) {
			Log.d("KGM indirilemedi: ", adres, " ", ex);
			return null;
		}
	}

	/** Tablo satırlarını "hücre · hücre · hücre" metnine çevirir. Tablo yoksa null. */
	private static List<String> satirlar(String adres) {
		String h = indir(adres);
		if (h == null) return null;
		List<String> out = new ArrayList<>();
		Matcher m = SATIR.matcher(h);
		while (m.find()) {
			Matcher c = HUCRE.matcher(m.group(1));
			StringBuilder sb = new StringBuilder();
			while (c.find()) {
				String t = temiz(c.group(1));
				if (t.isEmpty()) continue;
				if (sb.length() > 0) sb.append(" · ");
				sb.append(t);
			}
			if (sb.length() > 0) out.add(sb.toString());
		}
		return out.isEmpty() ? null : out;
	}

	/** Tablosu olmayan sayfalarda: düz metni satırlara böler. */
	private static List<String> metinSatirlari(String adres) {
		String h = indir(adres);
		if (h == null) return null;
		h = h.replaceAll("(?is)<script.*?</script>", " ").replaceAll("(?is)<style.*?</style>", " ")
				.replaceAll("(?i)<(br|/p|/div|/li|/tr|/h\\d)[^>]*>", "\n");
		List<String> out = new ArrayList<>();
		for (String s : temiz2(h).split("\n")) {
			s = s.trim();
			if (s.length() > 8) out.add(s);
		}
		return out.isEmpty() ? null : out;
	}

	private static String temiz(String s) {
		return temiz2(s).replaceAll("\\s+", " ").trim();
	}

	private static String temiz2(String s) {
		return s.replaceAll("<[^>]+>", " ").replace("&nbsp;", " ").replace("&amp;", "&")
				.replace("&#39;", "'").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">")
				.replaceAll("[ \\t\\x0B\\f\\r]+", " ");
	}
}
