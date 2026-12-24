package me.aap.fermata.auto;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import me.aap.utils.log.Log;

/**
 * Araç Medya: sürüş ölçümü arka planda. Araba bağlıyken (ya da sürüş göstergesi açıkken) konumu
 * izler; mesafe, süre, ortalama/en yüksek hız, mola sayacı, hız sınırı ve gece uyarılarını hangi
 * sayfada olunursa olunsun yürütür. Yolculuk bitince özeti geçmişe kaydeder.
 */
public final class SurusTakip implements LocationListener {
	private static SurusTakip aktif;
	private static boolean araba, sayfa;
	private static final Pattern SAYI = Pattern.compile("\\d+");

	private final Context ctx;
	private final SharedPreferences sp;
	private JSONObject y; // yolculuk
	private Location onceki;
	private double hizKmh, yon = -1, dogruluk = 999;
	private long guncel;
	private int sinir;
	private Location sinirYer;
	private long sinirZaman, sinirUyari;
	private volatile boolean sinirSorgu;

	private SurusTakip(Context c) {
		ctx = c.getApplicationContext();
		sp = ctx.getSharedPreferences("arac_surus", Context.MODE_PRIVATE);
		y = oku();
	}

	/* ---------------- başlat / durdur ---------------- */

	/** Taze GPS hızı (km/s); bilinmiyorsa -1. */
	public static double anlikHiz() {
		SurusTakip t = aktif;
		if ((t == null) || (System.currentTimeMillis() - t.guncel > 6000)) return -1;
		return t.hizKmh;
	}

	/** Araç Medya araç ekranında açık mı. */
	public static boolean arabada() {
		return araba;
	}

	/** Araba bağlandı (true) ya da ayrıldı (false). */
	public static synchronized void araba(Context c, boolean bagli) {
		boolean degisti = araba != bagli;
		araba = bagli;
		guncelle(c, bagli ? null : "araba");
		// Araç Medya: arabaya bağlıyken telefonun ekran ışığını söndür (ayar: Telefon ekranını karart)
		if (degisti) {
			Context app = c.getApplicationContext();
			// Sesli asistan: arabadayken adını dinler
			if (bagli) Asistan.basla(app);
			else Asistan.bitir();
			new android.os.Handler(Looper.getMainLooper()).postDelayed(() -> {
				if (araba == bagli) SanalEkran.panel(app, bagli);
			}, bagli ? 6000 : 0);
			// Arabada USB Android Auto moduna geçince Shizuku durabiliyor: 5555 üzerinden yeniden başlat
			if (bagli) {
				android.os.Handler h = new android.os.Handler(Looper.getMainLooper());
				for (int sn : new int[]{5, 20, 45, 90})
					h.postDelayed(() -> { if (araba) AdbYerel.shizukuBaslat(app, "araba"); }, sn * 1000L);
			}
			// Arabaya bağlanınca kurulum kaynağını da denetle (güncellemeden sonra Shizuku geç başlamış olabilir)
			if (bagli) new Thread(() -> {
				try {
					if (!"hazir".equals(AracKilit.shizukuDurum(app))) return;
					if (!AracKilit.magazadanMi(app)) AracKilit.kurucuDuzelt(app);
					AracKilit.kisitliAyarlar(app);
				} catch (Throwable ignore) {
				}
			}, "AracKurucu").start();
		}
	}

	/** Sürüş göstergesi sayfası açıldı/kapandı (arabasız telefonda ölçmek için). */
	public static synchronized void sayfa(Context c, boolean acik) {
		sayfa = acik;
		guncelle(c, null);
	}

	private static void guncelle(Context c, String neden) {
		boolean gerek = araba || sayfa;
		if (gerek && (aktif == null)) {
			aktif = new SurusTakip(c);
			aktif.dinle();
		} else if (!gerek && (aktif != null)) {
			aktif.birak();
			if ("araba".equals(neden)) aktif.yolculukBitir(true);
			aktif = null;
		}
	}

