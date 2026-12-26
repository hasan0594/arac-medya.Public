package me.aap.fermata.auto;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;
import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;
import org.schabi.newpipe.extractor.localization.ContentCountry;
import org.schabi.newpipe.extractor.localization.Localization;
import org.schabi.newpipe.extractor.search.SearchExtractor;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import me.aap.utils.log.Log;

/**
 * Araç Medya: kendi YouTube oynatıcımız. Arama ve yayın adresleri NewPipe Extractor ile alınır,
 * videolar Fermata'nın oynatıcısında (M3U listesi üzerinden) çalar.
 */
public final class YtKaynak {
	/** M3U'da videoyu temsil eden sahte adres: https://aracyt.invalid/v/VIDEO_ID.mp4 */
	public static final String SAHTE_HOST = "aracyt.invalid";
	public static final String KLASOR = "youtube";
	public static final String LISTE_ADI = "YouTube.m3u";
	private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0";
	private static final long ADRES_OMRU = 4L * 60 * 60 * 1000; // YouTube adresleri ~6 saat geçerli
	private static final Map<String, Object[]> adresler = new ConcurrentHashMap<>();
	/** Video süreleri (ms); YouTube öğeleri "akış" sayıldığından oynatıcı süreyi 0 bildiriyor. */
	private static final Map<String, Long> sureler = new ConcurrentHashMap<>();

	/** Çalan YouTube öğesinin süresi (ms), bilinmiyorsa 0. */
	public static long sure(me.aap.fermata.media.lib.MediaLib.PlayableItem i) {
		try {
			String id = sahteId(i.getResource().getRid().toAndroidUri());
			Long d = (id == null) ? null : sureler.get(id);
			return (d == null) ? 0 : d;
		} catch (Throwable e) {
			return 0;
		}
	}
	private static boolean hazir;

	private YtKaynak() {
	}

	private static synchronized void baslat() {
		if (hazir) return;
		NewPipe.init(new Indirici(), new Localization("tr", "TR"), new ContentCountry("TR"));
		hazir = true;
	}

	/** Arama: [{id, ad, kanal, sure, izlenme, resim, canli, tarih}] */
	public static JSONArray ara(String q) throws Exception {
		baslat();
		SearchExtractor ex = ServiceList.YouTube.getSearchExtractor(q,
				Collections.singletonList(YoutubeSearchQueryHandlerFactory.VIDEOS), "");
		ex.fetchPage();
		JSONArray out = new JSONArray();
		for (InfoItem i : ex.getInitialPage().getItems()) {
			if (!(i instanceof StreamInfoItem s)) continue;
			if (s.isShortFormContent()) continue; // Shorts dik ekran, arabada kötü durur
			String id = videoId(s.getUrl());
			if (id == null) continue;
			JSONObject o = new JSONObject();
			o.put("id", id);
			o.put("ad", s.getName());
			o.put("kanal", s.getUploaderName());
			o.put("sure", s.getDuration());
			o.put("izlenme", s.getViewCount());
			o.put("canli", (s.getStreamType() == StreamType.LIVE_STREAM));
			o.put("tarih", s.getTextualUploadDate());
			o.put("resim", resim(s.getThumbnails(), id));
			out.put(o);
		}
		return out;
	}

	public static JSONArray oneriler(String q) {
		JSONArray out = new JSONArray();
		try {
			baslat();
			for (String s : ServiceList.YouTube.getSuggestionExtractor().suggestionList(q)) out.put(s);
		} catch (Throwable err) {
			Log.d(err, "YouTube onerileri alinamadi");
		}
		return out;
	}

	/** Oynatılabilir adres (arabaya uygun en iyi sesli+görüntülü yayın; canlıysa HLS). Arka planda çağrılmalı. */
	/** YouTube ayarları (arac_yt): kalite (en yüksek satır sayısı), hiz (x100), sonraki (bitince ilgili video). */
	public static android.content.SharedPreferences ayarlar(Context c) {
		return c.getSharedPreferences("arac_yt", Context.MODE_PRIVATE);
	}

	private static int kaliteSiniri() {
		try {
			return ayarlar(me.aap.fermata.FermataApplication.get()).getInt("kalite", 720);
		} catch (Throwable e) {
			return 720;
		}
	}

