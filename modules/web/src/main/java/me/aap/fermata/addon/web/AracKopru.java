package me.aap.fermata.addon.web;

import android.content.Context;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import android.content.Intent;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import me.aap.fermata.media.lib.M3uTrackItem;
import me.aap.utils.async.FutureSupplier;

import me.aap.fermata.R;
import me.aap.fermata.media.lib.MediaLib;
import me.aap.fermata.media.service.FermataServiceUiBinder;
import me.aap.fermata.media.service.MediaSessionCallback;
import me.aap.fermata.media.service.SikAcilanlar;
import me.aap.fermata.ui.activity.MainActivityDelegate;
import me.aap.fermata.ui.fragment.MediaLibFragment;
import me.aap.fermata.vfs.m3u.HazirListeler;
import me.aap.utils.app.App;
import me.aap.utils.log.Log;
import me.aap.utils.ui.fragment.ActivityFragment;

/**
 * Araç Medya: ana ekrandaki ve Araç sayfasındaki kutuların uygulama bölümlerini açması için
 * JavaScript köprüsü. Sayfada "AracMedya.ac('tv', '')" gibi çağrılır.
 */
class AracKopru {
	private final Context ctx;
	private final WebView web;
	private volatile boolean araba;

	/* Güvenlik: köprü yalnızca uygulamanın kendi sayfalarında (appassets) çalışır. */
	/* Değer WebView'i tutmamalı: yoksa WeakHashMap anahtarı hiç silinmez ve her WebView bellekte kalır. */
	private static final java.util.Map<WebView, java.util.concurrent.atomic.AtomicBoolean> KOPRULER =
			java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
	private final java.util.concurrent.atomic.AtomicBoolean yerel = new java.util.concurrent.atomic.AtomicBoolean(true);

	/* Açık tüm köprüler; sesli komut / paylaşım videoyu araba ekranındakine (yoksa en yenisine) gönderir. */
	private static final java.util.List<java.lang.ref.WeakReference<AracKopru>> HEPSI = new java.util.ArrayList<>();
	private static final java.util.function.Consumer<JSONObject> OYNATICI = v -> {
		AracKopru k = null;
		int enIyi = -1;
		synchronized (HEPSI) {
			for (java.lang.ref.WeakReference<AracKopru> r : HEPSI) {
				AracKopru b = r.get();
				if ((b == null) || !b.yerel.get()) continue;
				int puan = ((b.araba || arabada(b.ctx)) ? 2 : 0) + (b.web.isAttachedToWindow() ? 1 : 0);
				if (puan >= enIyi) {
					enIyi = puan;
					k = b;
				}
			}
		}
		android.util.Log.w("AracTani", "yt oynatici: " + ((k == null) ? "yok" : (enIyi >= 2) ? "araba" : "telefon")
				+ " -> " + v.optString("ad"));
		if (k != null) k.ytCalIc(v.toString(), null);
	};

	private static boolean arabada(Context c) {
		for (int i = 0; (c != null) && (i < 8); i++) {
			if (c instanceof me.aap.fermata.ui.activity.FermataActivity f) return f.isCarActivity();
			if (!(c instanceof android.content.ContextWrapper w)) break;
			c = w.getBaseContext();
		}
		return false;
	}

	static boolean yerelAdres(String u) {
		return (u != null) && u.startsWith("https://appassets.androidplatform.net/");
	}

	/** WebViewClient.onPageStarted'dan çağrılır. */
	static void sayfaBasladi(WebView v, String url) {
		java.util.concurrent.atomic.AtomicBoolean k = KOPRULER.get(v);
		if (k != null) k.set(yerelAdres(url));
	}

	private boolean izin() {
		boolean y = yerel.get();
		if (!y) Log.w("AracMedya koprusu dis sayfada engellendi");
		return y;
	}

	AracKopru(Context ctx, WebView web) {
		KOPRULER.put(web, yerel);
		// Bölünmüş ekrandaki ⌨ düğmesi ana sayfada Araç Medya klavyesini gizli ekran için açar
		if (web instanceof FermataWebView) {
			java.lang.ref.WeakReference<WebView> wr = new java.lang.ref.WeakReference<>(web);
			me.aap.fermata.auto.SanalEkran.klavyeAcDinleyici = () -> {
				WebView w = wr.get();
				if (w != null) w.post(() -> w.evaluateJavascript("window.aracKlavye&&aracKlavye.ac('gizli')", null));
			};
		}
		this.ctx = ctx;
		this.web = web;
		try {
			MainActivityDelegate.getActivityDelegate(ctx).onSuccess(a -> araba = a.isCarActivity());
		} catch (Throwable ignore) {
		}
		synchronized (HEPSI) {
			HEPSI.removeIf(r -> r.get() == null);
			HEPSI.add(new java.lang.ref.WeakReference<>(this));
			gorselBagla();
		}
		me.aap.fermata.auto.YtKaynak.oynatici = OYNATICI;
		ArkaKoltuk.ayaraGore(ctx);
	}

	/** Arka koltuk ekranı: {"acik","adresler":[..],"kod"} */
	@JavascriptInterface
	public String arkaDurum() {
		if (!izin()) return null;
		try {
			return new JSONObject().put("acik", ArkaKoltuk.acik()).put("adresler", ArkaKoltuk.adresler())
					.put("kod", ArkaKoltuk.kod(ctx)).toString();
		} catch (Exception ex) {
			return "{}";
		}
	}

	@JavascriptInterface
	public void arkaAyarla(boolean acik) {
		if (!izin()) return;
		ctx.getSharedPreferences("arac_kilit", Context.MODE_PRIVATE).edit().putBoolean("arkaKoltuk", acik).apply();
		if (acik) ArkaKoltuk.baslat(ctx);
		else ArkaKoltuk.durdur();
	}

	/** Ana iş parçacığında bir FutureSupplier başlatır ve sonucunu bekler (arka planda çağrılır). */
	static <T> T bekle(Callable<FutureSupplier<T>> c, int sn) throws Exception {
		FutureTask<FutureSupplier<T>> t = new FutureTask<>(c);
		App.get().run(t);
		FutureSupplier<T> f = t.get(10, TimeUnit.SECONDS);
		return (f == null) ? null : f.get(sn, TimeUnit.SECONDS);
	}

	/** Asistanın konuşma görselini açık olan tüm sayfalara iletir (sayfa yalnızca en üstte gösterir). */
	private static long sonSeviye;

	private static void gorselBagla() {
		me.aap.fermata.auto.Asistan.gorselDinleyici = (d, m) -> {
			String j = "{\"d\":" + JSONObject.quote(d) + ",\"m\":" + JSONObject.quote(m) + "}";
			for (AracKopru k : hepsi()) k.js("window.asistanGorsel&&asistanGorsel(" + j + ")");
		};
		me.aap.fermata.auto.Asistan.seviyeDinleyici = v -> {
			long t = android.os.SystemClock.uptimeMillis();
			if (t - sonSeviye < 45) return;
			sonSeviye = t;
			String j = String.format(java.util.Locale.US, "window.asistanSeviye&&asistanSeviye(%.2f)", v);
			for (AracKopru k : hepsi()) k.js(j);
		};
	}

	private static java.util.List<AracKopru> hepsi() {
		java.util.List<AracKopru> l = new java.util.ArrayList<>();
		synchronized (HEPSI) {
			for (java.lang.ref.WeakReference<AracKopru> r : HEPSI) {
				AracKopru k = r.get();
				if (k != null) l.add(k);
			}
		}
		return l;
	}

	private void js(String kod) {
		web.post(() -> web.evaluateJavascript(kod, null));
	}

	private void cevap(String cb, String json) {
		if ((cb == null) || !cb.matches("[A-Za-z_][A-Za-z0-9_]*")) return;
		// Yan yana görünümde istek iframe'deki sayfadan gelmiş olabilir: cevap onlara da iletilir
		web.post(() -> web.evaluateJavascript("(function(d){if(window." + cb + ")window." + cb + "(d);" +
				"document.querySelectorAll('iframe').forEach(function(f){try{var w=f.contentWindow;if(w&&w." + cb + ")w." + cb + "(d);}catch(e){}});})(" + json + ")", null));
	}

	/**
	 * Kanal / radyo listesi. kaynak: "tv", "radyo" ya da "fav". Sonuç sayfadaki cb
	 * fonksiyonuna verilir: [{"id","ad","grup","alt","logo","video","fav"}].
	 */
	@SuppressWarnings("unchecked")
	@JavascriptInterface
	public void liste(String kaynak, String cb) {
		if (!izin()) return;
		new Thread(() -> cevap(cb, listeAl(ctx, kaynak).toString()), "AracListe").start();
	}

	/** Kanal / radyo listesini hemen (bu iş parçacığında) döndürür. Arka koltuk ekranı da kullanır. */
	@SuppressWarnings("unchecked")
	static JSONArray listeAl(Context ctx, String kaynak) {
		JSONArray out = new JSONArray();
		try {
			MainActivityDelegate a = bekle(() -> MainActivityDelegate.getActivityDelegate(ctx), 10);
			MediaLib lib = a.getLib();
			MediaLib.Favorites fav = lib.getFavorites();
			List<MediaLib.Item> kokler = new ArrayList<>();
			switch (kaynak) {
				case "tv" -> {
					MediaLib.Item k = bekle(() -> (FutureSupplier<MediaLib.Item>) lib.getItem("TV"), 20);
					if (k != null) kokler.add(k);
				}
				case "fav" -> kokler.add(fav);
				default -> {
					List<MediaLib.Item> l = bekle(() -> lib.getFolders().<MediaLib.Item>getUnsortedChildren(), 20);
					if (l != null) for (MediaLib.Item i : l) {
						if (HazirListeler.TURK_RADYOLARI_ADI.equals(i.getName())) {
							kokler.add(i);
							break;
						}
					}
				}
			}
			for (MediaLib.Item k : kokler) topla(k, null, fav, out, 0);
		} catch (Exception ex) {
			Log.e(ex, "Liste alinamadi: ", kaynak);
		}
		return out;
	}

