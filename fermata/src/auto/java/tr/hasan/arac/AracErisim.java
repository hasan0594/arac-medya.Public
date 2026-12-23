package tr.hasan.arac;

import android.accessibilityservice.GestureDescription;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.graphics.Path;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.SparseArray;
import android.view.Display;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import androidx.core.content.ContextCompat;

import java.util.ArrayDeque;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Araç Medya: Android Auto gerçek arabada me.aap.fermata.auto.* bileşenlerini gizliyor; kendi adımızla.
 * Ayrıca: araca bağlanınca Araç Medya'yı araç ekranında kendiliğinden aç (ayar arac_kilit/otoAc).
 */
public class AracErisim extends me.aap.fermata.auto.AccessibilityEventDispatcherService {
	private static final String T = "AracTani";
	private static final Pattern BASLATICI = Pattern.compile(
			"(?i).*(uygulama başlatıcı|uygulama baslatici|tüm uygulamalar|uygulamalar|app launcher|all apps|launcher).*");

	private final Handler h = new Handler(Looper.getMainLooper());
	private BroadcastReceiver alici;
	private DisplayManager.DisplayListener ekranDinle;
	private static int durum = -1;
	private static volatile boolean calisiyor, bagli;
	private int deneme;
	private boolean baslaticiAcildi;
	private String ad = "Araç Medya";

	@Override
	protected void onServiceConnected() {
		super.onServiceConnected();
		try {
			ad = String.valueOf(getApplicationInfo().loadLabel(getPackageManager()));
		} catch (Throwable ignore) {
		}
		alici = new BroadcastReceiver() {
			@Override
			public void onReceive(Context c, Intent i) {
				sorgula();
			}
		};
		try {
			ContextCompat.registerReceiver(this, alici,
					new IntentFilter("androidx.car.app.connection.action.CAR_CONNECTION_UPDATED"),
					ContextCompat.RECEIVER_EXPORTED);
		} catch (Throwable ex) {
			alici = null;
		}
		ekranDinle = new DisplayManager.DisplayListener() {
			public void onDisplayAdded(int id) {
				h.postDelayed(AracErisim.this::sorgula, 1500);
			}

			public void onDisplayRemoved(int id) {
				h.postDelayed(AracErisim.this::sorgula, 1500);
			}

			public void onDisplayChanged(int id) {
			}
		};
		try {
			((DisplayManager) getSystemService(DISPLAY_SERVICE)).registerDisplayListener(ekranDinle, h);
		} catch (Throwable ex) {
			ekranDinle = null;
		}
		durumYaz("erisim hazir");
		sorgula();
	}

	private void durumYaz(String d) {
		Log.w(T, "oto ac: " + d);
		String z = new java.text.SimpleDateFormat("dd.MM HH:mm:ss", java.util.Locale.ROOT).format(new java.util.Date());
		getSharedPreferences("arac_kilit", MODE_PRIVATE).edit().putString("otoAcDurum", z + " " + d).apply();
	}

	@Override
	public void onDestroy() {
		h.removeCallbacksAndMessages(null);
		try {
			if (alici != null) unregisterReceiver(alici);
		} catch (Throwable ignore) {
		}
		try {
			if (ekranDinle != null)
				((DisplayManager) getSystemService(DISPLAY_SERVICE)).unregisterDisplayListener(ekranDinle);
		} catch (Throwable ignore) {
		}
		super.onDestroy();
	}

	/** Android Auto bağlantı durumunu oku (0 yok, 2 Android Auto). */
	private void sorgula() {
		new Thread(() -> {
			int d = 0;
			try (Cursor c = getContentResolver().query(Uri.parse("content://androidx.car.app.connection"),
					new String[]{"CarConnectionState"}, null, null, null)) {
				if ((c != null) && c.moveToNext()) d = c.getInt(0);
			} catch (Throwable ignore) {
			}
			int son = d;
			h.post(() -> degisti(son));
		}, "AracOtoAc").start();
	}

	private void degisti(int d) {
		int once = durum;
		durum = d;
		if (d == once) return;
		durumYaz("baglanti " + once + " -> " + d);
		if (d != 2) {
			bagli = false;
			h.removeCallbacks(dene);
			return;
		}
		boolean acik = getSharedPreferences("arac_kilit", MODE_PRIVATE).getBoolean("otoAc", true);
		Log.w(T, "oto ac: araca baglandi, ayar=" + acik);
		// Arabanın USB'si Android Auto'ya geçince Shizuku düşebilir: hemen yeniden başlat
		try {
			if (!"hazir".equals(me.aap.fermata.auto.AracKilit.shizukuDurum(this)))
				me.aap.fermata.auto.AdbYerel.shizukuBaslat(getApplicationContext(), "oto ac");
		} catch (Throwable ignore) {
		}
		if (!acik) return;
		otoAc(getApplicationContext());
	}