	/** Bitince oynatılacak ilgili video: [{id, ad, ...}] içinden geçmişte son izlenenlerde olmayan ilki. */
	@Nullable
	public static JSONObject sonraki(Context c, String id) {
		try {
			baslat();
			StreamInfo info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=" + id);
			JSONArray g = gecmis(c);
			java.util.Set<String> izlenen = new java.util.HashSet<>();
			for (int i = 0; i < Math.min(15, g.length()); i++) izlenen.add(g.optJSONObject(i).optString("id"));
			for (InfoItem i : info.getRelatedItems()) {
				if (!(i instanceof StreamInfoItem s)) continue;
				if (s.isShortFormContent() || (s.getStreamType() == StreamType.LIVE_STREAM)) continue;
				String vid = videoId(s.getUrl());
				if ((vid == null) || izlenen.contains(vid)) continue;
				JSONObject o = new JSONObject();
				o.put("id", vid);
				o.put("ad", s.getName());
				o.put("kanal", s.getUploaderName());
				o.put("sure", s.getDuration());
				o.put("resim", resim(s.getThumbnails(), vid));
				return o;
			}
		} catch (Throwable err) {
			Log.d(err, "Sonraki video bulunamadi");
		}
		return null;
	}

	/** Geçilen videolar (en son en üstte): "önceki" tuşu bunlara geri döner. */
	private static final java.util.ArrayDeque<String> GERI = new java.util.ArrayDeque<>();

	public static synchronized void geriyeEkle(String id) {
		if ((id == null) || id.equals(GERI.peekFirst())) return;
		GERI.addFirst(id);
		while (GERI.size() > 30) GERI.removeLast();
	}

	/** "Önceki" tuşu: en son geçilen video; yoksa geçmişte bundan önce izlenen. Arka planda çağrılmalı. */
	@Nullable
	public static JSONObject onceki(Context c, String id) {
		JSONArray g = gecmis(c);
		String hedef = null;
		synchronized (YtKaynak.class) {
			while (!GERI.isEmpty()) {
				String x = GERI.removeFirst();
				if (!x.equals(id)) {
					hedef = x;
					break;
				}
			}
		}
		if (hedef == null) {
			for (int n = 0; n < g.length() - 1; n++) {
				JSONObject o = g.optJSONObject(n);
				if ((o != null) && id.equals(o.optString("id"))) {
					JSONObject x = g.optJSONObject(n + 1);
					return x;
				}
			}
			return null;
		}
		for (int n = 0; n < g.length(); n++) {
			JSONObject o = g.optJSONObject(n);
			if ((o != null) && hedef.equals(o.optString("id"))) return o;
		}
		try {
			return new JSONObject().put("id", hedef).put("ad", "YouTube");
		} catch (Exception e) {
			return null;
		}
	}

	/** Bitince sonraki videoyu oynatan köprü (web eklentisi ayarlar). */
	public static volatile java.util.function.Consumer<JSONObject> oynatici;

	/** Adres önbellekte ve taze mi? */
	public static boolean hazir(String id) {
		Object[] c = adresler.get(id + "|" + kaliteSiniri());
		return (c != null) && (System.currentTimeMillis() - (long) c[1] < ADRES_OMRU);
	}

	public static String cozumle(String id) throws Exception {
		int sinir = kaliteSiniri();
		Object[] c = adresler.get(id + "|" + sinir);
		if ((c != null) && (System.currentTimeMillis() - (long) c[1] < ADRES_OMRU)) return (String) c[0];
		baslat();
		StreamInfo info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=" + id);
		String adres = null;
		boolean canli = (info.getStreamType() == StreamType.LIVE_STREAM) || (info.getStreamType() == StreamType.AUDIO_LIVE_STREAM);
		if (!canli && (info.getDuration() > 0)) sureler.put(id, info.getDuration() * 1000L);
		if (canli && (info.getHlsUrl() != null) && !info.getHlsUrl().isEmpty()) adres = info.getHlsUrl();
		if (adres == null) {
			// Ses ve görüntüsü tek dosyada olan yayınlar: ayardaki kaliteye kadar, mp4 öncelikli
			VideoStream en = null;
			for (VideoStream v : info.getVideoStreams()) {
				if (v.isVideoOnly() || !v.isUrl()) continue;
				int h = v.getHeight();
				if (h > sinir) continue;
				if ((en == null) || (h > en.getHeight()) || ((h == en.getHeight()) && "mp4".equalsIgnoreCase(String.valueOf(v.getFormat())))) en = v;
			}
			if (en != null) adres = en.getContent();
		}
		if ((adres == null) && (info.getHlsUrl() != null) && !info.getHlsUrl().isEmpty()) adres = info.getHlsUrl();
		if (adres == null) throw new Exception("Bu video oynatılamıyor");
		adresler.put(id + "|" + sinir, new Object[]{adres, System.currentTimeMillis()});
		return adres;
	}

