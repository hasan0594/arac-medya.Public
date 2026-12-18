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

	private static final Pattern BOLU = Pattern.compile("(?<![\\p{L}])BOLU(?![\\p{L}])");

	private static long sonZaman;
	private static JSONObject sonSonuc;

	private KgmYol() {
	}

	/** Arka planda çağrılmalı. 10 dakika önbellekli. */
	public static synchronized JSONObject bolu() {
		long simdi = System.currentTimeMillis();
		if ((sonSonuc != null) && (simdi - sonZaman < 10 * 60 * 1000)) return sonSonuc;
		JSONObject o = new JSONObject();
		try {
			List<String> kapali = satirlar(KAPALI);
			String kaynak = "Karayolları (türkiye.gov.tr)";
			boolean tamam = kapali != null;
			if (kapali == null) {
				kapali = metinSatirlari(YEDEK_KAPALI);
				kaynak = "Karayolları verisi (araclo.com)";
				tamam = kapali != null;
			}
			List<String> calisma = satirlar(CALISMA);
			o.put("tamam", tamam);
			o.put("kaynak", kaynak);
			o.put("kapali", new JSONArray(boluSuz(kapali)));
			o.put("calisma", new JSONArray(boluSuz(calisma)));
			o.put("zaman", simdi);
			if (tamam) {
				sonZaman = simdi;
				sonSonuc = o;
			}
		} catch (Exception ex) {
			Log.e(ex, "KGM");
		}
		return o;
	}

	private static List<String> boluSuz(List<String> l) {
		List<String> out = new ArrayList<>();
		if (l == null) return out;
		for (String s : l) {
			// Safranbolu, Tirebolu, Gelibolu gibi adlar sayılmasın: sadece tek kelime olarak BOLU
			if (BOLU.matcher(s.toUpperCase(TR)).find() && (out.size() < 12)) out.add(s);
		}
		return out;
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