	/**
	 * Erişilebilirlik Android Auto ekranını göremiyor; hizmet bağlanırken yeniden de başlayabiliyor.
	 * Bu yüzden iş, hizmetten bağımsız tek bir iş parçacığında: Shizuku hazır olunca Android Auto'nun
	 * alt çubuk ekranı (ör. 852x80) çıkana kadar bekle, son uygulama yuvasına dokun, sonucu yaz.
	 */
	private static void otoAc(Context app) {
		bagli = true;
		if (calisiyor) return;
		calisiyor = true;
		new Thread(() -> {
			String sonuc = "zaman asimi (alt cubuk ekrani cikmadi)";
			try {
				for (int i = 0; (i < 25) && bagli && !"hazir".equals(me.aap.fermata.auto.AracKilit.shizukuDurum(app)); i++) {
					if ((i == 0) || (i == 10)) me.aap.fermata.auto.AdbYerel.shizukuBaslat(app, "oto ac");
					Thread.sleep(2000);
				}
				if (!"hazir".equals(me.aap.fermata.auto.AracKilit.shizukuDurum(app))) {
					sonuc = "shizuku hazir degil: " + me.aap.fermata.auto.AdbYerel.sonDurum;
				} else {
					String son = "";
					for (int i = 0; (i < 25) && bagli; i++) {
						if (me.aap.fermata.auto.SurusTakip.arabada()) { sonuc = "uygulama zaten acik"; break; }
						son = me.aap.fermata.auto.AracKilit.cikti("dumpsys window displays | grep -E 'Display: mDisplayId|init='");
						java.util.regex.Matcher m = java.util.regex.Pattern.compile("mDisplayId=(\\d+)[^\\n]*\\n\\s*init=(\\d+)x(\\d+)").matcher(son);
						int cubuk = -1, w = 0, hh = 0;
						while (m.find()) {
							int id = Integer.parseInt(m.group(1)), a = Integer.parseInt(m.group(2)), b = Integer.parseInt(m.group(3));
							if ((id != 0) && (b >= 40) && (b <= 140) && (a >= 3 * b)) { cubuk = id; w = a; hh = b; }
						}
						if (cubuk < 0) { Thread.sleep(2000); continue; }
						Thread.sleep(2500); // simgeler yerleşsin
						int yuva = app.getSharedPreferences("arac_kilit", MODE_PRIVATE).getInt("otoAcYuva", 4);
						int ara = Math.round(hh * 0.75f);
						int x = Math.round(w / 2f + (yuva - 2.5f) * ara), y = hh / 2;
						String c = me.aap.fermata.auto.AracKilit.cikti("input -d " + cubuk + " tap " + x + " " + y + " 2>&1; echo ok");
						Thread.sleep(4000);
						sonuc = "dokunuldu ekran=" + cubuk + " " + w + "x" + hh + " yuva=" + yuva + " x=" + x + " y=" + y
								+ " cikti=" + c.trim() + " -> acik=" + me.aap.fermata.auto.SurusTakip.arabada();
						break;
					}
					if (sonuc.startsWith("zaman")) sonuc += " | " + son.replace('\n', ' ');
				}
			} catch (Throwable ex) {
				sonuc = "hata " + ex;
			} finally {
				calisiyor = false;
			}
			Log.w(T, "oto ac: " + sonuc);
			String z = new java.text.SimpleDateFormat("dd.MM HH:mm:ss", java.util.Locale.ROOT).format(new java.util.Date());
			app.getSharedPreferences("arac_kilit", MODE_PRIVATE).edit().putString("otoAcDurum", z + " " + sonuc).apply();
		}, "OtoAc").start();
	}