	/** Paylaşılan videonun bilgisi: {id, ad, kanal, resim, sure}. Adresi de önbelleğe alır. */
	public static JSONObject bilgi(String id) throws Exception {
		baslat();
		StreamInfo info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=" + id);
		JSONObject o = new JSONObject().put("id", id).put("ad", info.getName()).put("kanal", info.getUploaderName());
		if (info.getDuration() > 0) o.put("sure", info.getDuration());
		String r = resim(info.getThumbnails(), id);
		if (r != null) o.put("resim", r);
		try {
			cozumle(id);
		} catch (Exception ignore) {
		}
		return o;
	}

	/** Metin içindeki YouTube bağlantısından video numarası (youtu.be, watch?v=, shorts, live, embed). */
	@Nullable
	public static String metindenId(String metin) {
		if (metin == null) return null;
		java.util.regex.Matcher m = java.util.regex.Pattern
				.compile("(?:youtu\\.be/|[?&]v=|/shorts/|/live/|/embed/)([A-Za-z0-9_-]{11})").matcher(metin);
		return m.find() ? m.group(1) : null;
	}

	/** M3U'daki sahte adresi gerçek yayın adresine çevirir (bilinmiyorsa null). */
	@Nullable
	public static Uri konum(Uri sahte) {
		String id = sahteId(sahte);
		if (id == null) return null;
		Object[] c = adresler.get(id + "|" + kaliteSiniri());
		if ((c == null) || (System.currentTimeMillis() - (long) c[1] >= ADRES_OMRU)) {
			// Ana iş parçacığında değilsek (ör. kaldığı yerden başlarken) hemen çözmeyi dene
			if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
				try {
					return Uri.parse(cozumle(id));
				} catch (Exception err) {
					Log.e(err, "YouTube adresi cozulemedi: ", id);
				}
			}
			return null;
		}
		return Uri.parse((String) c[0]);
	}

	/** Çalınacak öğe bizim YouTube listemizden mi? */
	public static boolean ytMi(me.aap.fermata.media.lib.MediaLib.PlayableItem i) {
		try {
			return SAHTE_HOST.equals(i.getResource().getRid().toAndroidUri().getHost());
		} catch (Throwable e) {
			return false;
		}
	}

	@Nullable
	public static String sahteId(Uri u) {
		if ((u == null) || !SAHTE_HOST.equals(u.getHost())) return null;
		String s = u.getLastPathSegment();
		if (s == null) return null;
		return s.endsWith(".mp4") ? s.substring(0, s.length() - 4) : s;
	}

	public static File klasor(Context c) {
		File d = new File(c.getFilesDir(), KLASOR);
		//noinspection ResultOfMethodCallIgnored
		d.mkdirs();
		return d;
	}

	public static File liste(Context c) {
		return new File(klasor(c), LISTE_ADI);
	}

	/** İzlenenler (en yeni başta, en fazla 60): listeyi okur. */
	public static JSONArray gecmis(Context c) {
		try {
			File f = new File(klasor(c), "gecmis.json");
			if (!f.isFile()) return new JSONArray();
			try (InputStream in = new java.io.FileInputStream(f)) {
				return new JSONArray(oku(in));
			}
		} catch (Exception err) {
			return new JSONArray();
		}
	}

	/** Geçmişteki videonun kanal adı (yoksa boş). */
	public static String kanal(Context c, me.aap.fermata.media.lib.MediaLib.PlayableItem i) {
		try {
			String id = sahteId(i.getResource().getRid().toAndroidUri());
			if (id == null) return "";
			JSONArray g = gecmis(c);
			for (int n = 0; n < g.length(); n++) {
				JSONObject o = g.optJSONObject(n);
				if ((o != null) && id.equals(o.optString("id"))) return o.optString("kanal");
			}
		} catch (Exception ignore) {}
		return "";
	}

	/** Videoyu geçmişin başına ekler ve M3U listesini yeniden yazar. */
	public static synchronized void gecmiseEkle(Context c, JSONObject v) throws Exception {
		JSONArray eski = gecmis(c), yeni = new JSONArray();
		yeni.put(v);
		for (int i = 0; (i < eski.length()) && (yeni.length() < 60); i++) {
			JSONObject o = eski.optJSONObject(i);
			if ((o != null) && !v.optString("id").equals(o.optString("id"))) yeni.put(o);
		}
		yaz(new File(klasor(c), "gecmis.json"), yeni.toString());
		StringBuilder sb = new StringBuilder("#EXTM3U\n#PLAYLIST:YouTube\n");
		for (int i = 0; i < yeni.length(); i++) {
			JSONObject o = yeni.getJSONObject(i);
			String ad = o.optString("ad").replace('\n', ' ').replace(',', '‚');
			sb.append("#EXTINF:").append(Math.max(-1, o.optLong("sure", -1)));
			String r = o.optString("resim");
			if (r.startsWith("http") && (r.indexOf('"') < 0)) sb.append(" tvg-logo=\"").append(r).append('"');
			sb.append(',').append(ad).append('\n');
			String k = o.optString("kanal");
			if (!k.isEmpty()) sb.append("#EXTART:").append(k.replace('\n', ' ')).append('\n');
			sb.append("https://").append(SAHTE_HOST).append("/v/").append(o.optString("id")).append(".mp4\n");
		}
		yaz(liste(c), sb.toString());
	}

	private static void yaz(File f, String s) throws Exception {
		File tmp = new File(f.getPath() + ".tmp");
		try (OutputStream out = new FileOutputStream(tmp)) {
			out.write(s.getBytes(StandardCharsets.UTF_8));
		}
		if (!tmp.renameTo(f)) throw new Exception("Dosya yazilamadi: " + f);
	}

	@Nullable
	static String videoId(String url) {
		if (url == null) return null;
		Uri u = Uri.parse(url);
		String v = u.getQueryParameter("v");
		if (v != null) return v;
		if ("youtu.be".equals(u.getHost())) return u.getLastPathSegment();
		return null;
	}

	private static String resim(List<Image> l, String id) {
		String en = null;
		int enW = 0;
		for (Image i : l) {
			int w = i.getWidth();
			if ((en == null) || ((w > enW) && (w <= 720))) {
				en = i.getUrl();
				enW = w;
			}
		}
		return (en != null) ? en : "https://i.ytimg.com/vi/" + id + "/hqdefault.jpg";
	}

	private static String oku(InputStream in) throws java.io.IOException {
		ByteArrayOutputStream b = new ByteArrayOutputStream();
		byte[] buf = new byte[16384];
		for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
		return b.toString("UTF-8");
	}

	/** NewPipe'ın internete erişimi: düz HttpURLConnection. */
	private static final class Indirici extends Downloader {
		@Override
		public Response execute(Request r) throws java.io.IOException, ReCaptchaException {
			HttpURLConnection c = (HttpURLConnection) new URL(r.url()).openConnection();
			c.setConnectTimeout(15000);
			c.setReadTimeout(30000);
			c.setRequestMethod(r.httpMethod());
			c.setRequestProperty("User-Agent", UA);
			for (Map.Entry<String, List<String>> e : r.headers().entrySet()) {
				c.setRequestProperty(e.getKey(), String.join(",", e.getValue()));
			}
			byte[] veri = r.dataToSend();
			if (veri != null) {
				c.setDoOutput(true);
				try (OutputStream out = c.getOutputStream()) {
					out.write(veri);
				}
			}
			int kod = c.getResponseCode();
			if (kod == 429) throw new ReCaptchaException("YouTube çok fazla istek dedi", r.url());
			String govde;
			try (InputStream in = (kod >= 400) ? c.getErrorStream() : c.getInputStream()) {
				govde = (in == null) ? "" : oku(in);
			}
			Map<String, List<String>> bas = new java.util.HashMap<>();
			for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet()) {
				if (e.getKey() != null) bas.put(e.getKey(), e.getValue());
			}
			return new Response(kod, c.getResponseMessage(), bas, govde, c.getURL().toString());
		}
	}
}
