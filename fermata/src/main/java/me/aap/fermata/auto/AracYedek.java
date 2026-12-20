package me.aap.fermata.auto;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import me.aap.utils.log.Log;

/**
 * Araç Medya: yedekleme ve geri yükleme. Tek bir .zip dosyası:
 * - shared_prefs/*.xml  (Fermata ve Araç Medya ayarları, favoriler, klasörler, yolculuk geçmişi)
 * - files/youtube/*     (YouTube geçmişi)
 * - sayfa.json          (sayfaların kendi ayarları: kısayollar, kart sırası, ev, tema…)
 */
public final class AracYedek {
	private static final String BEKLEYEN = "yedek_sayfa.json";

	private AracYedek() {
	}

	/** Yedeği İndirilenler/AracMedya klasörüne yazar; dosyanın görünen yolunu döner. */
	public static String kaydet(Context c, String sayfaJson) throws Exception {
		String ad = "AracMedya-yedek-" + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(new Date()) + ".zip";
		OutputStream out;
		if (Build.VERSION.SDK_INT >= 29) {
			ContentValues v = new ContentValues();
			v.put(MediaStore.Downloads.DISPLAY_NAME, ad);
			v.put(MediaStore.Downloads.MIME_TYPE, "application/zip");
			v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/AracMedya");
			Uri u = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
			if (u == null) throw new Exception("Dosya oluşturulamadı");
			out = c.getContentResolver().openOutputStream(u);
		} else {
			File d = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "AracMedya");
			//noinspection ResultOfMethodCallIgnored
			d.mkdirs();
			out = new FileOutputStream(new File(d, ad));
		}
		if (out == null) throw new Exception("Dosya açılamadı");
		try (ZipOutputStream z = new ZipOutputStream(out)) {
			File prefs = new File(c.getApplicationInfo().dataDir, "shared_prefs");
			File[] l = prefs.listFiles();
			if (l != null) for (File f : l) {
				if (f.getName().endsWith(".xml") && !f.getName().startsWith("WebView")) ekle(z, "shared_prefs/" + f.getName(), f);
			}
			File[] yt = new File(c.getFilesDir(), "youtube").listFiles();
			if (yt != null) for (File f : yt) if (f.isFile()) ekle(z, "files/youtube/" + f.getName(), f);
			z.putNextEntry(new ZipEntry("sayfa.json"));
			z.write(sayfaJson.getBytes(StandardCharsets.UTF_8));
			z.closeEntry();
		}
		return "İndirilenler/AracMedya/" + ad;
	}

	private static void ekle(ZipOutputStream z, String ad, File f) throws Exception {
		z.putNextEntry(new ZipEntry(ad));
		try (InputStream in = new FileInputStream(f)) {
			byte[] b = new byte[16384];
			for (int n; (n = in.read(b)) > 0; ) z.write(b, 0, n);
		}
		z.closeEntry();
	}

	/** Seçilen yedeği açar: ayar dosyalarını yerine koyar, sayfa ayarlarını bekletir. Sonra uygulama yeniden başlamalı. */
	public static void geriYukle(Context c, Uri u) throws Exception {
		File veri = new File(c.getApplicationInfo().dataDir);
		File prefs = new File(veri, "shared_prefs"), yt = new File(c.getFilesDir(), "youtube");
		int sayi = 0;
		boolean sayfa = false;
		try (InputStream in = c.getContentResolver().openInputStream(u); ZipInputStream z = new ZipInputStream(in)) {
			for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
				String ad = e.getName();
				if (e.isDirectory() || ad.contains("..")) continue;
				File hedef;
				if (ad.startsWith("shared_prefs/") && ad.endsWith(".xml")) {
					String dosya = ad.substring(13);
					// Eski paket adıyla (me.aap.fermata.auto.aracmedya) alınmış yedek: varsayılan ayar dosyası yeni ada taşınır
					if (dosya.endsWith("_preferences.xml") && !dosya.equals(c.getPackageName() + "_preferences.xml")
							&& dosya.startsWith("me.aap.fermata")) dosya = c.getPackageName() + "_preferences.xml";
					hedef = new File(prefs, dosya);
				}
				else if (ad.startsWith("files/youtube/")) hedef = new File(yt, ad.substring(14));
				else if (ad.equals("sayfa.json")) {
					hedef = new File(c.getFilesDir(), BEKLEYEN);
					sayfa = true;
				} else continue;
				if (hedef.getName().isEmpty() || hedef.getName().contains("/")) continue;
				//noinspection ResultOfMethodCallIgnored
				hedef.getParentFile().mkdirs();
				try (OutputStream out = new FileOutputStream(hedef)) {
					byte[] b = new byte[16384];
					for (int n; (n = z.read(b)) > 0; ) out.write(b, 0, n);
				}
				sayi++;
			}
		}
		if ((sayi == 0) || !sayfa) throw new Exception("Bu dosya bir Araç Medya yedeği değil");
		Log.i("Yedek geri yuklendi: ", sayi, " dosya");
	}

	/** Geri yüklemeden sonra sayfalara uygulanacak ayarlar (bir kez), yoksa "". */
	public static String bekleyen(Context c, boolean sil) {
		File f = new File(c.getFilesDir(), BEKLEYEN);
		if (!f.isFile()) return "";
		try (InputStream in = new FileInputStream(f)) {
			ByteArrayOutputStream b = new ByteArrayOutputStream();
			byte[] buf = new byte[16384];
			for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
			return b.toString("UTF-8");
		} catch (Exception e) {
			return "";
		} finally {
			//noinspection ResultOfMethodCallIgnored
			if (sil) f.delete();
		}
	}

	/** Uygulamayı kapatıp 1 saniye sonra yeniden açar (geri yüklenen ayarlar okunsun diye). */
	public static void yenidenBaslat(Context c) {
		Intent i = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
		if (i != null) {
			i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
			PendingIntent p = PendingIntent.getActivity(c, 7, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_CANCEL_CURRENT);
			AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
			if (am != null) am.set(AlarmManager.RTC, System.currentTimeMillis() + 1000, p);
		}
		System.exit(0);
	}

	private static final String ESKI_PAKET = "me.aap.fermata.auto.aracmedya";

	/**
	 * Eski paket adıyla (me.aap.fermata.auto.aracmedya) alınmış yedekten gelen ayarlarda klasör ve
	 * liste yolları eski paketin klasörünü gösterir (ör. Türk Radyoları, YouTube listesi). Uygulama
	 * açılırken, ayarlar okunmadan önce bu yolları yeni pakete çevirir.
	 */
	public static void eskiPaketTasi(android.content.Context c) {
		try {
			String yeni = c.getPackageName();
			if (ESKI_PAKET.equals(yeni)) return;
			File dizin = new File(c.getApplicationInfo().dataDir, "shared_prefs");
			File[] l = dizin.listFiles();
			if (l == null) return;
			for (File f : l) {
				if (!f.getName().endsWith(".xml")) continue;
				String ic = new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8);
				File hedef = f.getName().startsWith(ESKI_PAKET) ? new File(dizin, f.getName().replace(ESKI_PAKET, yeni)) : f;
				if (!ic.contains(ESKI_PAKET) && (hedef == f)) continue;
				if ((hedef != f) && hedef.isFile()) continue; // yeni ad zaten var, ellemeyelim
				java.nio.file.Files.write(hedef.toPath(), ic.replace(ESKI_PAKET, yeni).getBytes(java.nio.charset.StandardCharsets.UTF_8));
				if (hedef != f) f.delete();
				android.util.Log.w("AracTani", "eski paket yolu tasindi: " + f.getName());
			}
		} catch (Throwable err) {
			android.util.Log.w("AracTani", "eski paket tasima hatasi: " + err);
		}
	}
}