	private final Runnable dene = new Runnable() {
		@Override
		public void run() {
			if (durum != 2) return;
			deneme++;
			if (me.aap.fermata.auto.SurusTakip.arabada()) {
				Log.w(T, "oto ac: uygulama acik (deneme " + deneme + ")");
				return;
			}
			if (Build.VERSION.SDK_INT < 30) {
				Log.w(T, "oto ac: Android 11 alti desteklenmiyor");
				return;
			}
			String sonuc;
			try {
				sonuc = tara30(deneme == 1 || deneme == 12);
			} catch (Throwable ex) {
				sonuc = "hata " + ex;
			}
			durumYaz("deneme " + deneme + ": " + (sonuc.length() > 900 ? sonuc.substring(0, 900) : sonuc));
			if (sonuc.startsWith("tiklandi:" + ad)) {
				h.postDelayed(() -> Log.w(T, "oto ac: sonuc acik=" + me.aap.fermata.auto.SurusTakip.arabada()), 4000);
				return;
			}
			if ((deneme == 1) && sonuc.startsWith("bulunamadi")) kabukTani();
			if ((deneme == 3) && sonuc.startsWith("bulunamadi")) { kabuklaDokun(); return; }
			if (deneme < 12) h.postDelayed(this, 2500);
		}
	};

	@androidx.annotation.RequiresApi(30)
	/**
	 * Android Auto alt çubuğu ayrı bir sanal ekran (ör. 852x80). Son kullanılan uygulama sağdan
	 * ilk yuvada durur; Shizuku ile o yuvaya dokun. Yuva: arac_kilit/otoAcYuva (varsayılan 4).
	 */
	private void kabuklaDokun() {
		new Thread(() -> {
			String sonuc;
			try {
				for (int i = 0; (i < 15) && !"hazir".equals(me.aap.fermata.auto.AracKilit.shizukuDurum(this)); i++) Thread.sleep(2000);
				String d = me.aap.fermata.auto.AracKilit.cikti("dumpsys window displays | grep -E 'Display: mDisplayId|init='");
				java.util.regex.Matcher m = java.util.regex.Pattern.compile("mDisplayId=(\\d+)[^\\n]*\\n\\s*init=(\\d+)x(\\d+)").matcher(d);
				int cubuk = -1, w = 0, h = 0;
				while (m.find()) {
					int id = Integer.parseInt(m.group(1)), ww = Integer.parseInt(m.group(2)), hh = Integer.parseInt(m.group(3));
					if ((id != 0) && (hh >= 40) && (hh <= 140) && (ww >= 3 * hh)) { cubuk = id; w = ww; h = hh; }
				}
				if (cubuk < 0) {
					sonuc = "alt cubuk ekrani bulunamadi: " + d.replace('\n', ' ');
				} else {
					int yuva = getSharedPreferences("arac_kilit", MODE_PRIVATE).getInt("otoAcYuva", 4);
					int ara = Math.round(h * 0.75f);
					int x = Math.round(w / 2f + (yuva - 2.5f) * ara), y = h / 2;
					String c = me.aap.fermata.auto.AracKilit.cikti("input -d " + cubuk + " tap " + x + " " + y + " 2>&1; echo ok");
					Thread.sleep(4000);
					sonuc = "dokunuldu ekran=" + cubuk + " " + w + "x" + h + " yuva=" + yuva + " x=" + x + " y=" + y + " cikti=" + c.trim()
							+ " -> acik=" + me.aap.fermata.auto.SurusTakip.arabada();
				}
			} catch (Throwable ex) {
				sonuc = "hata " + ex;
			}
			String son = sonuc;
			h.post(() -> durumYaz("kabuk: " + son));
		}, "OtoAcDokun").start();
	}

	/** Erişilebilirlik araç ekranını göremezse: Shizuku ile ekranları ve pencereleri kaydet (sonraki adım için). */
	private void kabukTani() {
		new Thread(() -> {
			try {
				for (int i = 0; (i < 25) && !"hazir".equals(me.aap.fermata.auto.AracKilit.shizukuDurum(this)); i++) {
					if (i == 0 || i == 10) me.aap.fermata.auto.AdbYerel.shizukuBaslat(getApplicationContext(), "oto ac tani");
					Thread.sleep(2000);
				}
				if (!"hazir".equals(me.aap.fermata.auto.AracKilit.shizukuDurum(this))) {
					getSharedPreferences("arac_kilit", MODE_PRIVATE).edit().putString("otoAcTani",
							"shizuku 50 sn icinde baslamadi: " + me.aap.fermata.auto.AdbYerel.sonDurum).apply();
					return;
				}
				String k = me.aap.fermata.auto.AracKilit.cikti(
						"echo '--ekranlar'; dumpsys display | grep -oE 'DisplayInfo\\{\"[^\"]*\", displayId [0-9]+[^}]{0,400}' | cut -c1-420 | head -12;" +
						"echo '--pencereler'; dumpsys window displays | grep -E 'Display: mDisplayId|mFocusedApp|mCurrentFocus|cur=' | cut -c1-200 | head -24;" +
						"echo '--ui'; uiautomator dump --windows /data/local/tmp/aracmedya_aa.xml >/dev/null 2>&1 || uiautomator dump /data/local/tmp/aracmedya_aa.xml >/dev/null 2>&1;" +
						"head -c 400 /data/local/tmp/aracmedya_aa.xml; echo; grep -oE '(text|content-desc)=\"[^\"]+\"' /data/local/tmp/aracmedya_aa.xml | head -40 | tr '\\n' ' '");
				if (k.length() > 6000) k = k.substring(0, 6000);
				getSharedPreferences("arac_kilit", MODE_PRIVATE).edit().putString("otoAcTani", k).apply();
				Log.w(T, "oto ac kabuk tani alindi (" + k.length() + ")");
			} catch (Throwable ex) {
				getSharedPreferences("arac_kilit", MODE_PRIVATE).edit().putString("otoAcTani", "hata " + ex).apply();
			}
		}, "OtoAcTani").start();
	}

