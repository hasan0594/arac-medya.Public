package me.aap.fermata.vfs.m3u;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import me.aap.utils.app.App;
import me.aap.utils.async.FutureSupplier;
import me.aap.utils.log.Log;

/**
 * Araç Medya: uygulamaya hazır eklenen M3U listeleri (ör. Türk radyoları).
 */
public final class HazirListeler {
	public static final String TURK_RADYOLARI_ADI = "Türk Radyoları";
	private static final String[] RADYO_SUNUCULARI = {
			"https://de1.api.radio-browser.info", "https://de2.api.radio-browser.info",
			"https://fi1.api.radio-browser.info", "https://all.api.radio-browser.info"};
	private static final String RADYO_SORGU =
			"/json/stations/search?countrycode=TR&order=votes&reverse=true&hidebroken=true&limit=200";
	private static final int RADYO_SAYISI = 150;

	private HazirListeler() {
	}

	/**
	 * Türk radyolarının yazılacağı yerel M3U dosyası.
	 */
	public static File radyoDosyasi() {
		return new File(App.get().getFilesDir(), "turk-radyolari.m3u");
	}

	/**
	 * radio-browser.info'dan Türk istasyonlarını indirir ve logolu, numarasız bir M3U dosyası
	 * yazar: her istasyonun alt satırında tür (ör. "Pop, Haber") ve şehir görünür.
	 */
	public static FutureSupplier<File> radyoDosyasiHazirla() {
		return App.get().execute(() -> {
			String json = null;
			IOException son = null;
			for (String s : RADYO_SUNUCULARI) {
				try {
					json = indir(s + RADYO_SORGU);
					break;
				} catch (IOException ex) {
					son = ex;
				}
			}
			if (json == null) throw (son != null) ? son : new IOException("Radyo listesi alinamadi");

			JSONArray arr = new JSONArray(json);
			StringBuilder sb = new StringBuilder(64 * 1024);
			sb.append("#EXTM3U\n#PLAYLIST:").append(TURK_RADYOLARI_ADI).append('\n');
			Set<String> gorulen = new HashSet<>();
			int sayi = 0;

			for (int i = 0; (i < arr.length()) && (sayi < RADYO_SAYISI); i++) {
				JSONObject o = arr.optJSONObject(i);
				if (o == null) continue;
				String ad = temizle(o.optString("name"));
				String url = o.optString("url_resolved", "").trim();
				if (url.isEmpty()) url = o.optString("url", "").trim();
				if (ad.isEmpty() || url.isEmpty() || url.contains("\n")) continue;
				if (!gorulen.add(ad.toLowerCase(Locale.ROOT))) continue;

				// Logo adresi olduğu gibi kalır (uygulama http'ye izin veriyor; https'e çevirmek çoğunu bozuyordu).
				// Logo yoksa istasyonun sitesinin simgesi kullanılır.
				String logo = o.optString("favicon", "").trim();
				String site = o.optString("homepage", "").trim();
				if (!logo.startsWith("http") && site.startsWith("http") && (site.indexOf('"') < 0)) {
					try {
						logo = "https://www.google.com/s2/favicons?sz=128&domain_url="
								+ java.net.URLEncoder.encode(site, "UTF-8");
					} catch (Exception ignore) {
					}
				}
				String sehir = temizle(o.optString("state"));
				String tur = turler(o.optString("tags"));

				sb.append("#EXTINF:-1");
				if (logo.startsWith("http") && (logo.indexOf('"') < 0)) {
					sb.append(" tvg-logo=\"").append(logo).append('"');
				}
				sb.append(',').append(ad).append('\n');
				if (!tur.isEmpty()) sb.append("#EXTALB:").append(tur).append('\n');
				if (!sehir.isEmpty()) sb.append("#EXTART:").append(sehir).append('\n');
				sb.append(url).append('\n');
				sayi++;
			}

			if (sayi == 0) throw new IOException("Radyo listesi bos");
			File f = radyoDosyasi();
			File tmp = new File(f.getPath() + ".tmp");
			try (OutputStream out = new FileOutputStream(tmp)) {
				out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
			}
			if (!tmp.renameTo(f)) throw new IOException("Dosya yazilamadi: " + f);
			Log.i("Turk radyolari yazildi: ", sayi, " istasyon");
			return f;
		});
	}