	/** Öğenin yayın adresi (arka koltuk ekranı için). */
	@SuppressWarnings("unchecked")
	static String adresAl(Context ctx, String id) throws Exception {
		MainActivityDelegate a = bekle(() -> MainActivityDelegate.getActivityDelegate(ctx), 10);
		MediaLib.Item i = bekle(() -> (FutureSupplier<MediaLib.Item>) a.getLib().getItem(id), 20);
		if (!(i instanceof MediaLib.PlayableItem p)) return null;
		Uri u = p.getLocation();
		return (u == null) ? null : u.toString();
	}

	private static void topla(MediaLib.Item i, String grup, MediaLib.Favorites fav, JSONArray out, int derinlik)
			throws Exception {
		if (out.length() >= 8000) return;
		if (i instanceof MediaLib.PlayableItem p) {
			JSONObject o = new JSONObject();
			o.put("id", p.getId()).put("ad", p.getName()).put("video", AracFragment.videoMu(p));
			String g = grup, alt = "", logo = null;
			if (p instanceof M3uTrackItem m) {
				logo = m.aracLogo();
				if (!AracFragment.videoMu(p)) {
					if ((m.aracAlbum() != null) && !m.aracAlbum().isEmpty()) g = m.aracAlbum();
					if (m.aracArtist() != null) alt = m.aracArtist();
				}
			}
			o.put("grup", (g == null) ? "" : g).put("alt", alt).put("logo", (logo == null) ? "" : logo);
			o.put("fav", fav.isFavoriteItemId(p.getId()));
			out.put(o);
		} else if ((i instanceof MediaLib.BrowsableItem b) && (derinlik < 4)) {
			List<MediaLib.Item> l = bekle(() -> b.<MediaLib.Item>getUnsortedChildren(), 30);
			if (l == null) return;
			String g = (derinlik == 0) ? grup : i.getName();
			for (MediaLib.Item c : l) topla(c, g, fav, out, derinlik + 1);
		}
	}

	/** Kanalı / radyoyu çalar. Video ise tam ekran açılır. */
	@JavascriptInterface
	public void cal(String id) {
		if (!izin()) return;
		App.get().run(() -> MainActivityDelegate.getActivityDelegate(ctx).onSuccess(a ->
				a.getLib().getItem(id).main().onSuccess(i -> {
					if (!(i instanceof MediaLib.PlayableItem p)) return;
					if (AracFragment.videoMu(p)) {
						boolean yan = yanVideoAc(a);
						a.getBody().playItem(p);
						if (yan) yanBildir();
					} else a.getMediaServiceBinder().playItem(p);
				})));
	}

	/* ---------------- Kendi YouTube oynatıcımız ---------------- */

	/** YouTube araması; sonuç cb'ye JSON dizi olarak, hata olursa {"hata": "..."} olarak gelir. */
	@JavascriptInterface
	public void ytAra(String q, String cb) {
		if (!izin()) return;
		new Thread(() -> {
			try {
				cevap(cb, me.aap.fermata.auto.YtKaynak.ara(q).toString());
			} catch (Throwable err) {
				Log.e(err, "YouTube aramasi");
				cevap(cb, hataJson(err));
			}
		}, "AracYtAra").start();
	}

	@JavascriptInterface
	public void ytOneri(String q, String cb) {
		if (!izin()) return;
		new Thread(() -> cevap(cb, me.aap.fermata.auto.YtKaynak.oneriler(q).toString()), "AracYtOneri").start();
	}

	@JavascriptInterface
	public String ytGecmis() {
		if (!izin()) return null;
		return me.aap.fermata.auto.YtKaynak.gecmis(ctx).toString();
	}

	/** Videoyu oynatır: adresi çözer, geçmişe ekler, Fermata'nın oynatıcısında tam ekran açar. */
	@JavascriptInterface
	public void ytCal(String videoJson, String cb) {
		if (!izin()) return;
		ytCalIc(videoJson, cb);
	}

	void ytCalIc(String videoJson, String cb) {
		new Thread(() -> {
			try {
				JSONObject v = new JSONObject(videoJson);
				me.aap.fermata.auto.YtKaynak.cozumle(v.getString("id"));
				me.aap.fermata.auto.YtKaynak.gecmiseEkle(ctx, v);
				App.get().run(() -> MainActivityDelegate.getActivityDelegate(ctx).onSuccess(a -> ytListe(a).onCompletion((m, err) -> {
					if (m == null) {
						android.util.Log.w("AracTani", "yt cal: liste acilamadi " + err);
						cevap(cb, "{\"hata\":\"YouTube listesi açılamadı\"}");
						return;
					}
					m.refresh().main().<List<MediaLib.Item>>then(x -> m.<MediaLib.Item>getUnsortedChildren()).main().onCompletion((l, e2) -> {
						MediaLib.PlayableItem p = null;
						if (l != null) for (MediaLib.Item i : l) {
							if (i instanceof MediaLib.PlayableItem pi) {
								p = pi;
								break;
							}
						}
						if (p == null) {
							android.util.Log.w("AracTani", "yt cal: video listeye eklenemedi");
							cevap(cb, "{\"hata\":\"Video listeye eklenemedi\"}");
							return;
						}
						cevap(cb, "{\"tamam\":true}");
						android.util.Log.w("AracTani", "yt cal: oynatiliyor (araba=" + a.isCarActivity() + ")");
						boolean yan = yanVideoAc(a);
						a.getBody().playItem(p);
						if (yan) yanBildir();
					});
				})));
			} catch (Throwable err) {
				Log.e(err, "YouTube videosu acilamadi");
				android.util.Log.w("AracTani", "yt cal hata: " + err);
				cevap(cb, hataJson(err));
			}
		}, "AracYtCal").start();
	}

	private static String hataJson(Throwable err) {
		String m = (err.getMessage() == null) ? err.getClass().getSimpleName() : err.getMessage();
		String tur = err.getClass().getSimpleName();
		if (tur.equals("ReCaptchaException")) m = "YouTube şimdilik isteği reddetti, biraz sonra tekrar dene";
		else if (err instanceof java.net.UnknownHostException) m = "İnternet bağlantısı yok";
		else if (tur.endsWith("NotAvailableException") || tur.equals("AgeRestrictedContentException")) m = "Bu video bu cihazda oynatılamıyor";
		return "{\"hata\":" + JSONObject.quote(m) + "}";
	}

	/** YouTube listesinin (filesDir/youtube/YouTube.m3u) olduğu klasörü kütüphaneye bir kez ekler, listeyi döner. */
	private static me.aap.utils.async.FutureSupplier<MediaLib.BrowsableItem> ytListe(MainActivityDelegate a) {
		java.io.File dir = me.aap.fermata.auto.YtKaynak.klasor(a.getContext());
		MediaLib.Folders folders = a.getLib().getFolders();
		return folders.<MediaLib.Item>getUnsortedChildren().main().<MediaLib.BrowsableItem>then(list -> {
			for (MediaLib.Item i : list) {
				if (ayniKlasor(i, dir)) return completedOrNull((MediaLib.BrowsableItem) i);
			}
			return folders.addItem(android.net.Uri.fromFile(dir)).main().<MediaLib.BrowsableItem>map(i -> (i instanceof MediaLib.BrowsableItem b) ? b : null);
		}).main().<MediaLib.BrowsableItem>then(f -> {
			if (f == null) return me.aap.utils.async.Completed.<MediaLib.BrowsableItem>completedNull();
			return f.<MediaLib.Item>getUnsortedChildren().main().<MediaLib.BrowsableItem>map(l -> {
				for (MediaLib.Item i : l) {
					if ((i instanceof MediaLib.BrowsableItem b) && me.aap.fermata.auto.YtKaynak.LISTE_ADI.equals(i.getResource().getName())) return b;
				}
				return null;
			});
		});
	}

	private static me.aap.utils.async.FutureSupplier<MediaLib.BrowsableItem> completedOrNull(MediaLib.BrowsableItem b) {
		return me.aap.utils.async.Completed.completed(b);
	}

	private static boolean ayniKlasor(MediaLib.Item i, java.io.File dir) {
		if (!(i instanceof MediaLib.BrowsableItem)) return false;
		try {
			String p = i.getResource().getRid().toAndroidUri().getPath();
			return (p != null) && new java.io.File(p).getCanonicalPath().equals(dir.getCanonicalPath());
		} catch (Exception e) {
			return false;
		}
	}

	/** Sabah selamı ayarları: {"acik":true,"kaldigi":true} */
	@JavascriptInterface
	public String selamAyar() {
		if (!izin()) return null;
		try {
			return new JSONObject().put("acik", me.aap.fermata.auto.SabahSelami.acik(ctx))
					.put("kaldigi", me.aap.fermata.auto.SabahSelami.kaldigiYer(ctx)).toString();
		} catch (Exception ex) {
			return "{}";
		}
	}

	@JavascriptInterface
	public void selamAyarla(String k, boolean v) {
		if (!izin()) return;
		if ("acik".equals(k) || "kaldigi".equals(k))
			me.aap.fermata.auto.SabahSelami.prefs(ctx).edit().putBoolean(k, v).apply();
	}

	/** Ayarlar'daki "Dene" düğmesi: selamı hemen söyler. */
	@JavascriptInterface
	public void selamDene() {
		if (!izin()) return;
		App.get().run(() -> MainActivityDelegate.getActivityDelegate(ctx).onSuccess(a ->
				me.aap.fermata.auto.SabahSelami.tetikle(ctx, a.getMediaSessionCallback(), a.getLib(), true)));
	}