	@SuppressLint("MissingPermission")
	private void dinle() {
		if (ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
			Log.w("Surus takibi: konum izni yok");
			return;
		}
		LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
		if (lm == null) return;
		try {
			lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this, Looper.getMainLooper());
		} catch (Exception e) {
			Log.e(e, "GPS dinlenemedi");
		}
	}

	private void birak() {
		LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
		if (lm != null) lm.removeUpdates(this);
		kaydet();
	}

	/* ---------------- konum ---------------- */

	@Override
	public void onLocationChanged(@NonNull Location k) {
		long simdi = System.currentTimeMillis();
		try {
			// 30 dakikadan uzun ara: yeni yolculuk
			if (simdi - y.optLong("son") > 30 * 60000) {
				yolculukBitir(false);
				y = yeniYol();
			}
			double hiz = k.hasSpeed() ? k.getSpeed() : -1;
			if (onceki != null) {
				double d = onceki.distanceTo(k), dt = (k.getTime() - onceki.getTime()) / 1000.0;
				if (hiz < 0) hiz = (dt > 0) ? d / dt : 0;
				if ((k.getAccuracy() < 40) && (hiz > 0.8) && (d < 500)) {
					y.put("mesafe", y.optDouble("mesafe") + d);
					y.put("hareket", y.optLong("hareket") + Math.max(0, k.getTime() - onceki.getTime()));
				}
				if (d > 4) yon = (k.hasBearing() && (hiz > 2)) ? k.getBearing() : onceki.bearingTo(k);
			}
			hiz = Math.max(0, hiz);
			hizKmh = hiz * 3.6;
			dogruluk = k.getAccuracy();
			if ((hizKmh > y.optDouble("max")) && (k.getAccuracy() < 30)) y.put("max", hizKmh);
			// 10 dakikadan uzun duruş mola sayılır
			if (hiz < 1) {
				if (y.optLong("durus") == 0) y.put("durus", simdi);
				else if (simdi - y.optLong("durus") > 10 * 60000) {
					y.put("molaBas", simdi);
					y.put("uyarildi", false);
				}
			} else y.put("durus", 0);
			y.put("son", simdi);
			guncel = simdi;
			onceki = k;
			molaBak(simdi);
			varisBak(k);
			yorumBak(k, hiz);
			geceBak(simdi, hiz);
			sinirBak(k);
			radarBak(k);
			if (simdi - sp.getLong("kayit", 0) > 15000) kaydet();
		} catch (Exception e) {
			Log.e(e, "Surus takibi");
		}
	}

	@Override
	public void onStatusChanged(String p, int s, Bundle e) {
	}

	@Override
	public void onProviderEnabled(@NonNull String p) {
	}

	@Override
	public void onProviderDisabled(@NonNull String p) {
	}

	/* ---------------- uyarılar ---------------- */

	private int molaDk() {
		return sp.getInt("molaDk", 120);
	}

	private void molaBak(long simdi) throws Exception {
		double surus = (simdi - y.optLong("molaBas")) / 60000.0;
		if ((surus >= molaDk()) && !y.optBoolean("uyarildi")) {
			y.put("uyarildi", true);
			String sa = (molaDk() % 60 == 0) ? String.valueOf(molaDk() / 60) : (molaDk() / 60) + " buçuk";
			soyle(sa + " saattir yoldasın. Uygun bir yerde mola vermeni öneririm.");
			if (onceki != null) dinlenmeBul(onceki.getLatitude(), onceki.getLongitude());
		}
	}

	/* ---------- Ev / İş: varınca sesli karşılama ---------- */

	/** Kayıtlı yer: tur "ev" ya da "is"; {lat, lon} veya null. */
	@Nullable
	public static JSONObject yer(Context c, String tur) {
		try {
			String j = c.getSharedPreferences("arac_surus", Context.MODE_PRIVATE).getString("yer_" + tur, null);
			return (j == null) ? null : new JSONObject(j);
		} catch (Exception e) {
			return null;
		}
	}

	public static void yerKaydet(Context c, String tur, double lat, double lon) {
		android.content.SharedPreferences.Editor e = c.getSharedPreferences("arac_surus", Context.MODE_PRIVATE).edit();
		if (Double.isNaN(lat)) e.remove("yer_" + tur);
		else {
			try {
				e.putString("yer_" + tur, new JSONObject().put("lat", lat).put("lon", lon).put("zaman", System.currentTimeMillis()).toString());
			} catch (Exception ignore) {
			}
		}
		e.apply();
	}

	private void varisBak(Location k) throws Exception {
		if (!ayar(ctx, "varisSelam") || (k.getAccuracy() > 60) || y.optBoolean("varildi")) return;
		if (y.optDouble("mesafe") < 2000) return; // kısa gidiş gelişlerde söyleme
		for (String tur : new String[]{"ev", "is"}) {
			JSONObject o = yer(ctx, tur);
			if (o == null) continue;
			float[] r = new float[1];
			Location.distanceBetween(k.getLatitude(), k.getLongitude(), o.optDouble("lat"), o.optDouble("lon"), r);
			if (r[0] > 150) continue;
			y.put("varildi", true);
			long dk = Math.max(1, Math.round((System.currentTimeMillis() - y.optLong("bas")) / 60000.0));
			String km = String.format(Locale.forLanguageTag("tr"), "%.0f", y.optDouble("mesafe") / 1000);
			String sure = (dk < 60) ? dk + " dakikada" : (dk / 60) + " saat " + (dk % 60) + " dakikada";
			String isim = ctx.getSharedPreferences("arac_surus", Context.MODE_PRIVATE).getString("isim", "");
			String hitap = isim.isEmpty() ? "" : " " + isim;
			soyle("ev".equals(tur)
					? "Eve hoş geldin" + hitap + ". " + km + " kilometre yolu " + sure + " bitirdin. İyi dinlenmeler."
					: "İşe vardın" + hitap + ". " + km + " kilometre, " + sure + ". Kolay gelsin.");
			return;
		}
	}

	/* ---------- Sürüş tarzı: sert fren, ani kalkış, keskin viraj için kısa sesli yorum ---------- */

	private double yorumHiz = -1, yorumYon = Double.NaN;
	private long yorumZaman;
	private static final String[] FREN = {"Sert frendi, arkadaki de şaşırdı.", "Fren biraz sert oldu, mesafeyi açalım.",
			"Kemerler iş başında. Biraz daha erken frenleyelim.", "Ani fren! Önündekiyle aranı biraz aç."};
	private static final String[] KALKIS = {"Ralli değil bu, yavaş kalkalım.", "Hızlı kalkış, yakıt da hızlı gidiyor.",
			"Gaza yumuşak basalım, yolcular rahat etsin."};
	private static final String[] VIRAJ = {"Viraj keskin geçti, biraz yavaşlayalım.", "Bu virajda yolcular sağa sola savruldu.",
			"Virajlara biraz daha yavaş girelim."};

	private void yorumBak(Location k, double hiz) {
		long t = k.getTime();
		double oh = yorumHiz, oy = yorumYon;
		long oz = yorumZaman;
		yorumHiz = hiz;
		yorumZaman = t;
		yorumYon = (k.hasBearing() && (hiz > 4)) ? k.getBearing() : Double.NaN;
		if (!ayar(ctx, "surusYorum") || (oh < 0) || (k.getAccuracy() > 25)) return;
		double dt = (t - oz) / 1000.0;
		if ((dt < 0.5) || (dt > 3)) return;
		if (System.currentTimeMillis() - sp.getLong("yorumSon", 0) < 4 * 60000) return; // 4 dakikada en çok bir yorum
		double ivme = (hiz - oh) / dt;
		String soz = null;
		if ((ivme < -4.0) && (oh > 8)) soz = FREN[(int) (Math.random() * FREN.length)];
		else if ((ivme > 3.2) && (hiz < 25)) soz = KALKIS[(int) (Math.random() * KALKIS.length)];
		else if (!Double.isNaN(oy) && !Double.isNaN(yorumYon) && (hiz > 8)) {
			double d = Math.abs(yorumYon - oy);
			if (d > 180) d = 360 - d;
			double yanal = hiz * Math.toRadians(d) / dt; // m/s²
			if (yanal > 4.5) soz = VIRAJ[(int) (Math.random() * VIRAJ.length)];
		}
		if (soz == null) return;
		sp.edit().putLong("yorumSon", System.currentTimeMillis()).apply();
		soyle(soz);
	}

	/** En yakın dinlenme tesisi / benzinlik (25 km): adı ve uzaklığı söylenir, rota bildirimden açılır. */
	private void dinlenmeBul(double lat, double lon) {
		new Thread(() -> {
			try {
				String q = "[out:json][timeout:12];(" +
						"nwr(around:25000," + lat + "," + lon + ")[highway~\"^(services|rest_area)$\"];" +
						"nwr(around:15000," + lat + "," + lon + ")[amenity=fuel];);out center tags 60;";
				org.json.JSONArray el = new JSONObject(overpass(q)).optJSONArray("elements");
				if (el == null) return;
				double enD = Double.MAX_VALUE, enLa = 0, enLo = 0;
				String enAd = null;
				boolean enTesis = false;
				for (int i = 0; i < el.length(); i++) {
					JSONObject e = el.getJSONObject(i), t = e.optJSONObject("tags");
					double la = e.has("lat") ? e.optDouble("lat") : e.optJSONObject("center") != null ? e.optJSONObject("center").optDouble("lat") : Double.NaN;
					double lo = e.has("lon") ? e.optDouble("lon") : e.optJSONObject("center") != null ? e.optJSONObject("center").optDouble("lon") : Double.NaN;
					if (Double.isNaN(la) || Double.isNaN(lo)) continue;
					float[] r = new float[1];
					Location.distanceBetween(lat, lon, la, lo, r);
					boolean tesis = (t != null) && t.optString("highway").matches("services|rest_area");
					// Dinlenme tesisleri benzinliklere göre 1,5 kat daha uzakta olsa da öne geçer
					double puan = r[0] / (tesis ? 1.5 : 1.0);
					if (puan < enD) {
						enD = puan; enLa = la; enLo = lo; enTesis = tesis;
						enAd = (t == null) ? null : t.optString("name", t.optString("brand", null));
					}
				}
				if (enAd == null && enD == Double.MAX_VALUE) {
					soyle("Yakında bir dinlenme yeri bulamadım.");
					return;
				}
				float[] r = new float[1];
				Location.distanceBetween(lat, lon, enLa, enLo, r);
				int km = Math.max(1, Math.round(r[0] / 1000f));
				String tur = enTesis ? "dinlenme tesisi" : "benzinlik";
				String ad = ((enAd == null) || enAd.isEmpty()) ? "" : ": " + enAd;
				soyle("En yakın " + tur + " " + km + " kilometre uzakta" + ad + ". Rotayı bildirimden açabilirsin.");
				molaBildirim("Mola zamanı", "En yakın " + tur + " " + km + " km" + ad + ". Rota için dokun.", enLa, enLo, enAd);
			} catch (Exception e) {
				Log.e(e, "Dinlenme yeri aranamadi");
			}
		}, "AracMola").start();
	}

	private void molaBildirim(String baslik, String metin, double la, double lo, String ad) {
		if ((Build.VERSION.SDK_INT >= 33) && (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED))
			return;
		NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
		if (nm == null) return;
		if (Build.VERSION.SDK_INT >= 26)
			nm.createNotificationChannel(new NotificationChannel("arac_mola", "Mola önerisi", NotificationManager.IMPORTANCE_HIGH));
		String etiket = ((ad == null) || ad.isEmpty()) ? "Mola" : ad;
		android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW,
				android.net.Uri.parse("geo:" + la + "," + lo + "?q=" + la + "," + lo + "(" + android.net.Uri.encode(etiket) + ")"));
		i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
		android.app.PendingIntent pi = android.app.PendingIntent.getActivity(ctx, 4243, i,
				android.app.PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT);
		android.app.Notification.Builder b = (Build.VERSION.SDK_INT >= 26)
				? new android.app.Notification.Builder(ctx, "arac_mola") : new android.app.Notification.Builder(ctx);
		b.setSmallIcon(android.R.drawable.ic_menu_directions).setContentTitle(baslik).setContentText(metin)
				.setContentIntent(pi).setAutoCancel(true)
				.addAction(new android.app.Notification.Action.Builder(null, "Rota", pi).build());
		nm.notify(4243, b.build());
	}

	private void geceBak(long simdi, double hiz) {
		int sa = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
		if ((sa >= 6) || (hiz < 5)) return;
		if ((simdi - y.optLong("molaBas")) < 30 * 60000) return;
		if (simdi - sp.getLong("geceUyari", 0) < 45 * 60000) return;
		sp.edit().putLong("geceUyari", simdi).apply();
		soyle("Gece yolculuğu. Gözlerin ağırlaşırsa ilk uygun yerde mola ver, kısa bir uyku en iyisidir.");
	}

	private void sinirBak(Location k) {
		if (hizKmh < 10) return;
		boolean taze = (sinirYer != null) && (sinirYer.distanceTo(k) < 250) && (System.currentTimeMillis() - sinirZaman < 45000);
		if (!taze && !sinirSorgu) {
			sinirSorgu = true;
			double lat = k.getLatitude(), lon = k.getLongitude();
			new Thread(() -> {
				try {
					sinir = sinirSorgula(lat, lon);
					Location l = new Location("s");
					l.setLatitude(lat);
					l.setLongitude(lon);
					sinirYer = l;
					sinirZaman = System.currentTimeMillis();
				} catch (Exception e) {
					Log.d("Hiz siniri alinamadi: ", e);
				} finally {
					sinirSorgu = false;
				}
			}, "AracHizSiniri").start();
		}
		if ((sinir > 0) && (hizKmh > sinir + 5) && sp.getBoolean("sinirSesli", true)
				&& (System.currentTimeMillis() - sinirUyari > 90000)) {
			sinirUyari = System.currentTimeMillis();
			soyle("Hız sınırı " + sinir);
		}
	}

	/* ---------------- radar / EDS ve yol çalışması ---------------- */

	/** Yakındaki noktalar: {lat, lon, tür (0 = hız kamerası/EDS, 1 = yol çalışması)} */
	private volatile double[][] radarlar = new double[0][];
	private Location radarYer;
	private long radarZaman;
	private volatile boolean radarSorgu;
	private final java.util.Map<String, Long> uyarilan = new java.util.HashMap<>();

	private void radarBak(Location k) {
		boolean kamera = sp.getBoolean("radarUyari", true), calisma = sp.getBoolean("calismaUyari", true);
		if ((!kamera && !calisma) || (hizKmh < 15)) return;
		long simdi = System.currentTimeMillis();
		boolean taze = (radarYer != null) && (radarYer.distanceTo(k) < 3000) && (simdi - radarZaman < 10 * 60000);
		if (!taze && !radarSorgu) {
			radarSorgu = true;
			double lat = k.getLatitude(), lon = k.getLongitude();
			new Thread(() -> {
				try {
					radarlar = radarSorgula(lat, lon);
					Location l = new Location("r");
					l.setLatitude(lat);
					l.setLongitude(lon);
					radarYer = l;
					radarZaman = System.currentTimeMillis();
					android.util.Log.w("AracTani", "radar: " + radarlar.length + " nokta");
				} catch (Exception e) {
					Log.d("Radar alinamadi: ", e);
				} finally {
					radarSorgu = false;
				}
			}, "AracRadar").start();
		}
		if (yon < 0) return;
		// Hıza göre uyarı mesafesi: 50 km/s'de ~350 m, 120 km/s'de ~800 m
		double menzil = Math.max(300, Math.min(900, hizKmh * 7));
		for (double[] r : radarlar) {
			int tur = (int) r[2];
			if ((tur == 0) && !kamera) continue;
			if ((tur == 1) && !calisma) continue;
			Location n = new Location("n");
			n.setLatitude(r[0]);
			n.setLongitude(r[1]);
			float d = k.distanceTo(n);
			if (d > menzil) continue;
			double fark = Math.abs(((k.bearingTo(n) - yon) + 540) % 360 - 180);
			if (fark > 35) continue; // önümüzde değil
			String anahtar = r[0] + "," + r[1];
			Long once = uyarilan.get(anahtar);
			if ((once != null) && (simdi - once < 20 * 60000)) continue;
			uyarilan.put(anahtar, simdi);
			int m = (int) (Math.round(d / 50.0) * 50);
			if (tur == 0) {
				String s = m + " metre ileride hız kamerası.";
				if (sinir > 0) s += " Sınır " + sinir + ".";
				soyle(s);
			} else soyle(m + " metre ileride yol çalışması, dikkatli ol.");
			break;
		}
	}

	private static double[][] radarSorgula(double lat, double lon) throws Exception {
		String q = "[out:json][timeout:15];("
				+ "node(around:6000," + lat + "," + lon + ")[highway=speed_camera];"
				+ "node(around:6000," + lat + "," + lon + ")[enforcement~\"maxspeed|average_speed\"];"
				+ "node(around:6000," + lat + "," + lon + ")[\"camera:type\"][\"surveillance:type\"=ALPR];"
				+ "way(around:4000," + lat + "," + lon + ")[highway=construction];"
				+ "way(around:4000," + lat + "," + lon + ")[construction][highway];"
				+ "node(around:4000," + lat + "," + lon + ")[hazard=roadworks];"
				+ ");out center 200;";
		String yanit = overpass(q);
		JSONArray l = new JSONObject(yanit).optJSONArray("elements");
		if (l == null) return new double[0][];
		java.util.List<double[]> son = new java.util.ArrayList<>();
		for (int i = 0; i < l.length(); i++) {
			JSONObject e = l.getJSONObject(i);
			JSONObject t = e.optJSONObject("tags");
			double la, lo;
			if (e.has("lat")) {
				la = e.getDouble("lat");
				lo = e.getDouble("lon");
			} else {
				JSONObject c = e.optJSONObject("center");
				if (c == null) continue;
				la = c.getDouble("lat");
				lo = c.getDouble("lon");
			}
			boolean calisma = (t != null) && ("construction".equals(t.optString("highway"))
					|| t.has("construction") || "roadworks".equals(t.optString("hazard")));
			son.add(new double[]{la, lo, calisma ? 1 : 0});
		}
		return son.toArray(new double[0][]);
	}

	private static String overpass(String q) throws Exception {
		Exception son = null;
		for (String sunucu : new String[]{"https://overpass-api.de/api/interpreter", "https://overpass.private.coffee/api/interpreter",
				"https://overpass.kumi.systems/api/interpreter"}) {
			try {
				HttpURLConnection c = (HttpURLConnection) new URL(sunucu + "?data=" + URLEncoder.encode(q, "UTF-8")).openConnection();
				c.setConnectTimeout(6000);
				c.setReadTimeout(15000);
				c.setRequestProperty("User-Agent", "AracMedya");
				ByteArrayOutputStream t = new ByteArrayOutputStream();
				try (InputStream in = c.getInputStream()) {
					byte[] buf = new byte[8192];
					for (int n; (n = in.read(buf)) > 0; ) t.write(buf, 0, n);
				}
				return t.toString("UTF-8");
			} catch (Exception e) {
				son = e;
			}
		}
		throw (son != null) ? son : new java.io.IOException("sunucu yok");
	}

	private static int sinirSorgula(double lat, double lon) throws Exception {
		String q = "[out:json][timeout:8];way(around:18," + lat + "," + lon + ")[highway][maxspeed];out tags 4;";
		ByteArrayOutputStream b = null;
		Exception son = null;
		for (String sunucu : new String[]{"https://overpass-api.de/api/interpreter", "https://overpass.private.coffee/api/interpreter"}) {
			try {
				HttpURLConnection c = (HttpURLConnection) new URL(sunucu + "?data=" + URLEncoder.encode(q, "UTF-8")).openConnection();
				c.setConnectTimeout(6000);
				c.setReadTimeout(8000);
				c.setRequestProperty("User-Agent", "AracMedya");
				ByteArrayOutputStream t = new ByteArrayOutputStream();
				try (InputStream in = c.getInputStream()) {
					byte[] buf = new byte[8192];
					for (int n; (n = in.read(buf)) > 0; ) t.write(buf, 0, n);
				}
				b = t;
				break;
			} catch (Exception e) {
				son = e;
			}
		}
		if (b == null) throw (son != null) ? son : new java.io.IOException("sunucu yok");
		JSONArray l = new JSONObject(b.toString("UTF-8")).optJSONArray("elements");
		if (l == null) return 0;
		for (int i = 0; i < l.length(); i++) {
			JSONObject t = l.getJSONObject(i).optJSONObject("tags");
			if (t == null) continue;
			String v = t.optString("maxspeed", t.optString("maxspeed:forward", ""));
			switch (v) {
				case "TR:urban":
					return 50;
				case "TR:rural":
					return 90;
				case "TR:motorway":
					return 120;
				case "TR:trunk":
					return 110;
			}
			Matcher m = SAYI.matcher(v);
			if (m.find()) return Integer.parseInt(m.group());
		}
		return 0;
	}

	private void soyle(String t) {
		Konusucu.soyle(ctx, t);
	}

	/* ---------------- yolculuk kaydı ---------------- */

	private JSONObject yeniYol() {
		long s = System.currentTimeMillis();
		JSONObject o = new JSONObject();
		try {
			o.put("bas", s).put("son", s).put("mesafe", 0).put("hareket", 0).put("max", 0)
					.put("molaBas", s).put("durus", 0).put("uyarildi", false);
		} catch (Exception ignore) {
		}
		return o;
	}

	private JSONObject oku() {
		try {
			String s = sp.getString("yol", null);
			if (s != null) {
				JSONObject o = new JSONObject(s);
				if (System.currentTimeMillis() - o.optLong("son") <= 30 * 60000) return o;
				// Eski yolculuk: geçmişe al
				y = o;
				yolculukBitir(false);
			}
		} catch (Exception ignore) {
		}
		return yeniYol();
	}

	private void kaydet() {
		sp.edit().putString("yol", y.toString()).putLong("kayit", System.currentTimeMillis()).apply();
	}

	/** Bitiş: 300 m'den uzunsa geçmişe ekle; araba ayrıldıysa bildirimle özet ver. */
	private void yolculukBitir(boolean bildir) {
		if (y == null) return;
		double km = y.optDouble("mesafe") / 1000;
		if (km >= 0.3) {
			try {
				long dk = Math.max(1, Math.round((y.optLong("son") - y.optLong("bas")) / 60000.0));
				long hareket = y.optLong("hareket");
				int ort = (hareket > 0) ? (int) Math.round(y.optDouble("mesafe") / (hareket / 1000.0) * 3.6) : 0;
				JSONObject o = new JSONObject().put("bas", y.optLong("bas")).put("bit", y.optLong("son"))
						.put("km", Math.round(km * 10) / 10.0).put("dk", dk).put("ort", ort).put("max", Math.round(y.optDouble("max")));
				JSONArray eski = new JSONArray(sp.getString("gecmis", "[]")), yeni = new JSONArray();
				yeni.put(o);
				for (int i = 0; (i < eski.length()) && (yeni.length() < 40); i++) yeni.put(eski.get(i));
				sp.edit().putString("gecmis", yeni.toString()).apply();
				if (bildir) bildirim(baslik(o), ayrinti(o));
			} catch (Exception e) {
				Log.e(e);
			}
		}
		y = yeniYol();
		kaydet();
	}

	/** Bildirim başlığı: kilit ekranında küçük yazıyla da okunsun diye kısa. */
	static String baslik(JSONObject o) {
		long dk = o.optLong("dk");
		String sure = (dk < 60) ? dk + " dk" : (dk / 60) + " sa " + (dk % 60) + " dk";
		return String.format(Locale.forLanguageTag("tr"), "Yolculuk bitti: %.1f km, %s", o.optDouble("km"), sure);
	}

	static String ayrinti(JSONObject o) {
		return "Ortalama " + o.optInt("ort") + " km/s · En yüksek " + o.optInt("max") + " km/s";
	}

	static String ozet(JSONObject o) {
		long dk = o.optLong("dk");
		String sure = (dk < 60) ? dk + " dk" : (dk / 60) + " sa " + (dk % 60) + " dk";
		return String.format(Locale.forLanguageTag("tr"), "%.1f km · %s · ortalama %d km/s · en yüksek %d km/s",
				o.optDouble("km"), sure, o.optInt("ort"), o.optInt("max"));
	}

	private void bildirim(String baslik, String metin) {
		if ((Build.VERSION.SDK_INT >= 33) && (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED))
			return;
		NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
		if (nm == null) return;
		if (Build.VERSION.SDK_INT >= 26)
			nm.createNotificationChannel(new NotificationChannel("arac_surus", "Yolculuk özeti", NotificationManager.IMPORTANCE_DEFAULT));
		android.app.Notification.Builder b = (Build.VERSION.SDK_INT >= 26)
				? new android.app.Notification.Builder(ctx, "arac_surus") : new android.app.Notification.Builder(ctx);
		b.setSmallIcon(android.R.drawable.ic_menu_mylocation).setContentTitle(baslik).setContentText(metin)
				.setStyle(new android.app.Notification.BigTextStyle().bigText(metin)).setAutoCancel(true);
		nm.notify(4242, b.build());
	}

	/* ---------------- sayfalar için ---------------- */

	/** Gösterge için anlık durum. */
	public static synchronized String durum(Context c) {
		SurusTakip t = aktif;
		try {
			JSONObject o = new JSONObject();
			JSONObject yol = (t != null) ? t.y : new JSONObject(c.getSharedPreferences("arac_surus", Context.MODE_PRIVATE).getString("yol", "{}"));
			o.put("yol", yol);
			o.put("aktif", t != null);
			o.put("molaDk", c.getSharedPreferences("arac_surus", Context.MODE_PRIVATE).getInt("molaDk", 120));
			if (t != null) {
				o.put("hiz", t.hizKmh).put("yon", t.yon).put("dogruluk", t.dogruluk).put("sinir", t.sinir)
						.put("taze", System.currentTimeMillis() - t.guncel < 5000);
			}
			return o.toString();
		} catch (Exception e) {
			return "{}";
		}
	}

	public static String gecmis(Context c) {
		return c.getSharedPreferences("arac_surus", Context.MODE_PRIVATE).getString("gecmis", "[]");
	}

	public static boolean ayar(Context c, String ad) {
		return c.getSharedPreferences("arac_surus", Context.MODE_PRIVATE).getBoolean(ad, true);
	}

	public static void ayarla(Context c, String ad, boolean v) {
		c.getSharedPreferences("arac_surus", Context.MODE_PRIVATE).edit().putBoolean(ad, v).apply();
	}

	public static void molaDkAyarla(Context c, int dk) {
		c.getSharedPreferences("arac_surus", Context.MODE_PRIVATE).edit().putInt("molaDk", dk).apply();
		SurusTakip t = aktif;
		if (t != null) {
			try {
				t.y.put("uyarildi", false);
			} catch (Exception ignore) {
			}
		}
	}

	/** Son yolculuğun kısa özeti (sabah selamı için), yoksa null. */
	public static String sonOzet(Context c) {
		try {
			JSONArray l = new JSONArray(gecmis(c));
			return (l.length() > 0) ? ozet(l.getJSONObject(0)) : null;
		} catch (Exception e) {
			return null;
		}
	}
}