	/**
	 * Verilen adresteki (ya da yerel yoldaki) M3U listesini bir klasör kaynağı olarak hazırlar.
	 * Başarısız olursa boş (null) sonuç döner ve yarım kalan kayıt silinir.
	 */
	public static FutureSupplier<M3uFile> ekle(String name, String url, boolean video) {
		M3uFileSystem fs = M3uFileSystem.getInstance();
		M3uFile f = fs.newFile();
		f.setName(name);
		f.setUrl(url);
		f.setVideo(video);
		f.setMaxAge(M3uFile.M3U_FILE_AGE);
		return fs.load(f).onCompletion((r, err) -> {
			if (r == null) {
				if (err != null) Log.e(err, "Hazir liste yuklenemedi: ", url);
				M3uFileSystemProvider.removePlaylist(f);
			}
		});
	}

	private static String indir(String adres) throws IOException {
		HttpURLConnection c = (HttpURLConnection) new URL(adres).openConnection();
		c.setConnectTimeout(15000);
		c.setReadTimeout(20000);
		c.setRequestProperty("User-Agent", "AracMedya/1.4");
		try {
			if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
			try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
				byte[] buf = new byte[8192];
				for (int n; (n = in.read(buf)) != -1; ) out.write(buf, 0, n);
				return out.toString("UTF-8");
			}
		} finally {
			c.disconnect();
		}
	}

	private static String temizle(String s) {
		if (s == null) return "";
		return s.replace('\n', ' ').replace('\r', ' ').replace(',', ' ').trim().replaceAll("\\s+", " ");
	}

	/**
	 * "pop,news,turkish music" -> "Pop, Haber" (en fazla iki tür, Türkçe).
	 */
	private static String turler(String tags) {
		if ((tags == null) || tags.trim().isEmpty()) return "";
		StringBuilder sb = new StringBuilder();
		Set<String> eklenen = new HashSet<>();
		for (String t : tags.split(",")) {
			String tr = turTr(t.trim().toLowerCase(Locale.ROOT));
			if (tr.isEmpty() || !eklenen.add(tr)) continue;
			if (sb.length() > 0) sb.append(", ");
			sb.append(tr);
			if (eklenen.size() == 2) break;
		}
		return sb.toString();
	}

	private static String turTr(String t) {
		switch (t) {
			case "": case "turkey": case "turkish": case "türkiye": case "turkiye": case "tr": case "radio":
			case "radyo": case "fm": case "online": case "internet":
				return "";
			case "pop": case "türkçe pop": case "turkish pop": case "turkce pop":
				return "Pop";
			case "rock": case "türkçe rock": case "turkish rock":
				return "Rock";
			case "news": case "haber": case "news talk": case "talk":
				return "Haber";
			case "arabesk": case "arabesque":
				return "Arabesk";
			case "folk": case "türk halk müziği": case "halk müziği": case "türkü": case "turku": case "turkish folk":
				return "Türkü";
			case "classical": case "klasik":
				return "Klasik";
			case "türk sanat müziği": case "sanat müziği": case "tsm": case "turkish classical":
				return "Sanat";
			case "jazz": case "caz":
				return "Caz";
			case "religious": case "religion": case "islamic": case "dini": case "islam":
				return "Dini";
			case "sport": case "sports": case "spor":
				return "Spor";
			case "dance": case "electronic": case "edm": case "house":
				return "Dans";
			case "hits": case "top 40": case "top40": case "hit":
				return "Hit";
			case "slow": case "love songs": case "romantic":
				return "Slow";
			case "90s": case "90'lar": case "nostalji": case "oldies": case "nostalgia":
				return "Nostalji";
			case "rap": case "hip hop": case "hip-hop":
				return "Rap";
			default:
				if (t.length() > 18) return "";
				return t.substring(0, 1).toUpperCase(new Locale("tr")) + t.substring(1);
		}
	}
}