	/** Bolu Dağı Kalkanı: Karayolları listesinden Bolu satırları (arka planda), sonuç cb'ye. */
	@JavascriptInterface
	public void boluDurumu(String cb) {
		if (!izin()) return;
		new Thread(() -> cevap(cb, me.aap.fermata.auto.KgmYol.bolu().toString()), "KGM").start();
	}

	/** Yol Kalkanı: istenen ilin kapalı ve çalışma yapılan yolları, sonuç cb'ye. */
	@JavascriptInterface
	public void yolDurumu(String il, String cb) {
		if (!izin()) return;
		new Thread(() -> cevap(cb, me.aap.fermata.auto.KgmYol.il(il).toString()), "KGM").start();
	}

	/** Konumdan il adı, sonuç cb'ye: "Ankara" ya da null. */
	@JavascriptInterface
	public void konumIli(double lat, double lon, String cb) {
		if (!izin()) return;
		new Thread(() -> {
			String il = me.aap.fermata.auto.KgmYol.konumIli(ctx, lat, lon);
			cevap(cb, (il == null) ? "null" : JSONObject.quote(il));
		}, "Il").start();
	}

	/** Müzikle hareket eden ışıklar: 24 bant, 0-100; kullanılamıyorsa "null". */
	@JavascriptInterface
	public String spektrum() {
		if (!izin()) return null;
		int[] v = me.aap.fermata.auto.Spektrum.oku();
		if (v == null) return "null";
		StringBuilder sb = new StringBuilder("[");
		for (int i = 0; i < v.length; i++) {
			if (i > 0) sb.append(',');
			sb.append(v[i]);
		}
		return sb.append(']').toString();
	}

	/** Uygulama şu an araba ekranında mı (Android Auto). */
	@JavascriptInterface
	public boolean arabada() {
		if (!izin()) return false;
		FutureTask<Boolean> t = new FutureTask<>(() -> {
			MainActivityDelegate a = MainActivityDelegate.getActivityDelegate(ctx).peek();
			return (a != null) && a.isCarActivity();
		});
		App.get().run(t);
		try {
			return t.get(500, TimeUnit.MILLISECONDS);
		} catch (Exception ex) {
			return false;
		}
	}

	/** Araç Medya klavyesinden gizli ekrana yazma: tur "k" (karakter), "sil", "bosluk", "giris". */
	@JavascriptInterface
	public void gizliYaz(String tur, String ch) {
		if (!izin()) return;
		me.aap.fermata.auto.SanalEkran.yaz(ctx, tur, ch);
	}

	@JavascriptInterface
	public boolean gizliAcik() {
		if (!izin()) return false;
		return me.aap.fermata.auto.SanalEkran.ekranId() >= 0;
	}

	/** Gizli ekranda yazı: "arac" (Araç Medya klavyesi) ya da "telefon". */
	@JavascriptInterface
	public String gizliKlavye() {
		if (!izin()) return "arac";
		return me.aap.fermata.auto.SanalEkran.klavyeArac(ctx) ? "arac" : "telefon";
	}

	@JavascriptInterface
	public void gizliKlavyeAyarla(String v) {
		if (!izin()) return;
		ctx.getSharedPreferences("arac_bolunmus", Context.MODE_PRIVATE).edit()
				.putString("gizliKlavye", "telefon".equals(v) ? "telefon" : "arac").apply();
		me.aap.fermata.auto.SanalEkran.klavyePolitika(ctx);
	}

	/** "Araç Medya Ayna" Android Auto'da ayrı uygulama olarak görünsün mü. */
	@JavascriptInterface
	public boolean aynaUygulama() {
		if (!izin()) return false;
		try {
			return me.aap.fermata.FermataApplication.aynaAcik(ctx);
		} catch (Throwable e) {
			return false;
		}
	}

	@JavascriptInterface
	public void aynaUygulamaAyarla(boolean acik) {
		if (!izin()) return;
		try {
			me.aap.fermata.FermataApplication.aynaAyarla(ctx, acik);
		} catch (Throwable e) {
			Log.e(e, "Ayna ayari");
		}
	}

	/** Telefonun internet bağlantısı: "wifi", "wifi-yok" (internetsiz Wi-Fi), "mobil" ya da "yok". */
	@JavascriptInterface
	public String ag() {
		if (!izin()) return "yok";
		try {
			android.net.ConnectivityManager cm = (android.net.ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
			android.net.Network n = cm.getActiveNetwork();
			android.net.NetworkCapabilities c = (n == null) ? null : cm.getNetworkCapabilities(n);
			if (c == null) return "yok";
			boolean net = c.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
			if (c.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) return net ? "wifi" : "wifi-yok";
			if (c.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)) return "mobil";
			return net ? "diger" : "yok";
		} catch (Throwable e) {
			return "yok";
		}
	}

	@JavascriptInterface
	public void spektrumBirak() {
		if (!izin()) return;
		me.aap.fermata.auto.Spektrum.birak();
	}

	/** Bölünmüş ekranı açar/kapatır. Telefonda (arabada değilken) false. */
	@JavascriptInterface
	public boolean bolunmus() {
		if (!izin()) return false;
		return me.aap.fermata.auto.BolunmusEkran.degistir();
	}

	/**
	 * Videonun ekrana yerleşimi: 0 Oto, 1 Doldur, 4 16:9, 3 4:3. degistir=true ise sıradakine geçer.
	 * Çalan kanal için hatırlanır. Dönen değer o anki yerleşim.
	 */
	@JavascriptInterface
	public int olcek(boolean degistir) {
		if (!izin()) return 0;
		try {
			return bekle(() -> MainActivityDelegate.getActivityDelegate(ctx).map(a -> {
				var eng = a.getMediaServiceBinder().getMediaSessionCallback().getEngine();
				if ((eng == null) || (eng.getSource() == null)) return 0;
				var p = eng.getSource().getPrefs();
				int simdi = p.getVideoScalePref();
				if (!degistir) return simdi;
				int[] sira = {0, 1, 4, 3};
				int i = 0;
				for (int j = 0; j < sira.length; j++) if (sira[j] == simdi) i = j;
				int yeni = sira[(i + 1) % sira.length];
				p.setVideoScalePref(yeni);
				return yeni;
			}), 3);
		} catch (Exception err) {
			Log.e(err);
			return 0;
		}
	}

