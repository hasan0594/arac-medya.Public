package me.aap.fermata.auto;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;

import me.aap.utils.log.Log;
import rikka.shizuku.Shizuku;

/**
 * Araç Medya: telefon kilitliyken arabada çalışma.
 * 1) Kilit durumu ve Akıllı Kilit yönlendirmesi.
 * 2) Shizuku hazırsa: ekran paylaşımı izni kalıcı verilir (her seferinde onay sorulmaz).
 */
public final class AracKilit {
	private static final int SHIZUKU_ISTEK = 4711;

	private AracKilit() {
	}

	/** {"guvenli": PIN/desen var mı, "kilitli": şu an kilitli mi, "shizuku": durum, "izinler": verildi mi} */
	public static String durum(Context c) {
		try {
			KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
			return new JSONObject()
					.put("guvenli", (km != null) && km.isDeviceSecure())
					.put("kilitli", (km != null) && km.isKeyguardLocked())
					.put("shizuku", shizukuDurum(c))
					.put("izinler", c.getSharedPreferences("arac_kilit", Context.MODE_PRIVATE).getBoolean("izinler", false))
					.toString();
		} catch (Exception e) {
			return "{}";
		}
	}

	/** "yok" (kurulu değil), "kapali" (çalışmıyor), "izinsiz", "hazir" */
	public static String shizukuDurum(Context c) {
		try {
			c.getPackageManager().getPackageInfo("moe.shizuku.privileged.api", 0);
		} catch (PackageManager.NameNotFoundException e) {
			return "yok";
		}
		try {
			if (!Shizuku.pingBinder()) return "kapali";
			if (Shizuku.isPreV11()) return "kapali";
			return (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) ? "hazir" : "izinsiz";
		} catch (Throwable err) {
			return "kapali";
		}
	}