	/** Araç ekranlarını tara; Araç Medya simgesine (yoksa uygulama başlatıcıya) dokun. */
	private String tara30(boolean kaydet) {
		SparseArray<List<AccessibilityWindowInfo>> hepsi = getWindowsOnAllDisplays();
		StringBuilder ozet = new StringBuilder();
		AccessibilityNodeInfo bizim = null, baslatici = null;
		int bizimEkran = -1, baslaticiEkran = -1;
		for (int i = 0; i < hepsi.size(); i++) {
			int ekran = hepsi.keyAt(i);
			if (ekran == Display.DEFAULT_DISPLAY) continue;
			for (AccessibilityWindowInfo w : hepsi.valueAt(i)) {
				AccessibilityNodeInfo kok = w.getRoot();
				String paket = (kok != null && kok.getPackageName() != null) ? kok.getPackageName().toString() : "?";
				if (kaydet) ozet.append(" [ekran ").append(ekran).append(" tur ").append(w.getType())
						.append(' ').append(paket).append(" '").append(w.getTitle()).append("']");
				if ((kok == null) || paket.equals(getPackageName())) continue;
				ArrayDeque<AccessibilityNodeInfo> q = new ArrayDeque<>();
				q.add(kok);
				int n = 0, yazili = 0;
				while (!q.isEmpty() && n++ < 600) {
					AccessibilityNodeInfo d = q.poll();
					String y = metin(d);
					if (!y.isEmpty()) {
						if (kaydet && yazili++ < 25) ozet.append(" \"").append(y).append('"');
						if ((bizim == null) && y.equalsIgnoreCase(ad)) {
							bizim = d;
							bizimEkran = ekran;
						} else if ((baslatici == null) && BASLATICI.matcher(y).matches()) {
							baslatici = d;
							baslaticiEkran = ekran;
						}
					}
					for (int k = 0; k < d.getChildCount(); k++) {
						AccessibilityNodeInfo c = d.getChild(k);
						if (c != null) q.add(c);
					}
				}
			}
		}
		if (bizim != null) return "tiklandi:" + ad + " " + tikla(bizim, bizimEkran) + ozet;
		if ((baslatici != null) && !baslaticiAcildi) {
			baslaticiAcildi = true;
			return "baslatici:" + metin(baslatici) + " " + tikla(baslatici, baslaticiEkran) + ozet;
		}
		return "bulunamadi" + ozet;
	}

	private static String metin(AccessibilityNodeInfo d) {
		CharSequence t = d.getText();
		if ((t == null) || (t.length() == 0)) t = d.getContentDescription();
		return (t == null) ? "" : t.toString().trim();
	}

	private String tikla(AccessibilityNodeInfo d, int ekran) {
		AccessibilityNodeInfo x = d;
		for (int i = 0; (x != null) && (i < 5); i++, x = x.getParent()) {
			if (x.isClickable() && x.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return "eylem";
		}
		Rect r = new Rect();
		d.getBoundsInScreen(r);
		if (r.isEmpty()) return "konum yok";
		Path p = new Path();
		p.moveTo(r.exactCenterX(), r.exactCenterY());
		GestureDescription.Builder b = new GestureDescription.Builder()
				.addStroke(new GestureDescription.StrokeDescription(p, 0, 60));
		if (Build.VERSION.SDK_INT >= 30) b.setDisplayId(ekran);
		return dispatchGesture(b.build(), null, null) ? "dokunus " + r.centerX() + "," + r.centerY() : "dokunus yok";
	}
}