	/** Telefondaki uygulamalar: [{p: paket, a: ad, i: "data:image/png;base64,…"}], ada göre sıralı. */
	@JavascriptInterface
	public void uygulamalar(String cb) {
		if (!izin()) return;
		new Thread(() -> {
			JSONArray l = new JSONArray();
			try {
				var pm = ctx.getPackageManager();
				var niyet = new android.content.Intent(android.content.Intent.ACTION_MAIN)
						.addCategory(android.content.Intent.CATEGORY_LAUNCHER);
				var bulunan = pm.queryIntentActivities(niyet, 0);
				var tr = java.text.Collator.getInstance(new java.util.Locale("tr"));
				java.util.TreeMap<String, android.content.pm.ResolveInfo> sirali = new java.util.TreeMap<>(tr);
				String ben = ctx.getPackageName();
				for (var r : bulunan) {
					String p = r.activityInfo.packageName;
					if (p.equals(ben)) continue;
					sirali.put(String.valueOf(r.loadLabel(pm)) + "\u0000" + p, r);
				}
				int boy = 96;
				for (var e : sirali.entrySet()) {
					var r = e.getValue();
					JSONObject o = new JSONObject();
					o.put("p", r.activityInfo.packageName);
					o.put("a", e.getKey().substring(0, e.getKey().indexOf('\u0000')));
					try {
						var d = r.loadIcon(pm);
						var bmp = android.graphics.Bitmap.createBitmap(boy, boy, android.graphics.Bitmap.Config.ARGB_8888);
						var c = new android.graphics.Canvas(bmp);
						d.setBounds(0, 0, boy, boy);
						d.draw(c);
						var out = new java.io.ByteArrayOutputStream();
						bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
						o.put("i", "data:image/png;base64," + android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP));
					} catch (Throwable ignore) {
					}
					l.put(o);
				}
			} catch (Throwable err) {
				Log.e(err, "Uygulama listesi alinamadi");
			}
			cevap(cb, l.toString());
		}, "AracUygulamalar").start();
	}

	/** Uygulamayı telefonda açar. yanda=true ise önce bölünmüş ekranı açar, uygulama sağda görünür. */
	@JavascriptInterface
	public void uygulamaAc(String paket, boolean yanda) {
		if (!izin()) return;
		var h = new android.os.Handler(android.os.Looper.getMainLooper());
		if (yanda) ctx.getSharedPreferences("arac_bolunmus", Context.MODE_PRIVATE).edit().putString("sonUyg", paket).apply();
		// Sanal ekran (Shizuku) açıksa uygulama orada açılır: telefon kilitli kalabilir
		Runnable ac = () -> {
			if (yanda && me.aap.fermata.auto.SanalEkran.aktif() && me.aap.fermata.auto.SanalEkran.uygulamaAc(ctx, paket)) return;
			me.aap.fermata.auto.TelefonUygulamasi.ac(ctx, paket);
		};
		if (yanda && !me.aap.fermata.auto.BolunmusEkran.acik) {
			h.post(me.aap.fermata.auto.BolunmusEkran::degistir);
			// Sanal ekran açılınca son seçilen uygulamayı kendisi açar; yoksa telefonda aç
			h.postDelayed(() -> {
				if (!me.aap.fermata.auto.SanalEkran.aktif()) me.aap.fermata.auto.TelefonUygulamasi.ac(ctx, paket);
			}, 2500);
		} else {
			h.post(ac);
		}
	}

	@JavascriptInterface
	public boolean bolunmusAcik() {
		if (!izin()) return false;
		return me.aap.fermata.auto.BolunmusEkran.acik;
	}

	/** Oynatıcıdaki geri düğmesi: videodan çıkıp kanal listesine döner. */
	@JavascriptInterface
	public void geri() {
		if (!izin()) return;
		App.get().run(() -> MainActivityDelegate.getActivityDelegate(ctx).onSuccess(MainActivityDelegate::onBackPressed));
	}

	/** Favoriye ekler / çıkarır. */
	@JavascriptInterface
	public void favori(String id) {
		if (!izin()) return;
		App.get().run(() -> MainActivityDelegate.getActivityDelegate(ctx).onSuccess(a ->
				a.getLib().getItem(id).main().onSuccess(i -> {
					if (!(i instanceof MediaLib.PlayableItem p)) return;
					MediaLib.Favorites f = a.getLib().getFavorites();
					if (f.isFavoriteItem(p)) f.removeItem(p);
					else f.addItem(p);
				})));
	}

	/**
	 * Şu an çalan: {"var":true,"ad":"…","alt":"…","caliyor":true}
	 */
	/** Konum izni: "her" (her zaman), "kullanirken", "yok" */
	@JavascriptInterface
	public String konumIzni() {
		if (!izin()) return null;
		if (ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED
				&& ctx.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED)
			return "yok";
		if (android.os.Build.VERSION.SDK_INT < 29) return "her";
		return (ctx.checkSelfPermission(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) ? "her" : "kullanirken";
	}

	/** Telefonda uygulamanın konum izni sayfası ("Her zaman izin ver" seçmek için) */
	@JavascriptInterface
	public void konumAyarlari() {
		if (!izin()) return;
		web.post(() -> {
			android.app.Activity a = null;
			for (Context c = web.getContext(); c instanceof android.content.ContextWrapper; c = ((android.content.ContextWrapper) c).getBaseContext())
				if (c instanceof android.app.Activity act) { a = act; break; }
			String ad = (a == null) ? "" : a.getClass().getName();
			if ((a != null) && !ad.contains("Car") && android.os.Build.VERSION.SDK_INT >= 29) {
				// Önce sistemin kendi isteğini dene (Android 11+ doğrudan ayar sayfasına götürür)
				a.requestPermissions(new String[]{android.Manifest.permission.ACCESS_BACKGROUND_LOCATION}, 4712);
				return;
			}
			android.content.Intent i = new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
					android.net.Uri.fromParts("package", ctx.getPackageName(), null)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
			try { ctx.startActivity(i); } catch (Exception ignore) {}
		});
	}

	/** {"kurucu": paket, "magaza": Play Store'dan mı görünüyor} */
	@JavascriptInterface
	public String arabaGorunurluk() {
		if (!izin()) return null;
		try {
			return new org.json.JSONObject().put("kurucu", me.aap.fermata.auto.AracKilit.kurucu(ctx))
					.put("baslatan", me.aap.fermata.auto.AracKilit.baslatan(ctx))
					.put("magaza", me.aap.fermata.auto.AracKilit.magazadanMi(ctx))
					.put("test", me.aap.fermata.auto.AracKilit.gorunurlukTesti(ctx)).toString();
		} catch (Exception e) {
			return "{}";
		}
	}

	/** Shizuku ile kurucuyu Play Store yap (arka planda). */
	@JavascriptInterface
	public String onarKomutu() {
		if (!izin()) return null;
		String p = ctx.getPackageName();
		String k = "adb shell am start -a android.intent.action.VIEW -t application/vnd.android.package-archive -d content://"
				+ p + ".apk/base.apk --es android.intent.extra.INSTALLER_PACKAGE_NAME com.android.vending"
				+ " --ez android.intent.extra.NOT_UNKNOWN_SOURCE true -f 0x10000001 -p com.google.android.packageinstaller";
		try {
			var cm = (android.content.ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
			cm.setPrimaryClip(android.content.ClipData.newPlainText("Araç Medya onarım", k));
		} catch (Throwable ignore) {}
		return k;
	}

	@JavascriptInterface
	public void arabadaGorunurYap() {
		if (!izin()) return;
		Context app = ctx.getApplicationContext();
		new Thread(() -> me.aap.fermata.auto.AracKilit.magazayaIsaretle(app), "AracMagaza").start();
	}

	/** Açılış animasyonu bitti: bekleyen selam / kaldığı yerden çalma başlasın. */
	@JavascriptInterface
	public void acilisBitti() {
		if (!izin()) return;
		me.aap.fermata.auto.SabahSelami.acilisBitti();
	}

	@JavascriptInterface
	public String calan() {
		if (!izin()) return null;
		FutureTask<String> t = new FutureTask<>(() -> {
			JSONObject o = new JSONObject();
			MainActivityDelegate a = MainActivityDelegate.getActivityDelegate(ctx).peek();
			if (a == null) return o.put("var", false).toString();
			FermataServiceUiBinder b = a.getMediaServiceBinder();
			MediaLib.PlayableItem i = b.getCurrentItem();
			if (i == null) return o.put("var", false).toString();
			android.support.v4.media.MediaDescriptionCompat md = i.getMediaDescription().peek();
			String ad = ((md != null) && (md.getTitle() != null)) ? md.getTitle().toString() : i.getName();
			String alt = ((md != null) && (md.getSubtitle() != null)) ? md.getSubtitle().toString() : "";
			String logo = (i instanceof M3uTrackItem m) ? m.aracLogo() : null;
			if (me.aap.fermata.auto.YtKaynak.ytMi(i)) {
				o.put("yt", true);
				alt = me.aap.fermata.auto.YtKaynak.kanal(ctx, i);
			} else if (alt.startsWith("http")) alt = "";
			return o.put("var", true).put("ad", ad).put("alt", alt).put("caliyor", b.isPlaying())
					.put("id", i.getId()).put("video", AracFragment.videoMu(i)).put("logo", (logo == null) ? "" : logo)
					.put("fav", a.getLib().getFavorites().isFavoriteItem(i))
					.put("konum", b.aracKonumSure()[0]).put("sure", b.aracKonumSure()[1]).toString();
		});
		App.get().run(t);
		try {
			return t.get(500, TimeUnit.MILLISECONDS);
		} catch (Exception ex) {
			return "{\"var\":false}";
		}
	}

	/**
	 * Çalanın konumu: {"p":ms,"d":ms}. Canlı yayında d = 0.
	 */
	@JavascriptInterface
	public String konum() {
		if (!izin()) return null;
		FutureTask<String> t = new FutureTask<>(() -> {
			MainActivityDelegate a = MainActivityDelegate.getActivityDelegate(ctx).peek();
			if (a == null) return "{\"p\":0,\"d\":0}";
			me.aap.fermata.media.engine.MediaEngine eng = a.getMediaSessionCallback().getEngine();
			if ((eng == null) || (eng.getSource() == null)) return "{\"p\":0,\"d\":0}";
			Long p = eng.getPosition().peek(), d = eng.getDuration().peek();
			long pp = (p == null) ? 0 : Math.max(0, p), dd = (d == null) ? 0 : Math.max(0, d);
			// YouTube öğeleri akış sayılır, oynatıcı süre bildirmez: süreyi YouTube bilgisinden al
			if (dd <= 0) {
				MediaLib.PlayableItem ci = a.getMediaServiceBinder().getCurrentItem();
				if ((ci != null) && me.aap.fermata.auto.YtKaynak.ytMi(ci)) dd = me.aap.fermata.auto.YtKaynak.sure(ci);
			}
			return "{\"p\":" + pp + ",\"d\":" + dd + "}";
		});
		App.get().run(t);
		try {
			return t.get(500, TimeUnit.MILLISECONDS);
		} catch (Exception ex) {
			return "{\"p\":0,\"d\":0}";
		}
	}

	/**
	 * Oynatma kontrolü: "oynat", "duraklat", "sonraki", "onceki", "atla:<ms>", "git:<ms>".
	 */
	@JavascriptInterface
	public void kontrol(String k) {
		if (!izin()) return;
		App.get().run(() -> MainActivityDelegate.getActivityDelegate(ctx).onSuccess(a -> {
			MediaSessionCallback cb = a.getMediaSessionCallback();
			switch (k) {
				case "oynat" -> cb.onPlay();
				case "duraklat" -> cb.onPause();
				case "sonraki" -> { me.aap.fermata.auto.Asistan.ekranTusu = true; try { cb.onSkipToNext(); } finally { me.aap.fermata.auto.Asistan.ekranTusu = false; } }
				case "onceki" -> { me.aap.fermata.auto.Asistan.ekranTusu = true; try { cb.onSkipToPrevious(); } finally { me.aap.fermata.auto.Asistan.ekranTusu = false; } }
				default -> {
					// "atla:<ms>" ileri/geri sarma, "git:<ms>" belirli yere gitme
					me.aap.fermata.media.engine.MediaEngine eng = cb.getEngine();
					if ((eng == null) || (eng.getSource() == null)) return;
					try {
						if (k.startsWith("git:")) {
							cb.onSeekTo(Math.max(0, Long.parseLong(k.substring(4))));
						} else if (k.startsWith("atla:")) {
							long d = Long.parseLong(k.substring(5));
							eng.getPosition().onSuccess(pos -> eng.getDuration().onSuccess(dur -> {
								long y = Math.max(0, pos + d);
								if ((dur != null) && (dur > 0)) y = Math.min(y, Math.max(0, dur - 1000));
								cb.onSeekTo(y);
							}));
						} else {
							Log.w("Bilinmeyen kontrol: ", k);
						}
					} catch (NumberFormatException ex) {
						Log.w("Bilinmeyen kontrol: ", k);
					}
				}
			}
		}));
	}

	/**
	 * Kurulu sürüm, ör. "1.8.3".
	 */
	@JavascriptInterface
	public String surum() {
		if (!izin()) return null;
		return me.aap.fermata.BuildConfig.VERSION_NAME;
	}

	/**
	 * İndirilip kurulmayı bekleyen yeni sürüm (yoksa ""). Gerekirse arka planda kontrol eder.
	 */
	@JavascriptInterface
	public String guncelleme() {
		if (!izin()) return null;
		me.aap.fermata.auto.OtoGuncelleme.kontrolEt(ctx, false);
		return me.aap.fermata.auto.OtoGuncelleme.bekleyenSurum(ctx);
	}

	/**
	 * Güncelleme durumu: "guncel", "denetleniyor", "indiriliyor", "hata" ya da "".
	 */
	@JavascriptInterface
	public String guncellemeDurumu() {
		if (!izin()) return null;
		return me.aap.fermata.auto.OtoGuncelleme.durum();
	}

	/**
	 * Ana ekrandaki SON kartında canlı video önizlemesi. Alan sayfadaki CSS pikseliyle verilir;
	 * genişlik 0 ise önizleme kapanır.
	 */
	@JavascriptInterface
	public void mini(float x, float y, float g, float y2) {
		if (!izin()) return;
		web.post(() -> MainActivityDelegate.getActivityDelegate(ctx).onSuccess(a -> {
			me.aap.fermata.ui.view.BodyLayout b = a.getBody();
			if (b == null) return;
			if (g <= 0) {
				me.aap.fermata.ui.view.MiniVideo.gizle(b);
				return;
			}
			float d = web.getResources().getDisplayMetrics().density * web.getScaleX();
			int[] w = new int[2], gv = new int[2];
			web.getLocationInWindow(w);
			b.getLocationInWindow(gv);
			int sol = Math.round(w[0] - gv[0] + x * d), ust = Math.round(w[1] - gv[1] + y * d);
			me.aap.fermata.ui.view.MiniVideo.dokununca = dokununcaTam ? () -> web.post(this::tamEkran) : this::miniDokundu;
			me.aap.fermata.ui.view.MiniVideo.goster(b, new android.graphics.Rect(sol, ust,
					sol + Math.round(g * d), ust + Math.round(y2 * d)));
		}));
	}

	/* ---------------- Yan yana görünüm: video sol yarıda, harita sağda ---------------- */
	/** Sol yarıdaki video alanı (sayfanın CSS pikseli: x, y, genişlik, yükseklik); yan yana kapalıysa null. */
	private static volatile float[] yanAlan;
	/** Önizlemeye dokununca tam ekrana geçilsin mi (sol yarıdaki büyük videoda hayır). */
	private static volatile boolean dokununcaTam = true;
	/** Sürüşte video yok: bu hızın üstünde (km/s) sol yarıya video açılmaz, oynatıcının kilidi devreye girer. */
	private static final double YAN_HIZ = 15;

	@JavascriptInterface
	public void yanAlan(float x, float y, float g, float h) {
		if (!izin()) return;
		yanAlan = (g > 0 && h > 0) ? new float[]{x, y, g, h} : null;
	}

	@JavascriptInterface
	public void miniDokunma(boolean tam) {
		if (!izin()) return;
		dokununcaTam = tam;
	}

	/** Yan yana açıksa ve araç durgunsa videoyu sol yarıya yerleştirir (playItem'dan önce: tam ekrana geçmesin). */
	private boolean yanVideoAc(MainActivityDelegate a) {
		float[] r = yanAlan;
		if (r == null) return false;
		String u = web.getUrl();
		if ((u == null) || !u.contains("yanyana")) { yanAlan = null; return false; } // yan yana kapanmış
		double hiz = me.aap.fermata.auto.SurusTakip.anlikHiz();
		if (hiz >= YAN_HIZ) {
			android.util.Log.w("AracTani", "yan video: surus (" + Math.round(hiz) + " km/s), tam ekran oynatici");
			return false;
		}
		me.aap.fermata.ui.view.BodyLayout b = a.getBody();
		if ((b == null) || !b.isFrameMode()) return false;
		float d = web.getResources().getDisplayMetrics().density * web.getScaleX();
		int[] w = new int[2], gv = new int[2];
		web.getLocationInWindow(w);
		b.getLocationInWindow(gv);
		int sol = Math.round(w[0] - gv[0] + r[0] * d), ust = Math.round(w[1] - gv[1] + r[1] * d);
		dokununcaTam = false;
		me.aap.fermata.ui.view.MiniVideo.dokununca = this::miniDokundu;
		me.aap.fermata.ui.view.MiniVideo.goster(b, new android.graphics.Rect(sol, ust, sol + Math.round(r[2] * d), ust + Math.round(r[3] * d)));
		android.util.Log.w("AracTani", "yan video: sol yarida");
		return me.aap.fermata.ui.view.MiniVideo.acik(b);
	}

	/** Yan yana görünümde videoya dokunulunca: sol yarıda büyük görünüm (tam ekran değil). */
	private void miniDokundu() {
		web.post(() -> web.evaluateJavascript("window.miniDokundu && miniDokundu()", null));
	}

	/** Yan yana sayfasına haber ver: sol tarafta video kontrolleri açılsın. */
	private void yanBildir() {
		web.post(() -> web.evaluateJavascript("window.yanVideoBasladi && yanVideoBasladi()", null));
	}

	/** Çalan videoyu tam ekran aç. */
	@JavascriptInterface
	public void tamEkran() {
		if (!izin()) return;
		web.post(() -> MainActivityDelegate.getActivityDelegate(ctx).onSuccess(a -> {
			var b = a.getBody();
			var eng = a.getMediaServiceBinder().getMediaSessionCallback().getEngine();
			if ((b == null) || (eng == null) || (eng.getSource() == null) || !eng.getSource().isVideo()) return;
			android.util.Log.w("AracTani", "tam ekran, mini=" + me.aap.fermata.ui.view.MiniVideo.acik());
			me.aap.fermata.ui.view.MiniVideo.gizle(b);
			b.setMode(me.aap.fermata.ui.view.BodyLayout.Mode.VIDEO);
		}));
	}

	/** Videodan geri çıkınca video arka planda sürsün mü (ana ekranda önizleme)? */
	@JavascriptInterface
	public boolean videoArka() {
		if (!izin()) return false;
		return AracFragment.videoArkaPlan(ctx);
	}

	@JavascriptInterface
	public void videoArkaAyarla(boolean acik) {
		if (!izin()) return;
		ctx.getSharedPreferences("arac_ayar", Context.MODE_PRIVATE).edit().putBoolean("video_arka", acik).apply();
	}

	/** İnternetsiz ses tanıma: durum "yok", "hazir", "indiriliyor 45", "aciliyor", "hata: …" */
	@JavascriptInterface
	public String sesModeli() {
		if (!izin()) return null;
		return me.aap.fermata.auto.CevrimdisiSes.durum(ctx) + (me.aap.fermata.auto.CevrimdisiSes.kullan(ctx) ? "|acik" : "|kapali");
	}

	@JavascriptInterface
	public void sesModeliIndir() {
		if (!izin()) return;
		me.aap.fermata.auto.CevrimdisiSes.indir(ctx);
	}

	@JavascriptInterface
	public void sesModeliKaldir() {
		if (!izin()) return;
		me.aap.fermata.auto.CevrimdisiSes.kaldir(ctx);
	}

	@JavascriptInterface
	public void sesCevrimdisi(boolean acik) {
		if (!izin()) return;
		me.aap.fermata.auto.CevrimdisiSes.ayarla(ctx, acik);
	}

	@JavascriptInterface
	public void sesDurdur() {
		if (!izin()) return;
		me.aap.fermata.auto.CevrimdisiSes.durdur();
	}

	/* ---------------- Telefon kilitliyken çalışma ---------------- */

	@JavascriptInterface
	public String kilitDurumu() {
		if (!izin()) return null;
		return me.aap.fermata.auto.AracKilit.durum(ctx);
	}

	@JavascriptInterface
	public void kilitAyarlari() {
		if (!izin()) return;
		me.aap.fermata.auto.AracKilit.kilitAyarlari(ctx);
	}

	@JavascriptInterface
	public void shizukuAc() {
		if (!izin()) return;
		me.aap.fermata.auto.AracKilit.shizukuAc(ctx);
	}

	@JavascriptInterface
	public boolean sanalEkran() {
		if (!izin()) return false;
		return ctx.getSharedPreferences("arac_kilit", Context.MODE_PRIVATE).getBoolean("sanal", true);
	}

	/** YouTube ayarları: {"kalite":720,"hiz":100,"sonraki":true} */
	@JavascriptInterface
	public String ytAyar() {
		if (!izin()) return null;
		var p = me.aap.fermata.auto.YtKaynak.ayarlar(ctx);
		try {
			return new JSONObject().put("kalite", p.getInt("kalite", 720)).put("hiz", p.getInt("hiz", 100))
					.put("sonraki", p.getBoolean("sonraki", true)).toString();
		} catch (Exception e) {
			return "{}";
		}
	}

	@JavascriptInterface
	public void ytAyarla(String ad, String deger) {
		if (!izin()) return;
		var e = me.aap.fermata.auto.YtKaynak.ayarlar(ctx).edit();
		if ("sonraki".equals(ad)) e.putBoolean(ad, Boolean.parseBoolean(deger));
		else if ("kalite".equals(ad) || "hiz".equals(ad)) e.putInt(ad, Integer.parseInt(deger));
		e.apply();
	}

	/* ---------- Sesli asistan ---------- */

	@JavascriptInterface
	public String asistanDurum() {
		if (!izin()) return "{}";
		return me.aap.fermata.auto.Asistan.durum(ctx);
	}

	@JavascriptInterface
	public void asistanAyarla(String json) {
		if (!izin()) return;
		me.aap.fermata.auto.Asistan.ayarla(ctx, json);
	}

	/** Yazılı soru (ayarlardaki "Dene"): cevap cb'ye {"cevap"} ya da {"hata"} olarak gelir ve sesli okunur. */
	@JavascriptInterface
	public void asistanSor(String soru, String cb) {
		if (!izin()) return;
		App.get().run(() -> me.aap.fermata.auto.Asistan.sor(ctx, soru, (c, h) -> {
			try {
				cevap(cb, (c != null) ? new JSONObject().put("cevap", c).toString() : new JSONObject().put("hata", h).toString());
			} catch (Exception ignore) {
			}
			me.aap.fermata.auto.Konusucu.soyle(ctx, (c != null) ? c : h);
		}));
	}

	@JavascriptInterface
	public void asistanUyandir() {
		if (!izin()) return;
		App.get().run(() -> me.aap.fermata.auto.Asistan.uyandir(ctx));
	}

	@JavascriptInterface
	public void asistanHafizaSil() {
		if (!izin()) return;
		me.aap.fermata.auto.Asistan.hafizaSil(ctx);
	}

	/** Telefondaki Türkçe sesler ve seçili ses/hız: {"sesler":[..],"ses","hiz"} */
	@JavascriptInterface
	public String asistanSesler() {
		if (!izin()) return "{}";
		FutureTask<String> t = new FutureTask<>(() -> {
			android.content.SharedPreferences p = ctx.getSharedPreferences("arac_asistan", Context.MODE_PRIVATE);
			return new JSONObject().put("sesler", new org.json.JSONArray(me.aap.fermata.auto.Konusucu.sesler(ctx)))
					.put("ses", p.getString("ses", "")).put("hiz", p.getFloat("hiz", 1f)).toString();
		});
		App.get().run(t);
		try {
			return t.get(800, TimeUnit.MILLISECONDS);
		} catch (Exception ex) {
			return "{}";
		}
	}

	@JavascriptInterface
	public void asistanSesSec(String ad, float hiz) {
		if (!izin()) return;
		ctx.getSharedPreferences("arac_asistan", Context.MODE_PRIVATE).edit().putString("ses", ad).putFloat("hiz", hiz).apply();
		App.get().run(() -> {
			me.aap.fermata.auto.Konusucu.ayarUygula(ctx);
			me.aap.fermata.auto.Konusucu.soyle(ctx, "Merhaba, ben " + me.aap.fermata.auto.Asistan.ad(ctx) + ". Keyifli yolculuklar dilerim.");
		});
	}

	/** Direksiyon tuş testi: 20 sn başlatır. */
	@JavascriptInterface
	public void tusTestiBaslat() {
		if (!izin()) return;
		me.aap.fermata.auto.TusTesti.basla(20);
	}

	@JavascriptInterface
	public String tusTestiSonuc() {
		if (!izin()) return null;
		return me.aap.fermata.auto.TusTesti.sonuc();
	}

	/** Kayıtlı Ev / İş konumu: {lat, lon} ya da null. */
	@JavascriptInterface
	public String yer(String tur) {
		if (!izin()) return null;
		JSONObject o = me.aap.fermata.auto.SurusTakip.yer(ctx, tur);
		return (o == null) ? null : o.toString();
	}

	@JavascriptInterface
	public void yerKaydet(String tur, double lat, double lon) {
		if (!izin()) return;
		me.aap.fermata.auto.SurusTakip.yerKaydet(ctx, tur, lat, lon);
	}

	@JavascriptInterface
	public void yerSil(String tur) {
		if (!izin()) return;
		me.aap.fermata.auto.SurusTakip.yerKaydet(ctx, tur, Double.NaN, Double.NaN);
	}

	/** Kayıtlı yere navigasyonu başlatır (telefondaki harita uygulaması). */
	@JavascriptInterface
	public boolean yerGit(String tur) {
		if (!izin()) return false;
		JSONObject o = me.aap.fermata.auto.SurusTakip.yer(ctx, tur);
		if (o == null) return false;
		String ad = "ev".equals(tur) ? "Ev" : "İş";
		android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(
				"geo:" + o.optDouble("lat") + "," + o.optDouble("lon") + "?q=" + o.optDouble("lat") + "," + o.optDouble("lon") + "(" + ad + ")"));
		i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
		try {
			ctx.startActivity(i);
			return true;
		} catch (Exception e) {
			return false;
		}
	}

	@JavascriptInterface
	public boolean surusAyar(String ad) {
		if (!izin()) return false;
		return me.aap.fermata.auto.SurusTakip.ayar(ctx, ad);
	}

	@JavascriptInterface
	public void surusAyarla(String ad, boolean v) {
		if (!izin()) return;
		me.aap.fermata.auto.SurusTakip.ayarla(ctx, ad, v);
	}

	@JavascriptInterface
	public boolean kilitAyar(String ad, boolean varsayilan) {
		if (!izin()) return false;
		return ctx.getSharedPreferences("arac_kilit", Context.MODE_PRIVATE).getBoolean(ad, varsayilan);
	}

	/** Shizuku'yu 5555 üzerinden yeniden başlat; {"port":true/false} */
	@JavascriptInterface
	public String shizukuYeniden() {
		if (!izin()) return null;
		boolean acik = me.aap.fermata.auto.AdbYerel.acikMi();
		if (acik) me.aap.fermata.auto.AdbYerel.dene(ctx);
		return "{\"port\":" + acik + "}";
	}

	@JavascriptInterface
	public String adbDurum() {
		if (!izin()) return null;
		return me.aap.fermata.auto.AdbYerel.sonDurum;
	}

	/** Gizli ekran açılınca ilk ne açılsın: "yandex" ya da "son" (son kullanılan). */
	@JavascriptInterface
	public String gizliIlk() {
		if (!izin()) return "yandex";
		return ctx.getSharedPreferences("arac_bolunmus", Context.MODE_PRIVATE).getString("gizliIlk", "yandex");
	}

	@JavascriptInterface
	public void gizliIlkAyarla(String v) {
		if (!izin()) return;
		ctx.getSharedPreferences("arac_bolunmus", Context.MODE_PRIVATE).edit()
				.putString("gizliIlk", "son".equals(v) ? "son" : "yandex").apply();
	}

	/** Yandex Navigasyon ya da Haritalar kurulu mu. */
	@JavascriptInterface
	public boolean yandexVar() {
		if (!izin()) return false;
		android.content.pm.PackageManager pm = ctx.getPackageManager();
		for (String p : new String[]{"ru.yandex.yandexnavi", "ru.yandex.yandexmaps"}) {
			if (pm.getLaunchIntentForPackage(p) != null) return true;
		}
		return false;
	}

	@JavascriptInterface
	public int sanalTur() {
		if (!izin()) return 0;
		return me.aap.fermata.auto.SanalEkran.tur(ctx);
	}

	@JavascriptInterface
	public void sanalTurAyarla(int t) {
		if (!izin()) return;
		ctx.getSharedPreferences("arac_kilit", Context.MODE_PRIVATE).edit().putInt("sanalTur", t).apply();
		me.aap.fermata.auto.SanalEkran.kapat();
	}

	@JavascriptInterface
	public void kilitAyarla(String ad, boolean v) {
		if (!izin()) return;
		ctx.getSharedPreferences("arac_kilit", Context.MODE_PRIVATE).edit().putBoolean(ad, v).apply();
	}

	@JavascriptInterface
	public void sanalEkranAyarla(boolean acik) {
		if (!izin()) return;
		me.aap.fermata.auto.SanalEkran.ayarla(ctx, acik);
	}

	@JavascriptInterface
	public void shizukuIzin() {
		if (!izin()) return;
		web.post(() -> me.aap.fermata.auto.AracKilit.shizukuIzinIste(ctx));
	}

	/** Akaryakıt fiyatları (Opet, il plaka koduyla): [{"ad": "...", "fiyat": 63.7}] ya da {"hata": "..."} */
	@JavascriptInterface
	public void yakitFiyat(String plaka, String cb) {
		if (!izin()) return;
		new Thread(() -> {
			try {
				String kod = String.valueOf(Integer.parseInt(plaka.trim()));
				var c = (java.net.HttpURLConnection) new java.net.URL("https://api.opet.com.tr/api/fuelprices/prices?ProvinceCode="
						+ kod + "&IncludeAllProducts=true").openConnection();
				c.setConnectTimeout(12000);
				c.setReadTimeout(15000);
				c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36");
				c.setRequestProperty("Origin", "https://www.opet.com.tr");
				c.setRequestProperty("Channel", "Web");
				c.setRequestProperty("Accept-Language", "tr-TR");
				if (c.getResponseCode() != 200) throw new Exception("Fiyat sunucusu yanıt vermedi (" + c.getResponseCode() + ")");
				String govde;
				try (var in = c.getInputStream()) {
					var b = new java.io.ByteArrayOutputStream();
					byte[] buf = new byte[8192];
					for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
					govde = b.toString("UTF-8");
				}
				JSONArray ham = new JSONArray(govde), out = new JSONArray();
				if (ham.length() > 0) {
					JSONObject ilk = ham.getJSONObject(0);
					JSONArray p = ilk.optJSONArray("prices");
					if (p != null) for (int i = 0; i < p.length(); i++) {
						JSONObject x = p.getJSONObject(i);
						out.put(new JSONObject().put("ad", x.optString("productName")).put("fiyat", x.optDouble("amount"))
								.put("ilce", ilk.optString("districtName", "")));
					}
				}
				cevap(cb, out.toString());
			} catch (Throwable err) {
				Log.e(err, "Yakit fiyatlari");
				cevap(cb, "{\"hata\":" + JSONObject.quote((err instanceof java.net.UnknownHostException) ? "İnternet bağlantısı yok" : String.valueOf(err.getMessage())) + "}");
			}
		}, "AracYakit").start();
	}

	/* ---------------- Yedekleme ---------------- */

	/** Sayfa ayarlarıyla birlikte yedek dosyası oluşturur: {"tamam":true,"yer":"..."} / {"hata":"..."} */
	@JavascriptInterface
	public void yedekKaydet(String sayfaJson, String cb) {
		if (!izin()) return;
		new Thread(() -> {
			try {
				String yer = me.aap.fermata.auto.AracYedek.kaydet(ctx, sayfaJson);
				cevap(cb, "{\"tamam\":true,\"yer\":" + JSONObject.quote(yer) + "}");
			} catch (Throwable err) {
				Log.e(err, "Yedek alinamadi");
				cevap(cb, hataJson(err));
			}
		}, "AracYedek").start();
	}

	/** Telefonda dosya seçtirip yedeği geri yükler, sonra uygulamayı yeniden başlatır. */
	@JavascriptInterface
	public void yedekYukle(String cb) {
		if (!izin()) return;
		if (ctx.getClass().getName().contains("Car")) {
			cevap(cb, "{\"hata\":\"Geri yükleme telefonda yapılır: Araç Medya'yı telefonda açıp Ayarlar'dan dene\"}");
			return;
		}
		web.post(() -> MainActivityDelegate.getActivityDelegate(ctx).onSuccess(a -> a.startActivityForResult(() -> {
			Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
			i.addCategory(Intent.CATEGORY_OPENABLE);
			i.setType("*/*");
			i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/zip", "application/octet-stream", "application/x-zip-compressed"});
			return i;
		}).onCompletion((data, err) -> {
			Uri u = (data == null) ? null : data.getData();
			if (u == null) {
				cevap(cb, "{\"iptal\":true}");
				return;
			}
			new Thread(() -> {
				try {
					me.aap.fermata.auto.AracYedek.geriYukle(ctx, u);
					cevap(cb, "{\"tamam\":true}");
					Thread.sleep(1800);
					me.aap.fermata.auto.AracYedek.yenidenBaslat(ctx.getApplicationContext());
				} catch (Throwable e) {
					Log.e(e, "Yedek geri yuklenemedi");
					cevap(cb, hataJson(e));
				}
			}, "AracGeriYukle").start();
		})));
	}

	/** Geri yüklemeden sonra sayfa ayarları (bir kez verilir). */
	@JavascriptInterface
	public String yedekBekleyen() {
		if (!izin()) return null;
		return me.aap.fermata.auto.AracYedek.bekleyen(ctx, true);
	}

	/* ---------------- Sürüş ölçümü ---------------- */

	@JavascriptInterface
	public String surus() {
		if (!izin()) return null;
		return me.aap.fermata.auto.SurusTakip.durum(ctx);
	}

	@JavascriptInterface
	public String surusGecmis() {
		if (!izin()) return null;
		return me.aap.fermata.auto.SurusTakip.gecmis(ctx);
	}

	/** Gösterge sayfası açılınca/kapanınca: arabasız telefonda da ölçsün. */
	@JavascriptInterface
	public void surusSayfa(boolean acik) {
		if (!izin()) return;
		web.post(() -> me.aap.fermata.auto.SurusTakip.sayfa(ctx, acik));
	}

	/** Arabanın (Android Auto) ya da telefonun gece modu: "gece" / "gunduz". */
	@JavascriptInterface
	public String geceModu() {
		if (!izin()) return null;
		int m = ctx.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
		return (m == android.content.res.Configuration.UI_MODE_NIGHT_YES) ? "gece" : "gunduz";
	}

	private static volatile float isikLux = -1;
	private static android.hardware.SensorEventListener isikDinleyici;

	/** Telefonun ışık sensörü (lüks), sensör yoksa -1. İlk çağrıda dinlemeye başlar. */
	@JavascriptInterface
	public float isik() {
		if (!izin()) return 0f;
		if (isikDinleyici == null) {
			var sm = (android.hardware.SensorManager) ctx.getApplicationContext().getSystemService(Context.SENSOR_SERVICE);
			var s = (sm == null) ? null : sm.getDefaultSensor(android.hardware.Sensor.TYPE_LIGHT);
			if (s == null) return -1;
			isikDinleyici = new android.hardware.SensorEventListener() {
				@Override
				public void onSensorChanged(android.hardware.SensorEvent e) {
					isikLux = e.values[0];
				}

				@Override
				public void onAccuracyChanged(android.hardware.Sensor sensor, int a) {
				}
			};
			sm.registerListener(isikDinleyici, s, android.hardware.SensorManager.SENSOR_DELAY_NORMAL);
		}
		return isikLux;
	}

	/** Ev konumu (sabah/akşam selamındaki eve dönüş hatırlatması için). */
	@JavascriptInterface
	public void evKaydet(double lat, double lon) {
		if (!izin()) return;
		ctx.getSharedPreferences("arac_surus", Context.MODE_PRIVATE).edit()
				.putFloat("evLat", (float) lat).putFloat("evLon", (float) lon).apply();
	}

	@JavascriptInterface
	public void molaDk(int dk) {
		if (!izin()) return;
		me.aap.fermata.auto.SurusTakip.molaDkAyarla(ctx, dk);
	}

	/** Navigasyon anonsu: Türkçe okur, o sırada radyonun sesi kısılır. */
	@JavascriptInterface
	public void soyle(String metin) {
		if (!izin()) return;
		me.aap.fermata.auto.Konusucu.soyle(ctx, metin);
	}

	/** Tanılama raporu: hazırlar, panoya kopyalar ve metni döner. */
	@JavascriptInterface
	public String tanilamaKopyala() {
		if (!izin()) return null;
		StringBuilder sb = new StringBuilder();
		try {
			var pm = ctx.getPackageManager();
			String paket = ctx.getPackageName();
			var pi = pm.getPackageInfo(paket, 0);
			sb.append("[Araç Medya]\nSürüm: ").append(pi.versionName).append(" (").append(androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(pi)).append(")\n");
			sb.append("Telefon: ").append(android.os.Build.MANUFACTURER).append(' ').append(android.os.Build.MODEL)
					.append(", Android ").append(android.os.Build.VERSION.RELEASE).append('\n');
			sb.append("İlk kurulum: ").append(new java.util.Date(pi.firstInstallTime)).append('\n');
			sb.append("Son güncelleme: ").append(new java.util.Date(pi.lastUpdateTime)).append('\n');
			sb.append("\n[Kurulum kaynağı]\n");
			if (android.os.Build.VERSION.SDK_INT >= 30) {
				var src = pm.getInstallSourceInfo(paket);
				sb.append("installing: ").append(src.getInstallingPackageName()).append('\n');
				sb.append("initiating: ").append(src.getInitiatingPackageName()).append('\n');
				sb.append("originating: ").append(src.getOriginatingPackageName()).append('\n');
			} else {
				//noinspection deprecation
				sb.append("installer: ").append(pm.getInstallerPackageName(paket)).append('\n');
			}
			sb.append("\n[Android Auto]\n");
			String[] eylemler = {"android.media.browse.MediaBrowserService", "androidx.car.app.CarAppService"};
			for (String e : eylemler) {
				var l = pm.queryIntentServices(new android.content.Intent(e).setPackage(paket), 0);
				sb.append(e).append(": ").append(l.isEmpty() ? "yok" : l.size() + " giriş").append('\n');
			}
			sb.append("Bölünmüş ekran açık: ").append(me.aap.fermata.auto.BolunmusEkran.acik).append('\n');
			var ks = ctx.getSharedPreferences("arac_kilit", Context.MODE_PRIVATE);
			sb.append("Araca bağlanınca aç: ").append(ks.getBoolean("otoAc", true) ? "açık" : "kapalı")
					.append(" · son durum: ").append(ks.getString("otoAcDurum", "hiç çalışmadı (Erişilebilirlik kapalı olabilir)")).append('\n');
			String tani = ks.getString("otoAcTani", null);
			if (tani != null) sb.append("[Araç ekranı tanısı]\n").append(tani).append('\n');
			// Telefondaki tüm araç uygulamaları (paket, tür, kurucu): neden bazıları arabada görünüp bazıları görünmüyor
			sb.append("\n[Araç uygulamaları]\n");
			java.util.TreeMap<String, String> liste = new java.util.TreeMap<>();
			android.content.Intent[] turler = {
					new android.content.Intent("android.intent.action.MAIN").addCategory("com.google.android.gms.car.category.CATEGORY_PROJECTION"),
					new android.content.Intent("androidx.car.app.CarAppService")};
			String[] adlar = {"yansıtma", "şablon"};
			for (int t = 0; t < 2; t++) {
				for (var ri : pm.queryIntentServices(turler[t], 0)) {
					var si = ri.serviceInfo;
					String kurucu = "?";
					try {
						kurucu = (android.os.Build.VERSION.SDK_INT >= 30)
								? pm.getInstallSourceInfo(si.packageName).getInstallingPackageName() + " (başlatan=" + pm.getInstallSourceInfo(si.packageName).getInitiatingPackageName() + ")"
								: String.valueOf(pm.getInstallerPackageName(si.packageName));
					} catch (Throwable ignore) {}
					liste.put(si.packageName + "/" + si.name.substring(si.name.lastIndexOf('.') + 1) + " " + adlar[t],
							ri.loadLabel(pm) + " · kurucu=" + kurucu);
				}
			}
			for (var e : liste.entrySet()) sb.append(e.getKey()).append(" : ").append(e.getValue()).append('\n');
			sb.append("\n[Güncelleme]\n").append(me.aap.fermata.auto.OtoGuncelleme.hata()).append('\n');
			sb.append('\n').append(me.aap.fermata.auto.AracHata.rapor(ctx));
			sb.append("\n[Sesli asistan]\n").append(me.aap.fermata.auto.Asistan.tani(ctx)).append('\n');
			Runtime rt = Runtime.getRuntime();
			sb.append("\n[Bellek]\n").append((rt.totalMemory() - rt.freeMemory()) >> 20).append(" / ")
					.append(rt.maxMemory() >> 20).append(" MB\n");
			sb.append("\n[Son kayıtlar]\n");
			// Kendi tanılama satırlarımız (AracTani) ve hatalar; son 80 satır
			Process p = Runtime.getRuntime().exec(new String[]{"logcat", "-d", "-v", "time", "--pid=" + android.os.Process.myPid(), "AracTani:V", "*:E", "*:S"});
			java.util.ArrayDeque<String> son = new java.util.ArrayDeque<>();
			try (var r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()))) {
				String s;
				while ((s = r.readLine()) != null) {
					if (s.startsWith("---------")) continue;
					son.addLast(s);
					if (son.size() > 80) son.removeFirst();
				}
			}
			for (String s : son) sb.append(s).append('\n');
		} catch (Throwable err) {
			sb.append("\nRapor hatası: ").append(err);
		}
		String metin = sb.toString();
		new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
			try {
				var cm = (android.content.ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
				cm.setPrimaryClip(android.content.ClipData.newPlainText("Araç Medya tanılama", metin));
			} catch (Throwable err) {
				Log.e(err);
			}
		});
		return metin;
	}

	/** Son güncelleme hatasının açıklaması. */
	@JavascriptInterface
	public String guncellemeHatasi() {
		if (!izin()) return null;
		return me.aap.fermata.auto.OtoGuncelleme.hata();
	}

	/**
	 * "Güncellemeleri denetle": hemen GitHub'a bakar.
	 */
	@JavascriptInterface
	public void denetle() {
		if (!izin()) return;
		me.aap.fermata.auto.OtoGuncelleme.simdiDenetle(ctx);
	}

	/**
	 * Bekleyen güncellemeyi şimdi kurar (kullanıcı "Kur"a bastığında).
	 */
	@JavascriptInterface
	public void guncelle() {
		if (!izin()) return;
		me.aap.fermata.auto.OtoGuncelleme.simdiKur(ctx);
	}

	/**
	 * En sık açılan n öğe (JSON dizi).
	 */
	@JavascriptInterface
	public String sik(int n) {
		if (!izin()) return null;
		return SikAcilanlar.enCok(ctx, n);
	}

	/**
	 * Kimliği verilen radyo/kanal/parçayı çalar.
	 */
	@JavascriptInterface
	public void oyna(String id) {
		if (!izin()) return;
		App.get().run(() -> MainActivityDelegate.getActivityDelegate(ctx).onSuccess(a ->
				a.getLib().getItem(id).main().onSuccess(i -> {
					if (i instanceof MediaLib.PlayableItem p) a.getMediaServiceBinder().playItem(p);
				})));
	}

	/** YouTube sayfasında mikrofon: söylenen her şey YouTube'da aranır (komut olarak yorumlanmaz). */
	private void ytSesliAra(MainActivityDelegate a) {
		if (me.aap.fermata.auto.CevrimdisiSes.kullan(ctx)) {
			cevap("sesDurum", "{\"d\":\"dinliyor\"}");
			me.aap.fermata.auto.CevrimdisiSes.dinle(ctx, new me.aap.fermata.auto.CevrimdisiSes.Dinleyici() {
				@Override
				public void kismi(String m) {
					cevap("sesDurum", "{\"d\":\"kismi\",\"m\":" + JSONObject.quote(m) + "}");
				}

				@Override
				public void bitti(String m, String hata) {
					if ((hata == null) && (m != null) && !m.trim().isEmpty()) {
						cevap("sesDurum", "{\"d\":\"tamam\",\"m\":" + JSONObject.quote(m) + "}");
						cevap("ytSes", JSONObject.quote(m.trim()));
					} else {
						cevap("sesDurum", "{\"d\":\"" + ((hata != null) ? "hata" : "bos") + "\",\"m\":" +
								JSONObject.quote((hata != null) ? hata : "") + "}");
					}
				}
			});
			return;
		}
		cevap("sesDurum", "{\"d\":\"dinliyor\"}");
		a.startSpeechRecognizer().onCompletion((q, err) -> {
			if ((err == null) && (q != null) && !q.isEmpty() && (q.get(0) != null) && !q.get(0).trim().isEmpty()) {
				String m = q.get(0).trim();
				cevap("sesDurum", "{\"d\":\"tamam\",\"m\":" + JSONObject.quote(m) + "}");
				cevap("ytSes", JSONObject.quote(m));
			} else {
				cevap("sesDurum", "{\"d\":\"bos\",\"m\":\"\"}");
			}
		});
	}

	@JavascriptInterface
	public void ac(String hedef, String ek) {
		if (!izin()) return;
		App.get().run(() -> MainActivityDelegate.getActivityDelegate(ctx).onSuccess(a -> {
			try {
				switch (hedef) {
					case "tv" -> a.showFragment(R.id.tv_fragment);
					case "youtube" -> a.showFragment(R.id.youtube_fragment);
					case "muzik" -> a.showFragment(R.id.folders_fragment);
					case "ekolayzir" -> {
						var eng = a.getMediaServiceBinder().getMediaSessionCallback().getEngine();
						if ((eng == null) || (eng.getSource() == null) || (eng.getAudioEffects() == null)) {
							cevap("bildir", "\"Ekolayzır için önce bir radyo, kanal ya da şarkı çal\"");
						} else {
							a.showFragment(R.id.audio_effects_fragment);
						}
					}
					case "favoriler" -> a.showFragment(R.id.favorites_fragment);
					case "listeler" -> a.showFragment(R.id.playlists_fragment);
					case "ayarlar", "gelismis" -> a.showFragment(R.id.settings_fragment);
					case "iptv" -> a.showFragment(R.id.tv_fragment);
					case "ana" -> a.showFragment(R.id.ana_ekran_fragment);
					case "ses" -> {
						if (!"yt".equals(ek) && me.aap.fermata.auto.Asistan.acik(ctx)) {
							me.aap.fermata.auto.Asistan.uyandir(ctx);
							return;
						}
						if ("yt".equals(ek)) {
							ytSesliAra(a);
							return;
						}
						if (me.aap.fermata.auto.CevrimdisiSes.kullan(ctx)) {
							cevap("sesDurum", "{\"d\":\"dinliyor\"}");
							me.aap.fermata.auto.CevrimdisiSes.dinle(ctx, new me.aap.fermata.auto.CevrimdisiSes.Dinleyici() {
								@Override
								public void kismi(String m) {
									cevap("sesDurum", "{\"d\":\"kismi\",\"m\":" + JSONObject.quote(m) + "}");
								}

								@Override
								public void bitti(String m, String hata) {
									boolean anladi = (hata == null) && !m.isEmpty() && a.sesliKomutIsle(m);
									String d = (hata != null) ? "hata" : m.isEmpty() ? "bos" : anladi ? "tamam" : "anlamadi";
									cevap("sesDurum", "{\"d\":\"" + d + "\",\"m\":" + JSONObject.quote((hata != null) ? hata : m) + "}");
									if ("anlamadi".equals(d)) me.aap.fermata.auto.Konusucu.soyle(ctx, "Tam anlayamadım, bir daha söyler misin?");
								}
							});
						} else {
							a.startVoiceAssistant();
						}
					}
					case "uygulama" -> me.aap.fermata.auto.TelefonUygulamasi.ac(ctx, ek);
					case "web" -> {
						// Yayın siteleri masaüstü sürümüyle açılır
						if ((ek != null) && (ek.contains("netflix.") || ek.contains("disneyplus.") ||
								ek.contains("primevideo."))) {
							WebBrowserAddon wa = me.aap.fermata.addon.AddonManager.get().getAddon(WebBrowserAddon.class);
							if ((wa != null) && !wa.isDesktopVersion()) wa.setDesktopVersion(true);
						}
						ActivityFragment f = a.showFragment(R.id.web_browser_fragment);
						if ((f instanceof WebBrowserFragment w) && (ek != null) && !ek.isEmpty()) w.loadUrl(ek);
					}
					case "arac" -> {
						ActivityFragment f = a.showFragment(R.id.arac_fragment);
						if ((f instanceof AracFragment af) && (ek != null) && !ek.isEmpty()) {
							FermataWebView v = af.getWebView();
							if (v != null) v.loadUrl(AracAddon.START_URL + "#" + ek);
						}
					}
					case "radyo" -> {
						ActivityFragment f = a.showFragment(R.id.folders_fragment);
						if (f instanceof MediaLibFragment mf) {
							a.getLib().getFolders().<MediaLib.Item>getUnsortedChildren().main().onSuccess(
									(List<MediaLib.Item> list) -> {
										for (MediaLib.Item i : list) {
											if (HazirListeler.TURK_RADYOLARI_ADI.equals(i.getName()) &&
													(i instanceof MediaLib.BrowsableItem b)) {
												mf.openItem(b);
												break;
											}
										}
									});
						}
					}
					default -> Log.w("Bilinmeyen hedef: ", hedef);
				}
			} catch (Exception ex) {
				Log.e(ex, "Acilamadi: ", hedef);
			}
		}));
	}
}
