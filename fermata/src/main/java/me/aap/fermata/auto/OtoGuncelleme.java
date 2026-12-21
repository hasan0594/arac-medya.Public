package me.aap.fermata.auto;

import static android.os.Build.VERSION.SDK_INT;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.app.NotificationCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

import me.aap.fermata.BuildConfig;
import me.aap.fermata.R;
import me.aap.utils.log.Log;
import me.aap.utils.collection.NaturalOrderComparator;

/**
 * Araç Medya: otomatik güncelleme.
 * <p>
 * GitHub'daki son sürümü kontrol eder, APK'yi arka planda indirir ve Android'in
 * PackageInstaller'ı ile kurar. İlk güncellemede Android bir kez onay isteyebilir; ondan
 * sonra uygulama kendi güncelleyicisi olur ve güncellemeler sorulmadan kurulur.
 * <p>
 * Sürüş sırasında müzik kesilmesin diye kurulum yalnızca telefonda uygulama açıldığında
 * ya da araba bağlantısı bittikten sonra yapılır; araba bağlıyken sadece indirilir.
 */
public class OtoGuncelleme extends BroadcastReceiver {
	private static final String API = "https://api.github.com/repos/hasan0594/arac-medya.Public/releases/latest";
	private static final String KANAL = "arac_medya_guncelleme";
	private static final String ISLEM = "me.aap.fermata.auto.GUNCELLEME_SONUCU";
	private static final long KONTROL_ARALIGI = 30L * 60 * 1000; // 30 dakika
	private static volatile boolean calisiyor;
	/** Son durum: "", "denetleniyor", "indiriliyor", "guncel", "hata". */
	private static volatile String durum = "";
	/** Son hatanın Türkçe açıklaması (Ayarlar'da gösterilir). */
	private static volatile String sonHata = "";

	public static String hata() {
		return sonHata;
	}

	public static String durum() {
		return calisiyor ? (durum.isEmpty() ? "denetleniyor" : durum) : durum;
	}

	/**
	 * Kullanıcı "Güncellemeleri denetle" dediğinde: 3 saat sınırını yok sayıp hemen bakar.
	 */
	public static void simdiDenetle(Context c) {
		Context ctx = c.getApplicationContext();
		ctx.getSharedPreferences("oto_guncelleme", Context.MODE_PRIVATE).edit().remove("son_kontrol").apply();
		durum = "denetleniyor";
		kontrolEt(ctx, false);
	}

	/**
	 * Yeni sürüm varsa indirir; kur=true ise ardından kurar.
	 */
	public static void kontrolEt(Context c, boolean kur) {
		if (!BuildConfig.AUTO) return;
		Context ctx = c.getApplicationContext();
		if (calisiyor) return;
		calisiyor = true;
		new Thread(() -> {
			try {
				File apk = indir(ctx);
				if (apk == null && bekleyen(ctx) == null && durum.equals("denetleniyor")) durum = "guncel";
				if ((apk != null) && kur) {
					// İlk seferde "bu kaynaktan uygulama yükle" izni gerekir
					if ((SDK_INT >= Build.VERSION_CODES.O) && !ctx.getPackageManager().canRequestPackageInstalls()) {
						kurmaIzniIste(ctx);
					} else {
						yukle(ctx, apk);
					}
				}
			} catch (Throwable ex) {
				Log.e(ex, "Oto guncelleme basarisiz");
				String m = String.valueOf(ex.getMessage());
				if (m.contains("HTTP 403") || m.contains("HTTP 429")) sonHata = "GitHub şu an çok sık sorgulandı, biraz sonra tekrar dene";
				else if ((ex instanceof java.net.UnknownHostException) || (ex instanceof java.net.SocketTimeoutException)
						|| (ex instanceof java.net.ConnectException)) sonHata = "İnternete ulaşılamadı";
				else sonHata = ex.getClass().getSimpleName() + ": " + m;
				durum = "hata";
			} finally {
				calisiyor = false;
			}
		}, "OtoGuncelleme").start();
	}

