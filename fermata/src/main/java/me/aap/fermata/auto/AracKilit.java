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
		kisitliAyarlar(c);
		magazayaIsaretle(c);
		c.getSharedPreferences("arac_kilit", Context.MODE_PRIVATE).edit().putBoolean("izinler", tamam).apply();
		Log.i("Shizuku izinleri verildi: ", tamam);
	}

	/**
	 * Telefonun yükleyicisiyle kurulunca Android "kısıtlı ayar" koyar: erişilebilirlik hizmeti kapanır
	 * ("Uygulamanın erişimi reddedildi"). Kısıtı kaldırır, hizmeti yeniden açar, yansıtma iznini tazeler.
	 */
	static void kisitliAyarlar(Context c) {
		String p = c.getPackageName();
		calistir("appops set " + p + " ACCESS_RESTRICTED_SETTINGS allow");
		calistir("appops set " + p + " PROJECT_MEDIA allow");
		String hiz = p + "/tr.hasan.arac.AracErisim";
		String mevcut = cikti("settings get secure enabled_accessibility_services").trim();
		if ("null".equals(mevcut)) mevcut = "";
		if (!mevcut.contains(hiz)) {
			String yeni = mevcut.isEmpty() ? hiz : mevcut + ":" + hiz;
			calistir("settings put secure enabled_accessibility_services '" + yeni + "'");
			calistir("settings put secure accessibility_enabled 1");
			android.util.Log.w("AracTani", "erisilebilirlik yeniden acildi");
		}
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

	/** Kurulumu başlatan paket (Android Auto artık bunu da denetliyor: kabuk/adb olunca gizliyor). */
	public static String baslatan(Context c) {
		try {
			if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
				String s = c.getPackageManager().getInstallSourceInfo(c.getPackageName()).getInitiatingPackageName();
				return (s == null) ? "" : s;
			}
		} catch (Throwable ignore) {
		}
		return "";
	}

	/** Android Auto'nun kabul ettiği kurulum kaynağı: kurucu Play Store ve kurulumu kabuk/adb başlatmamış. */
	public static boolean magazadanMi(Context c) {
		if (!MAGAZA.equals(kurucu(c))) return false;
		String b = baslatan(c);
		return !b.isEmpty() && !"com.android.shell".equals(b) && !c.getPackageName().equals(b);
	}

	/** Görünürlük testi: insan okuyabileceği tek satır. */
	public static String gorunurlukTesti(Context c) {
		String k = kurucu(c), b = baslatan(c);
		if (magazadanMi(c)) return "Tamam ✓ Kurucu Play Store, başlatan " + b + ". Android Auto arabada gösterir.";
		if (!MAGAZA.equals(k)) return "Gizlenir: kurucu " + (k.isEmpty() ? "bilinmiyor" : k) + " (Play Store olmalı).";
		return "Gizlenir: kurulumu " + ("com.android.shell".equals(b) ? "kabuk/adb" : (b.isEmpty() ? "bilinmeyen" : b)) + " başlatmış; Android Auto bunu kabul etmiyor.";
	}

	private static String cikti(String komut) {
		try {
			Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
			m.setAccessible(true);
			Process pr = (Process) m.invoke(null, new String[]{"sh", "-c", komut}, null, null);
			StringBuilder sb = new StringBuilder();
			try (BufferedReader r = new BufferedReader(new InputStreamReader(pr.getInputStream()))) {
				for (String s; (s = r.readLine()) != null; ) sb.append(s).append('\n');
			}
			pr.waitFor();
			return sb.toString();
		} catch (Throwable err) {
			return "";
		}
	}

	private static volatile boolean onariliyor;

	private static String yazilar(String xml) {
		StringBuilder sb = new StringBuilder();
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("text=\"([^\"]+)\"").matcher(xml);
		while (m.find() && (sb.length() < 300)) sb.append(m.group(1)).append(" | ");
		return sb.toString();
	}

	/**
	 * İkinci adım (Mola'daki gibi): kurulumu telefonun yükleyicisi başlatmışsa yalnızca kurucuyu
	 * Play Store yapar. Başlatan değişmez, yeniden kurulum gerekmez, sessizdir.
	 */
	static boolean kurucuDuzelt(Context c) {
		String b = baslatan(c);
		if (b.isEmpty() || "com.android.shell".equals(b) || c.getPackageName().equals(b)) return false;
		if (MAGAZA.equals(kurucu(c))) return true;
		String o = cikti("pm set-installer " + c.getPackageName() + " " + MAGAZA + " 2>&1");
		boolean ok = false;
		for (int i = 0; (i < 10) && !ok; i++) {
			ok = MAGAZA.equals(kurucu(c));
			if (!ok) try {
				Thread.sleep(300);
			} catch (InterruptedException ignore) {
			}
		}
		String ilk = o.trim();
		int nl = ilk.indexOf('\n');
		if (nl > 0) ilk = ilk.substring(0, nl);
		android.util.Log.w("AracTani", "onarim: kurucu duzeltme " + (ok ? "tamam" : "olmadi") + " " + ilk);
		return ok;
	}

	/**
	 * Mola'nın "Shizuku ile onar" yöntemi: kendi APK'sını telefonun kendi yükleyicisiyle, kurucu olarak
	 * Play Store bildirerek yeniden kurar (ayarlar kalır). Yükleyicideki "Güncelle" düğmesine kendisi basar.
	 * Sonuç: kurucu = Play Store, başlatan = telefonun yükleyicisi (kabuk değil). Arka planda çağırın.
	 */
	public static boolean magazayaIsaretle(Context c) {
		if (magazadanMi(c)) return true;
		if (!"hazir".equals(shizukuDurum(c)) || onariliyor) return false;
		// Önce sessiz yolu dene (bazı telefonlarda izin verilmiyor, o zaman yükleyiciyle yeniden kurulur)
		if (kurucuDuzelt(c)) return true;
		return yukleyiciIleKur(c, "base.apk");
	}

	/**
	 * APK'yı (base.apk = kendisi, guncel.apk = indirilen güncelleme) telefonun Paket yükleyicisiyle,
	 * kurucu Play Store olarak kurar ve "Güncelle"ye kendisi basar. Böylece güncelleme görünürlüğü bozmaz.
	 */
	public static boolean yukleyiciIleKur(Context c, String dosya) {
		if (!"hazir".equals(shizukuDurum(c)) || onariliyor) return false;
		onariliyor = true;
		try {
			String uri = "content://" + c.getPackageName() + ".apk/" + dosya;
			calistir("am start -a android.intent.action.VIEW -t application/vnd.android.package-archive -d '" + uri + "'"
					+ " --es android.intent.extra.INSTALLER_PACKAGE_NAME " + MAGAZA
					+ " --ez android.intent.extra.NOT_UNKNOWN_SOURCE true -f 0x10000001 -p com.google.android.packageinstaller");
			android.util.Log.w("AracTani", "onarim: yukleyici acildi");
			// Yükleyicideki onay düğmesine bas (en fazla 20 sn)
			String[] adlar = {"Güncelle", "GÜNCELLE", "Update", "UPDATE", "Yükle", "YÜKLE", "Install", "INSTALL",
					"Yine de yükle", "Install anyway", "Yine de güncelle", "Update anyway", "Taramadan yükle", "Install without scanning"};
			for (int i = 0; i < 30; i++) {
				Thread.sleep(1500);
				// Ekranı sadece yükleyici öndeyken tara (uiautomator ağırdır, telefonu dondurmasın)
				String odak = cikti("dumpsys window | grep -m1 mCurrentFocus");
				if (!odak.contains("packageinstaller")) continue;
				String x = cikti("uiautomator dump --compressed /data/local/tmp/arac_ui.xml >/dev/null 2>&1; cat /data/local/tmp/arac_ui.xml");
				for (String ad : adlar) {
					int t = x.indexOf("text=\"" + ad + "\"");
					if (t < 0) continue;
					int bb = x.indexOf("bounds=\"[", t);
					if (bb < 0) continue;
					java.util.regex.Matcher mm = java.util.regex.Pattern.compile("\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]").matcher(x.substring(bb));
					if (!mm.find()) continue;
					int cx = (Integer.parseInt(mm.group(1)) + Integer.parseInt(mm.group(3))) / 2;
					int cy = (Integer.parseInt(mm.group(2)) + Integer.parseInt(mm.group(4))) / 2;
					calistir("input tap " + cx + " " + cy);
					android.util.Log.w("AracTani", "onarim: '" + ad + "' basildi " + cx + "," + cy);
					return true;
				}
			}
			android.util.Log.w("AracTani", "onarim: dugme bulunamadi; ekrandaki yazilar: " + yazilar(cikti("uiautomator dump /data/local/tmp/arac_ui.xml >/dev/null 2>&1; cat /data/local/tmp/arac_ui.xml")));
			return false;
		} catch (Throwable err) {
			android.util.Log.w("AracTani", "onarim hatasi: " + err);
			return false;
		} finally {
			onariliyor = false;
		}
	}

	/** Uygulama açılışında: Shizuku hazırsa ve kurulum kaynağı uygun değilse (ör. güncellemeden sonra) onar. */
	public static void acilistaDenetle(Context c) {
		Context app = c.getApplicationContext();
		new Thread(() -> {
			try {
				Thread.sleep(8000);
				android.util.Log.w("AracTani", "gorunurluk: " + gorunurlukTesti(app));
				// Güncellemeden sonra Shizuku bağlantısı geç gelebilir: 2 dakikaya kadar bekle
				String z = shizukuDurum(app);
				for (int i = 0; (i < 40) && !"hazir".equals(z); i++) {
					Thread.sleep(3000);
					z = shizukuDurum(app);
				}
				android.util.Log.w("AracTani", "shizuku: " + z);
				if (!"hazir".equals(z)) {
					AdbYerel.shizukuBaslat(app, "acilis");
					return;
				}
				kisitliAyarlar(app);
				if (magazadanMi(app)) return;
				if (kurucuDuzelt(app)) {
					android.util.Log.w("AracTani", "gorunurluk: " + gorunurlukTesti(app));
					return;
				}
				// Her sürümde en fazla bir kez kendiliğinden dene (yükleyici ekranı tekrar tekrar açılmasın)
				var sp = app.getSharedPreferences("arac_kilit", Context.MODE_PRIVATE);
				long surum = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).getLongVersionCode();
				if (sp.getLong("onarimSurum", 0) == surum) return;
				sp.edit().putLong("onarimSurum", surum).apply();
				magazayaIsaretle(app);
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
