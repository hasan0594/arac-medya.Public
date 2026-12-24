package me.aap.fermata.auto;

import android.content.AttributionSource;
import android.content.Context;
import android.content.ContextWrapper;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.Binder;
import android.os.Build;
import android.os.Parcel;
import android.os.SystemClock;
import android.view.InputEvent;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * Araç Medya: Shizuku'nun kabuk (shell) yetkisiyle çalışan küçük servis. Telefonda görünmeyen
 * ikinci bir ekran (sanal ekran) açar; uygulamalar orada çalışır ve görüntüsü arabaya çizilir.
 * Ekran "her zaman kilitsiz" açıldığı için telefon kilitliyken de kullanılabilir.
 * (Yöntem scrcpy'nin --new-display özelliğinden uyarlanmıştır, Apache 2.0.)
 * <p>
 * Bu sınıf uygulamanın kendi sürecinde DEĞİL, Shizuku'nun başlattığı ayrı bir süreçte çalışır.
 */
public class SanalEkranServisi extends Binder {
	static final String TANIM = "me.aap.fermata.auto.SanalEkran";
	static final int OLUSTUR = 1, BOYUT = 2, YUZEY = 3, DOKUN = 4, TUS = 5, BASLAT = 6, KAPAT = 7, KOMUT = 8, PANEL = 9, IME = 10, TUS_META = 11;
	private static final int YOK_ET = 16777115; // Shizuku'nun "servisi kapat" kodu
	private static final String KABUK = "com.android.shell";

	private VirtualDisplay vd;
	private int ekranId = -1;
	private Context ctx;
	private Object inputManager;

	public SanalEkranServisi() {
	}

	public SanalEkranServisi(Context c) {
	}

	@Override
	protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
		if (code == YOK_ET) {
			kapat();
			System.exit(0);
			return true;
		}
		if (code < OLUSTUR || code > PANEL) {
			try {
				return super.onTransact(code, data, reply, flags);
			} catch (Exception e) {
				return false;
			}
		}
		data.enforceInterface(TANIM);
		try {
			switch (code) {
				case OLUSTUR -> {
					Surface s = data.readParcelable(Surface.class.getClassLoader());
					int w = data.readInt(), h = data.readInt(), dpi = data.readInt();
					int tur = (data.dataAvail() >= 4) ? data.readInt() : 0;
					if (reply != null) {
						reply.writeNoException();
						reply.writeInt(olustur(s, w, h, dpi, tur));
					}
				}
				case BOYUT -> {
					int w = data.readInt(), h = data.readInt(), dpi = data.readInt();
					if (vd != null) vd.resize(w, h, dpi);
					if (reply != null) reply.writeNoException();
				}
				case YUZEY -> {
					Surface s = data.readParcelable(Surface.class.getClassLoader());
					if (vd != null) vd.setSurface(s);
					if (reply != null) reply.writeNoException();
				}
				case DOKUN -> {
					MotionEvent e = data.readParcelable(MotionEvent.class.getClassLoader());
					if (e != null) {
						enjekte(e);
						e.recycle();
					}
					if (reply != null) reply.writeNoException();
				}
				case TUS -> {
					int kod = data.readInt();
					tus(kod);
					if (reply != null) reply.writeNoException();
				}
				case BASLAT -> {
					String bilesen = data.readString();
					boolean ok = baslat(bilesen);
					if (reply != null) {
						reply.writeNoException();
						reply.writeInt(ok ? 1 : 0);
						reply.writeString(sonCikti);
					}
				}
				case PANEL -> {
					int mod = data.readInt();
					String sonuc = panel(mod);
					if (reply != null) {
						reply.writeNoException();
						reply.writeString(sonuc);
					}
				}
				case KAPAT -> {
					kapat();
					if (reply != null) reply.writeNoException();
				}
				case IME -> {
					imePolitika(data.readInt());
					if (reply != null) reply.writeNoException();
				}
				case TUS_META -> {
					int kod = data.readInt(), meta = data.readInt();
					tus(kod, meta);
					if (reply != null) reply.writeNoException();
				}
				case KOMUT -> {
					String k = data.readString();
					int sonuc = calistir(new String[]{"sh", "-c", k});
					if (reply != null) {
						reply.writeNoException();
						reply.writeInt(sonuc);
					}
				}
			}
		} catch (Throwable err) {
			if (reply != null) reply.writeException(new IllegalStateException(String.valueOf(err)));
		}
		return true;
	}

	/**
	 * tur 0: güvenilir + kilitsiz + kendi ekran grubu (eski yöntem)
	 * tur 1: scrcpy gibi: güvenilir + kilitsiz + kendi odak + kendi grup (cihaz grubu yok)
	 * tur 2: sade: güvenilir değil, grup bayrağı yok (sıradan ikinci ekran gibi)
	 * tur 3: klavyeli: tur 1 + sistem süslemeleri; klavye bu ekranda açılır (güvenilmeyen ekranda
	 *        Android klavyeyi telefona gönderiyordu, arabada görünmüyordu)
	 */
	private int olustur(Surface s, int w, int h, int dpi, int tur) throws Exception {
		kapat();
		int f = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
				| DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
				| DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
				| (1 << 6)  // SUPPORTS_TOUCH
				| (1 << 8); // DESTROY_CONTENT_ON_REMOVAL
		if (Build.VERSION.SDK_INT >= 33) {
			if (tur == 0) {
				f |= (1 << 10) | (1 << 11) | (1 << 12) | (1 << 13);
				if (Build.VERSION.SDK_INT >= 34) f |= (1 << 15);
			} else if (tur == 1) {
				f |= (1 << 10) | (1 << 11) | (1 << 12) | (1 << 13) | (1 << 14); // + OWN_FOCUS
			} else if (tur == 3) {
				// TRUSTED, OWN_DISPLAY_GROUP, ALWAYS_UNLOCKED, TOUCH_FEEDBACK_DISABLED, OWN_FOCUS
				// + SHOULD_SHOW_SYSTEM_DECORATIONS (klavye ancak böyle ekranlarda yerel açılır)
				f |= (1 << 9) | (1 << 10) | (1 << 11) | (1 << 12) | (1 << 13) | (1 << 14);
			} else {
				f |= (1 << 13); // sadece dokunma titreşimi kapalı
			}
		}
		Constructor<DisplayManager> c = DisplayManager.class.getDeclaredConstructor(Context.class);
		c.setAccessible(true);
		DisplayManager dm = c.newInstance(baglam());
		vd = dm.createVirtualDisplay("AracMedya", w, h, dpi, s, f);
		ekranId = vd.getDisplay().getDisplayId();
		// Klavye telefonda değil bu ekranda (arabada) açılsın
		try {
			Class<?> sm = Class.forName("android.os.ServiceManager");
			Object b = sm.getMethod("getService", String.class).invoke(null, "window");
			Class<?> stub = Class.forName("android.view.IWindowManager$Stub");
			Object wm = stub.getMethod("asInterface", android.os.IBinder.class).invoke(null, b);
			wm.getClass().getMethod("setDisplayImePolicy", int.class, int.class).invoke(wm, ekranId, 0);
		} catch (Throwable ignore) {
		}
		return ekranId;
	}

	/**
	 * Telefonun kendi ekran panelini kapatır/açar (0 = kapalı, 2 = normal). Ekran "açık" sayılmaya devam eder,
	 * yani yansıtma ve video sürer; sadece telefonun ışığı söner. (scrcpy --turn-screen-off yöntemi, Apache 2.0.)
	 */
	@android.annotation.SuppressLint({"BlockedPrivateApi", "DiscouragedPrivateApi", "PrivateApi", "SoonBlockedPrivateApi"})
	private String panel(int mod) {
		try {
			Class<?> sc = Class.forName("android.view.SurfaceControl");
			Method guc = sc.getMethod("setDisplayPowerMode", android.os.IBinder.class, int.class);
			java.util.List<android.os.IBinder> jetonlar = new java.util.ArrayList<>();
			if (Build.VERSION.SDK_INT >= 34) {
				if (gucDc == null) gucDc = displayControl();
				Class<?> dc = gucDc;
				long[] idler = (long[]) dc.getMethod("getPhysicalDisplayIds").invoke(null);
				Method jeton = dc.getMethod("getPhysicalDisplayToken", long.class);
				for (long id : idler) jetonlar.add((android.os.IBinder) jeton.invoke(null, id));
			} else {
				try {
					long[] idler = (long[]) sc.getMethod("getPhysicalDisplayIds").invoke(null);
					Method jeton = sc.getMethod("getPhysicalDisplayToken", long.class);
					for (long id : idler) jetonlar.add((android.os.IBinder) jeton.invoke(null, id));
				} catch (NoSuchMethodException e) {
					jetonlar.add((android.os.IBinder) sc.getMethod("getInternalDisplayToken").invoke(null));
				}
			}
			int n = 0;
			for (android.os.IBinder t : jetonlar) {
				if (t == null) continue;
				guc.invoke(null, t, mod);
				n++;
			}
			return "tamam panel=" + mod + " ekran=" + n;
		} catch (Throwable err) {
			Throwable c = (err instanceof java.lang.reflect.InvocationTargetException) ? err.getCause() : err;
			return "hata " + c;
		}
	}

	/** DisplayControl sınıfı bir kez yüklenir (yerel kütüphane ikinci kez yüklenemez). */
	private static Class<?> gucDc;

	@android.annotation.SuppressLint({"BlockedPrivateApi", "DiscouragedPrivateApi", "PrivateApi", "SoonBlockedPrivateApi"})
	private static Class<?> displayControl() throws Exception {
		{
			{
				Class<?> f = Class.forName("com.android.internal.os.ClassLoaderFactory");
				ClassLoader cl;
				try {
					// Android 14/15: createClassLoader(dexPath, libSearchPath, libPermittedPath, parent, sdk, shared, name)
					Method m = f.getDeclaredMethod("createClassLoader", String.class, String.class, String.class,
							ClassLoader.class, int.class, boolean.class, String.class);
					cl = (ClassLoader) m.invoke(null, "/system/framework/services.jar", null, null,
							ClassLoader.getSystemClassLoader(), 0, true, null);
				} catch (NoSuchMethodException e) {
					cl = new dalvik.system.PathClassLoader("/system/framework/services.jar", ClassLoader.getSystemClassLoader());
				}
				Class<?> dc = cl.loadClass("com.android.server.display.DisplayControl");
				Method yukle = Runtime.class.getDeclaredMethod("loadLibrary0", Class.class, String.class);
				yukle.setAccessible(true);
				yukle.invoke(Runtime.getRuntime(), dc, "android_servers");
				return dc;
			}
		}
	}

	private void kapat() {
		if (vd != null) {
			try {
				vd.release();
			} catch (Throwable ignore) {
			}
		}
		vd = null;
		ekranId = -1;
	}

	private boolean baslat(String bilesen) {
		if (ekranId < 0 || bilesen == null) return false;
		String ek = null;
		int bol = bilesen.indexOf('|');
		if (bol > 0) { ek = bilesen.substring(bol + 1); bilesen = bilesen.substring(0, bol); }
		String[] k = (ek != null)
				? new String[]{"am", "start", "--display", String.valueOf(ekranId), "--windowingMode", "1", "-f", "0x10000000", "-n", bilesen, "--es", "paket", ek}
				: bilesen.contains("/")
				? new String[]{"am", "start", "--display", String.valueOf(ekranId), "--windowingMode", "1", "-f", "0x10000000", "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", "-n", bilesen}
				: new String[]{"am", "start", "--display", String.valueOf(ekranId), "--windowingMode", "1", "-f", "0x10000000",
				"-a", "android.intent.action.MAIN", "-c", bilesen};
		int kod = calistir(k);
		return (kod == 0) && !sonCikti.contains("Error") && !sonCikti.contains("Exception");
	}

	private static volatile String sonCikti = "";

	private static int calistir(String[] k) {
		try {
			Process p = new ProcessBuilder(k).redirectErrorStream(true).start();
			StringBuilder sb = new StringBuilder();
			try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()))) {
				for (String s; (s = r.readLine()) != null; ) if (sb.length() < 600) sb.append(s).append(" | ");
			}
			int kod = p.waitFor();
			sonCikti = sb.toString();
			return kod;
		} catch (Exception e) {
			sonCikti = String.valueOf(e);
			return -1;
		}
	}

	private void tus(int kod) throws Exception {
		tus(kod, 0);
	}

	private void tus(int kod, int meta) throws Exception {
		long t = SystemClock.uptimeMillis();
		KeyEvent a = new KeyEvent(t, t, KeyEvent.ACTION_DOWN, kod, 0, meta, -1, 0, 0, 0x101);
		KeyEvent b = new KeyEvent(t, t, KeyEvent.ACTION_UP, kod, 0, meta, -1, 0, 0, 0x101);
		enjekte(a);
		enjekte(b);
	}

	/** 0 = klavye bu ekranda, 1 = telefonda, 2 = hiç gösterme (Araç Medya klavyesi kullanılır). */
	private void imePolitika(int p) throws Exception {
		if (ekranId < 0) return;
		Class<?> sm = Class.forName("android.os.ServiceManager");
		Object b = sm.getMethod("getService", String.class).invoke(null, "window");
		Class<?> stub = Class.forName("android.view.IWindowManager$Stub");
		Object wm = stub.getMethod("asInterface", android.os.IBinder.class).invoke(null, b);
		wm.getClass().getMethod("setDisplayImePolicy", int.class, int.class).invoke(wm, ekranId, p);
	}

	private void enjekte(InputEvent e) throws Exception {
		if (ekranId < 0) return;
		InputEvent.class.getMethod("setDisplayId", int.class).invoke(e, ekranId);
		if (e instanceof MotionEvent m) m.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
		if (inputManager == null) inputManager = baglam().getSystemService(Context.INPUT_SERVICE);
		Method m = inputManager.getClass().getMethod("injectInputEvent", InputEvent.class, int.class);
		m.invoke(inputManager, e, 0); // 0 = ASYNC
	}

	/** Kabuk kimliğiyle (com.android.shell) sistem bağlamı. */
	private Context baglam() throws Exception {
		if (ctx != null) return ctx;
		Class<?> at = Class.forName("android.app.ActivityThread");
		Object t = at.getMethod("currentActivityThread").invoke(null);
		if (t == null) t = at.getMethod("systemMain").invoke(null);
		Context sys = (Context) at.getMethod("getSystemContext").invoke(t);
		ctx = new ContextWrapper(sys) {
			@Override
			public String getPackageName() {
				return KABUK;
			}

			@Override
			public String getOpPackageName() {
				return KABUK;
			}

			@Override
			public AttributionSource getAttributionSource() {
				if (Build.VERSION.SDK_INT < 31) return super.getAttributionSource();
				return new AttributionSource.Builder(2000).setPackageName(KABUK).build();
			}

			@Override
			public Context getApplicationContext() {
				return this;
			}
		};
		return ctx;
	}
}