	/** Shizuku'dan izin ister; izin gelince kalıcı izinleri verir. */
	public static void shizukuIzinIste(Context c) {
		Context app = c.getApplicationContext();
		try {
			if (!Shizuku.pingBinder()) return;
			if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
				new Thread(() -> izinleriVer(app), "AracShizuku").start();
				return;
			}
			Shizuku.addRequestPermissionResultListener(new Shizuku.OnRequestPermissionResultListener() {
				@Override
				public void onRequestPermissionResult(int requestCode, int grantResult) {
					Shizuku.removeRequestPermissionResultListener(this);
					if ((requestCode == SHIZUKU_ISTEK) && (grantResult == PackageManager.PERMISSION_GRANTED))
						new Thread(() -> izinleriVer(app), "AracShizuku").start();
				}
			});
			Shizuku.requestPermission(SHIZUKU_ISTEK);
		} catch (Throwable err) {
			Log.e(err, "Shizuku izni istenemedi");
		}
	}

	/**
	 * Kabuk yetkisiyle: ekran paylaşımı (PROJECT_MEDIA) ve diğer uygulamaların üstünde gösterme
	 * kalıcı izin; ayar yazma izni. Böylece arabada yansıtma için telefonda onay çıkmaz.
	 */
	static void izinleriVer(Context c) {
		String p = c.getPackageName();
		boolean tamam = calistir("appops set " + p + " PROJECT_MEDIA allow");
		calistir("appops set " + p + " SYSTEM_ALERT_WINDOW allow");
		calistir("appops set " + p + " WRITE_SETTINGS allow");
		calistir("pm grant " + p + " android.permission.WRITE_SECURE_SETTINGS");
		magazayaIsaretle(c);
		c.getSharedPreferences("arac_kilit", Context.MODE_PRIVATE).edit().putBoolean("izinler", tamam).apply();
		Log.i("Shizuku izinleri verildi: ", tamam);
	}

	/** Shizuku ile kabuk komutu çalıştırır (Shizuku.newProcess, 13.x'te gizli olduğu için yansıma ile). */
	public static boolean calistir(String komut) {
		try {
			Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
			m.setAccessible(true);
			Process pr = (Process) m.invoke(null, new String[]{"sh", "-c", komut}, null, null);
			StringBuilder sb = new StringBuilder();
			try (BufferedReader r = new BufferedReader(new InputStreamReader(pr.getErrorStream()))) {
				for (String s; (s = r.readLine()) != null; ) sb.append(s).append('\n');
			}
			int kod = pr.waitFor();
			if (kod != 0) Log.w("Komut basarisiz (", kod, "): ", komut, " ", sb);
			return kod == 0;
		} catch (Throwable err) {
			Log.e(err, "Komut calistirilamadi: ", komut);
			return false;
		}
	}

	public static final String MAGAZA = "com.android.vending";

	/** Uygulamayı kuran paket (Android Auto gerçek arabada Play Store dışından kurulan video uygulamalarını gizler). */
	public static String kurucu(Context c) {
		try {
			PackageManager pm = c.getPackageManager();
			if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
				String s = pm.getInstallSourceInfo(c.getPackageName()).getInstallingPackageName();
				return (s == null) ? "" : s;
			}
			String s = pm.getInstallerPackageName(c.getPackageName());
			return (s == null) ? "" : s;
		} catch (Throwable err) {
			return "";
		}
	}

	public static boolean magazadanMi(Context c) {
		return MAGAZA.equals(kurucu(c));
	}

	/**
	 * Shizuku ile kurucuyu Play Store olarak işaretler (arabada görünmesi için). Önce yeniden kurmadan
	 * "pm set-installer" dener; olmazsa kendi APK'sını "-i com.android.vending" ile yeniden kurar
	 * (uygulama bir an kapanıp açılır). Arka planda çağırın.
	 */
	public static boolean magazayaIsaretle(Context c) {
		if (magazadanMi(c)) return true;
		if (!"hazir".equals(shizukuDurum(c))) return false;
		String p = c.getPackageName();
		if (calistir("pm set-installer " + p + " " + MAGAZA) && magazadanMi(c)) {
			Log.i("Kurucu Play Store yapildi (set-installer)");
			return true;
		}
		String apk = c.getApplicationInfo().sourceDir;
		String tmp = "/data/local/tmp/arac-medya.apk";
		boolean ok = calistir("cp '" + apk + "' " + tmp + " && pm install -r -i " + MAGAZA + " " + tmp + " ; rm -f " + tmp);
		Log.i("Kurucu Play Store yeniden kurulum: ", ok);
		return ok;
	}

	/** Uygulama açılışında: Shizuku hazırsa ve kurucu Play Store değilse düzelt (her güncellemeden sonra). */
	public static void acilistaDenetle(Context c) {
		Context app = c.getApplicationContext();
		new Thread(() -> {
			try {
				Thread.sleep(8000);
				if (!magazadanMi(app) && "hazir".equals(shizukuDurum(app))) magazayaIsaretle(app);
			} catch (Throwable ignore) {
			}
		}, "AracMagaza").start();
	}

	/** Telefonda: kilit ekranı / Akıllı Kilit ayarları. */
	public static void kilitAyarlari(Context c) {
		Intent[] adaylar = {
				new Intent("android.settings.SECURITY_SETTINGS"),
				new Intent(android.provider.Settings.ACTION_SETTINGS)};
		for (Intent i : adaylar) {
			try {
				i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
				c.getApplicationContext().startActivity(i);
				return;
			} catch (Exception ignore) {
			}
		}
	}

	/** Telefonda Shizuku'yu açar; kurulu değilse Play Store sayfasını. */
	public static void shizukuAc(Context c) {
		Context app = c.getApplicationContext();
		Intent i = app.getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
		if (i == null) i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=moe.shizuku.privileged.api"));
		i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
		try {
			app.startActivity(i);
		} catch (Exception e) {
			Log.e(e);
		}
	}
}