	/**
	 * Daha önce indirilmiş ve bekleyen bir güncelleme varsa kurar.
	 */
	public static void bekleyeniKur(Context c) {
		if (!BuildConfig.AUTO) return;
		Context ctx = c.getApplicationContext();
		File apk = bekleyen(ctx);
		if (apk == null) return;
		new Thread(() -> {
			try {
				yukle(ctx, apk);
			} catch (Throwable ex) {
				Log.e(ex, "Bekleyen guncelleme kurulamadi");
			}
		}, "OtoGuncellemeKur").start();
	}

	/**
	 * İndirilmiş ve kurulmayı bekleyen sürüm (yoksa boş metin).
	 */
	public static String bekleyenSurum(Context c) {
		File f = bekleyen(c.getApplicationContext());
		return (f == null) ? "" : f.getName().substring(0, f.getName().length() - 4);
	}

	/**
	 * Kullanıcı "Kur"a bastığında: izin yoksa izin ekranını açar, varsa bekleyeni kurar.
	 */
	public static void simdiKur(Context c) {
		Context ctx = c.getApplicationContext();
		File apk = bekleyen(ctx);
		if (apk == null) {
			simdiDenetle(ctx);
			return;
		}
		// Shizuku hazırsa: yükleyiciyi kabuktan aç (ancak o zaman Play Store kaynağı kabul ediliyor)
		if ("hazir".equals(AracKilit.shizukuDurum(ctx))) {
			tr.hasan.arac.ApkSaglayici.guncel = apk;
			new Thread(() -> {
				boolean ok = AracKilit.yukleyiciIleKur(ctx, "guncel.apk");
				android.util.Log.w("AracTani", "guncelleme yukleyiciyle (kur): " + ok);
			}, "AracGuncelleKur").start();
			return;
		}
		// Kullanıcı bastığı için Android'in kendi kurulum ekranını aç: "Güncelle"ye basılır.
		// (Bilinmeyen kaynak izni gerekiyorsa bu ekran kendisi sorar.)
		try {
			Uri u = androidx.core.content.FileProvider.getUriForFile(ctx,
					ctx.getPackageName() + ".FileProvider", apk);
			// Android Auto, mağaza dışı araç uygulamalarını yükleyicisine göre gizler. Kurulumu
			// "Play Store'dan" olarak işaretle (Fermata ve KingInstaller'ın yöntemi), yoksa güncellemeden
			// sonra Araç Medya / Ayna / Tam Ekran Android Auto'da görünmez.
			@SuppressWarnings("deprecation")
			Intent i = new Intent(Intent.ACTION_INSTALL_PACKAGE);
			i.setDataAndType(u, "application/vnd.android.package-archive");
			i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
			i.putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true);
			i.putExtra(Intent.EXTRA_INSTALLER_PACKAGE_NAME, "com.android.vending");
			i.putExtra(Intent.EXTRA_RETURN_RESULT, false);
			ctx.startActivity(i);
		} catch (Exception ex) {
			Log.e(ex, "Kurulum ekrani acilamadi");
		}
	}

	/**
	 * Uygulamanın kendini kurmasına izin verilmemişse ayar ekranını açar.
	 */
	public static void kurmaIzniIste(Context ctx) {
		if (SDK_INT < Build.VERSION_CODES.O) return;
		if (ctx.getPackageManager().canRequestPackageInstalls()) return;
		try {
			Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
					Uri.parse("package:" + ctx.getPackageName()));
			i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
			ctx.startActivity(i);
		} catch (Exception ex) {
			Log.e(ex, "Kurma izni ekrani acilamadi");
		}
	}

	private static File klasor(Context ctx) {
		File ext = ctx.getExternalFilesDir("guncelleme");
		File d = (ext != null) ? ext : new File(ctx.getFilesDir(), "guncelleme");
		//noinspection ResultOfMethodCallIgnored
		d.mkdirs();
		return d;
	}

	/**
	 * Dosya eksiksiz ve bu uygulamanın beklenen sürümü mü? (Yarım ya da bozuk APK kurulum
	 * ekranında "paketin ayrıştırılmasında sorun" hatası verir.)
	 */
	private static boolean saglam(Context ctx, File f, String surum) {
		try {
			android.content.pm.PackageInfo pi = ctx.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
			if (pi == null) return false;
			if (!ctx.getPackageName().equals(pi.packageName)) return false;
			return surum.equals(pi.versionName);
		} catch (Exception ex) {
			return false;
		}
	}

	/** Boyut ve SHA-256 parmak izi beklenenle aynı mı? Bilgi yoksa (eski sürümler) geçer. */
	private static boolean dogrula(File f, String sha, long boyut) {
		if ((boyut > 0) && (f.length() != boyut)) return false;
		if ((sha == null) || sha.isEmpty()) return true;
		try (java.io.InputStream in = new java.io.FileInputStream(f)) {
			java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
			byte[] buf = new byte[1 << 16];
			for (int n; (n = in.read(buf)) > 0; ) md.update(buf, 0, n);
			StringBuilder sb = new StringBuilder();
			for (byte b : md.digest()) sb.append(String.format("%02x", b));
			return sb.toString().equalsIgnoreCase(sha);
		} catch (Exception ex) {
			Log.e(ex);
			return false;
		}
	}

	/** Sürümün doğrulama bilgisi (CI'ın yüklediği arac-guncelleme.json). Yoksa null. */
	@androidx.annotation.Nullable
	private static JSONObject dogrulamaBilgisi(String surum, String dosya) {
		try {
			JSONObject j = new JSONObject(oku("https://github.com/hasan0594/arac-medya.Public/releases/download/v" + surum + "/arac-guncelleme.json"));
			return j.optJSONObject(dosya);
		} catch (Exception ex) {
			return null;
		}
	}

	private static File bekleyen(Context ctx) {
		if (ctx.getSharedPreferences("oto_guncelleme", Context.MODE_PRIVATE).getLong("dm_id", -1) != -1) {
			return null; // indirme sürüyor
		}
		File[] files = klasor(ctx).listFiles((d, n) -> n.endsWith(".apk"));
		if (files == null) return null;
		File enYeni = null;
		String enYeniSurum = BuildConfig.VERSION_NAME;
		for (File f : files) {
			String v = f.getName().substring(0, f.getName().length() - 4);
			if (!saglam(ctx, f, v)) {
				Log.e("Indirilen guncelleme bozuk, siliniyor: ", f);
				//noinspection ResultOfMethodCallIgnored
				f.delete();
				continue;
			}
			if (NaturalOrderComparator.compareNatural(enYeniSurum, v) < 0) {
				enYeni = f;
				enYeniSurum = v;
			} else {
				//noinspection ResultOfMethodCallIgnored
				f.delete(); // eski ya da kurulmuş sürüm
			}
		}
		return enYeni;
	}

	private static File indir(Context ctx) throws Exception {
		File hazir = bekleyen(ctx);
		var prefs = ctx.getSharedPreferences("oto_guncelleme", Context.MODE_PRIVATE);
		long simdi = System.currentTimeMillis();

		// Android indirme yöneticisinde süren bir indirme var mı?
		long dmId = prefs.getLong("dm_id", -1);
		if ((hazir == null) && (dmId != -1)) {
			android.app.DownloadManager dm =
					(android.app.DownloadManager) ctx.getSystemService(Context.DOWNLOAD_SERVICE);
			int st = -1, neden = 0;
			long inen = 0, toplam = 0;
			try (android.database.Cursor cur = dm.query(new android.app.DownloadManager.Query().setFilterById(dmId))) {
				if ((cur != null) && cur.moveToFirst()) {
					st = cur.getInt(cur.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_STATUS));
					inen = cur.getLong(cur.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
					toplam = cur.getLong(cur.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
					neden = cur.getInt(cur.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_REASON));
				}
			}
			if (st == android.app.DownloadManager.STATUS_SUCCESSFUL) {
				String sv = prefs.getString("dm_surum", null);
				prefs.edit().remove("dm_id").remove("dm_surum").apply();
				if (sv != null) {
					File tmp = new File(klasor(ctx), sv + ".tmp");
					File apk = new File(klasor(ctx), sv + ".apk");
					String bekSha = prefs.getString("dm_sha", null);
					long bekBoy = prefs.getLong("dm_boyut", -1);
					prefs.edit().remove("dm_sha").remove("dm_boyut").apply();
					if (tmp.isFile() && !dogrula(tmp, bekSha, bekBoy)) {
						Log.e("Indirilen guncelleme dogrulanamadi, siliniyor: ", tmp);
						//noinspection ResultOfMethodCallIgnored
						tmp.delete();
						sonHata = "İndirilen dosya eksik ya da bozuk çıktı, yeniden indirilecek";
						durum = "hata";
						return null;
					}
					if (tmp.isFile() && (tmp.length() > 0)) {
						//noinspection ResultOfMethodCallIgnored
						apk.delete();
						if (!tmp.renameTo(apk)) Log.e("Indirilen dosya adlandirilamadi: ", tmp);
					}
				}
				durum = "";
				return bekleyen(ctx);
			} else if ((st == android.app.DownloadManager.STATUS_RUNNING) ||
					(st == android.app.DownloadManager.STATUS_PENDING) ||
					(st == android.app.DownloadManager.STATUS_PAUSED)) {
				durum = (toplam > 0) ? "indiriliyor " + (inen * 100 / toplam) : "indiriliyor";
				return null;
			} else {
				// Başarısız ya da silinmiş: temizle, yeniden denenecek
				if (st != -1) dm.remove(dmId);
				prefs.edit().remove("dm_id").apply();
				prefs.edit().remove("son_kontrol").apply();
				if (st == android.app.DownloadManager.STATUS_FAILED) {
					sonHata = switch (neden) {
						case android.app.DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Telefonda yer kalmadı";
						case android.app.DownloadManager.ERROR_HTTP_DATA_ERROR,
								android.app.DownloadManager.ERROR_CANNOT_RESUME -> "İndirme yarıda kesildi";
						case android.app.DownloadManager.ERROR_FILE_ERROR -> "Dosya yazılamadı";
						default -> "İndirme başarısız (kod " + neden + ")";
					};
					durum = "hata";
					return null;
				}
			}
		}
		if ((hazir == null) && (simdi - prefs.getLong("son_kontrol", 0) < KONTROL_ARALIGI)) {
			String bilinen = prefs.getString("son_bilinen", null);
			if ((bilinen != null) && (NaturalOrderComparator.compareNatural(BuildConfig.VERSION_NAME, bilinen) >= 0)) {
				durum = "guncel";
			}
			return null;
		}
		prefs.edit().putLong("son_kontrol", simdi).apply();

		// Önce github.com'un "en son sürüm" yönlendirmesine bak (API'nin sorgu sınırı yok);
		// olmazsa GitHub API'ye sor.
		String surum = sonSurumYonlendirme();
		JSONObject json = null;
		if (surum == null) {
			json = new JSONObject(oku(API));
			String tag = json.getString("tag_name").trim();
			surum = (tag.startsWith("v") || tag.startsWith("V")) ? tag.substring(1) : tag;
		}
		sonHata = "";
		prefs.edit().putString("son_bilinen", surum).apply();
		if (NaturalOrderComparator.compareNatural(BuildConfig.VERSION_NAME, surum) >= 0) {
			Log.i("Uygulama guncel: ", BuildConfig.VERSION_NAME);
			durum = "guncel";
			return null;
		}

		File hedef = new File(klasor(ctx), surum + ".apk");
		if (hedef.isFile()) return hedef;

		String ek = "armeabi-v7a".equals(Build.SUPPORTED_ABIS[0]) || "armeabi".equals(Build.SUPPORTED_ABIS[0])
				? "-arm.apk" : "-arm64.apk";
		String adres = null;
		if (json != null) {
			JSONArray assets = json.getJSONArray("assets");
			for (int i = 0; i < assets.length(); i++) {
				JSONObject a = assets.getJSONObject(i);
				if (a.getString("name").endsWith(ek)) adres = a.getString("browser_download_url");
			}
		} else {
			adres = "https://github.com/hasan0594/arac-medya.Public/releases/download/v" + surum + "/arac-medya-" + surum + ek;
		}
		if (adres == null) {
			sonHata = "Yeni sürümün dosyası henüz yüklenmemiş, birkaç dakika sonra tekrar dene";
			durum = "hata";
			return null;
		}

		// Yarım kalmış eski indirmeleri sil, yer kontrolü yap
		File[] eski = klasor(ctx).listFiles((d, n) -> n.endsWith(".tmp"));
		if (eski != null) for (File f : eski) //noinspection ResultOfMethodCallIgnored
			f.delete();
		if (klasor(ctx).getUsableSpace() < 400L * 1024 * 1024) {
			sonHata = "Telefonda yer az (en az 400 MB boş yer gerekli)";
			durum = "hata";
			return null;
		}

		// İndirmeyi Android'in indirme yöneticisine ver: kopmalarda devam eder, bildirimde ilerleme görünür
		Log.i("Yeni surum indiriliyor: ", surum);
		android.app.DownloadManager dm =
				(android.app.DownloadManager) ctx.getSystemService(Context.DOWNLOAD_SERVICE);
		android.app.DownloadManager.Request r = new android.app.DownloadManager.Request(Uri.parse(adres))
				.setTitle("Araç Medya " + surum)
				.setDescription("Güncelleme indiriliyor")
				.setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE)
				.setMimeType("application/vnd.android.package-archive")
				.setDestinationInExternalFilesDir(ctx, "guncelleme", surum + ".tmp");
		String dosyaAdi = adres.substring(adres.lastIndexOf('/') + 1);
		JSONObject dog = dogrulamaBilgisi(surum, dosyaAdi);
		long id = dm.enqueue(r);
		var ed = prefs.edit().putLong("dm_id", id).putString("dm_surum", surum);
		if (dog != null) ed.putString("dm_sha", dog.optString("sha256", "")).putLong("dm_boyut", dog.optLong("boyut", -1));
		ed.apply();
		durum = "indiriliyor";
		return null;
	}

	private static void yukle(Context ctx, File apk) throws IOException {
		// Araç Medya: Shizuku hazırsa telefonun yükleyicisiyle Play Store kaynaklı kur (arabada görünürlük bozulmaz)
		if ("hazir".equals(AracKilit.shizukuDurum(ctx))) {
			tr.hasan.arac.ApkSaglayici.guncel = apk;
			Context app = ctx.getApplicationContext();
			new Thread(() -> {
				boolean ok = AracKilit.yukleyiciIleKur(app, "guncel.apk");
				android.util.Log.w("AracTani", "guncelleme yukleyiciyle: " + ok);
			}, "AracGuncelleKur").start();
			return;
		}
		PackageInstaller pi = ctx.getPackageManager().getPackageInstaller();
		PackageInstaller.SessionParams p =
				new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
		p.setAppPackageName(ctx.getPackageName());
		if (SDK_INT >= Build.VERSION_CODES.S) {
			p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
		}



		int id = pi.createSession(p);
		try (PackageInstaller.Session s = pi.openSession(id)) {
			try (InputStream in = new FileInputStream(apk);
					 OutputStream out = s.openWrite("base.apk", 0, apk.length())) {
				byte[] buf = new byte[64 * 1024];
				for (int n; (n = in.read(buf)) != -1; ) out.write(buf, 0, n);
				s.fsync(out);
			}
			Intent cb = new Intent(ISLEM).setPackage(ctx.getPackageName());
			cb.setClass(ctx, tr.hasan.arac.AracGuncelleme.class);
			int flags = PendingIntent.FLAG_UPDATE_CURRENT;
			if (SDK_INT >= Build.VERSION_CODES.S) flags |= PendingIntent.FLAG_MUTABLE;
			PendingIntent sonuc = PendingIntent.getBroadcast(ctx, id, cb, flags);
			Log.i("Guncelleme kuruluyor: ", apk);
			s.commit(sonuc.getIntentSender());
		}
	}

	@Override
	public void onReceive(Context ctx, Intent intent) {
		int durum = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
		if (durum == PackageInstaller.STATUS_PENDING_USER_ACTION) {
			Intent onay = intent.getParcelableExtra(Intent.EXTRA_INTENT);
			if (onay == null) return;
			onay.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
			try {
				ctx.startActivity(onay);
			} catch (Exception ex) {
				Log.d("Onay ekrani dogrudan acilamadi, bildirim gonderiliyor");
			}
			bildir(ctx, onay);
		} else if (durum == PackageInstaller.STATUS_SUCCESS) {
			Log.i("Guncelleme kuruldu");
		} else {
			Log.e("Guncelleme kurulamadi: ", durum, " ",
					intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
		}
	}

	private static void bildir(Context ctx, Intent onay) {
		NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
		if (nm == null) return;
		if (SDK_INT >= Build.VERSION_CODES.O) {
			nm.createNotificationChannel(new NotificationChannel(KANAL, "Güncellemeler",
					NotificationManager.IMPORTANCE_HIGH));
		}
		int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
		PendingIntent pi = PendingIntent.getActivity(ctx, 7001, onay, flags);
		nm.notify(7001, new NotificationCompat.Builder(ctx, KANAL)
				.setSmallIcon(R.drawable.notification)
				.setContentTitle("Araç Medya güncellemesi hazır")
				.setContentText("Kurmak için dokunun")
				.setAutoCancel(true)
				.setContentIntent(pi)
				.build());
	}

	private static HttpURLConnection baglan(String adres) throws IOException {
		for (int i = 0; i < 5; i++) {
			HttpURLConnection c = (HttpURLConnection) new URL(adres).openConnection();
			c.setConnectTimeout(15000);
			c.setReadTimeout(30000);
			c.setInstanceFollowRedirects(false);
			c.setRequestProperty("User-Agent", "AracMedya/" + BuildConfig.VERSION_NAME);
			int kod = c.getResponseCode();
			if ((kod >= 300) && (kod < 400)) {
				String yeni = c.getHeaderField("Location");
				c.disconnect();
				if (yeni == null) throw new IOException("Yonlendirme adresi yok");
				adres = yeni;
				continue;
			}
			if (kod != 200) {
				c.disconnect();
				throw new IOException("HTTP " + kod + ": " + adres);
			}
			return c;
		}
		throw new IOException("Cok fazla yonlendirme");
	}

	/** github.com/.../releases/latest → .../releases/tag/v1.2.3 yönlendirmesinden sürüm. */
	private static String sonSurumYonlendirme() {
		try {
			HttpURLConnection c = (HttpURLConnection) new URL(
					"https://github.com/hasan0594/arac-medya.Public/releases/latest").openConnection();
			c.setConnectTimeout(15000);
			c.setReadTimeout(15000);
			c.setInstanceFollowRedirects(false);
			c.setRequestProperty("User-Agent", "AracMedya/" + BuildConfig.VERSION_NAME);
			int kod = c.getResponseCode();
			String yer = c.getHeaderField("Location");
			c.disconnect();
			if ((kod < 300) || (kod >= 400) || (yer == null)) return null;
			int i = yer.lastIndexOf("/tag/");
			if (i < 0) return null;
			String tag = java.net.URLDecoder.decode(yer.substring(i + 5), "UTF-8").trim();
			String s = (tag.startsWith("v") || tag.startsWith("V")) ? tag.substring(1) : tag;
			return s.matches("[0-9][0-9.]*") ? s : null;
		} catch (Exception ex) {
			Log.d("Yonlendirmeden surum alinamadi: ", ex);
			return null;
		}
	}

	private static String oku(String adres) throws IOException {
		HttpURLConnection c = baglan(adres);
		try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			byte[] buf = new byte[8192];
			for (int n; (n = in.read(buf)) != -1; ) out.write(buf, 0, n);
			return out.toString("UTF-8");
		} finally {
			c.disconnect();
		}
	}
}
