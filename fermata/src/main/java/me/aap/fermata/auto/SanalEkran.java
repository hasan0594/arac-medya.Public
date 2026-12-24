package me.aap.fermata.auto;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.Parcel;
import android.view.MotionEvent;
import android.view.Surface;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

import me.aap.utils.log.Log;
import rikka.shizuku.Shizuku;

/**
 * Araç Medya: sanal ekranın uygulama tarafı. Shizuku hazırsa ve ayar açıksa bölünmüş ekranın
 * sağ tarafı telefon ekranını yansıtmak yerine bu sanal ekranı gösterir; telefon kilitli kalabilir.
 */
public final class SanalEkran {
	private static IBinder servis;
	private static ServiceConnection baglanti;
	private static final List<Runnable> bekleyen = new ArrayList<>();
	private static volatile int ekranId = -1;
	private static volatile String sonHata;

	private SanalEkran() {
	}

	/** Ayar açık ve Shizuku izinli mi? */
	public static boolean kullan(Context c) {
		return c.getSharedPreferences("arac_kilit", Context.MODE_PRIVATE).getBoolean("sanal", true)
				&& "hazir".equals(AracKilit.shizukuDurum(c));
	}

	public static void ayarla(Context c, boolean acik) {
		c.getSharedPreferences("arac_kilit", Context.MODE_PRIVATE).edit().putBoolean("sanal", acik).apply();
	}

	public static boolean aktif() {
		return ekranId >= 0;
	}

	public static String hata() {
		return sonHata;
	}

	private static synchronized void bagla(Context c, Runnable sonra) {
		if (servis != null && servis.isBinderAlive()) {
			sonra.run();
			return;
		}
		bekleyen.add(sonra);
		if (baglanti != null) return;
		baglanti = new ServiceConnection() {
			@Override
			public void onServiceConnected(ComponentName n, IBinder b) {
				List<Runnable> l;
				synchronized (SanalEkran.class) {
					servis = b;
					l = new ArrayList<>(bekleyen);
					bekleyen.clear();
				}
				for (Runnable r : l) r.run();
			}

			@Override
			public void onServiceDisconnected(ComponentName n) {
				synchronized (SanalEkran.class) {
					servis = null;
					baglanti = null;
					ekranId = -1;
				}
			}
		};
		try {
			Shizuku.UserServiceArgs a = new Shizuku.UserServiceArgs(
					new ComponentName(c.getPackageName(), SanalEkranServisi.class.getName()))
					.daemon(false).processNameSuffix("sanalekran").debuggable(false).version(1);
			Shizuku.bindUserService(a, baglanti);
		} catch (Throwable err) {
			sonHata = "Shizuku servisi başlatılamadı";
			Log.e(err, sonHata);
			synchronized (SanalEkran.class) {
				baglanti = null;
				bekleyen.clear();
			}
		}
	}

	/** Sanal ekranı yüzeye bağlar; sonuç (ekran no, hata olursa -1) ana iş parçacığında verilir. */
	public static void olustur(Context c, Surface s, int w, int h, int dpi, IntConsumer sonuc) {
		android.os.Handler ana = new android.os.Handler(android.os.Looper.getMainLooper());
		bagla(c, () -> new Thread(() -> {
			int id = -1;
			Parcel d = Parcel.obtain(), r = Parcel.obtain();
			try {
				d.writeInterfaceToken(SanalEkranServisi.TANIM);
				d.writeParcelable(s, 0);
				d.writeInt(w);
				d.writeInt(h);
				d.writeInt(dpi);
				d.writeInt(tur(c));
				servis.transact(SanalEkranServisi.OLUSTUR, d, r, 0);
				r.readException();
				id = r.readInt();
				sonHata = null;
			} catch (Throwable err) {
				sonHata = "Sanal ekran açılamadı: " + err.getMessage();
				Log.e(err, sonHata);
			} finally {
				d.recycle();
				r.recycle();
			}
			ekranId = id;
			if ((id >= 0) && klavyeArac(c)) gonder(SanalEkranServisi.IME, p -> p.writeInt(2), true);
			int son = id;
			ana.post(() -> sonuc.accept(son));
		}, "AracSanalEkran").start());
	}

	public static void kapat() {
		ekranId = -1;
		gonder(SanalEkranServisi.KAPAT, null, true);
	}

	/** Dokunma: panelin koordinatları sanal ekranınkiyle aynıdır (aynı boyutta açıldı). */
	public static void dokun(MotionEvent e) {
		if (ekranId < 0) return;
		MotionEvent k = MotionEvent.obtain(e);
		gonder(SanalEkranServisi.DOKUN, p -> p.writeParcelable(k, 0), false);
		k.recycle();
	}

	public static void tus(int kod) {
		if (ekranId < 0) return;
		gonder(SanalEkranServisi.TUS, p -> p.writeInt(kod), false);
	}

	public static int ekranId() {
		return ekranId;
	}

	/** Gizli ekranda yazmak için Araç Medya klavyesi mi (varsayılan), telefonun klavyesi mi kullanılır. */
	public static boolean klavyeArac(Context c) {
		return !"telefon".equals(c.getSharedPreferences("arac_bolunmus", Context.MODE_PRIVATE).getString("gizliKlavye", "arac"));
	}

	public static void klavyePolitika(Context c) {
		if (ekranId < 0) return;
		boolean arac = klavyeArac(c);
		new Thread(() -> gonder(SanalEkranServisi.IME, p -> p.writeInt(arac ? 2 : 0), true), "AracKlavye").start();
	}

	private static final java.util.concurrent.ExecutorService YAZICI = java.util.concurrent.Executors.newSingleThreadExecutor();

	/**
	 * Araç Medya klavyesinden gizli ekrandaki odaktaki kutuya yazar. Harf ve rakamlar tuş olarak gider;
	 * Türkçe harfler (ç ğ ı İ ö ş ü) ve işaretler panoya konup yapıştırılır. Sıra korunur.
	 * tur: "k" karakter, "sil", "bosluk", "giris".
	 */
	public static void yaz(Context c, String tur, String ch) {
		if (ekranId < 0) return;
		YAZICI.execute(() -> {
			try {
				switch (tur) {
					case "sil" -> tusBekle(android.view.KeyEvent.KEYCODE_DEL, 0);
					case "bosluk" -> tusBekle(android.view.KeyEvent.KEYCODE_SPACE, 0);
					case "giris" -> tusBekle(android.view.KeyEvent.KEYCODE_ENTER, 0);
					default -> {
						if ((ch == null) || ch.isEmpty()) return;
						char k = ch.charAt(0);
						if ((k >= 'a') && (k <= 'z') && (k != 'i')) {
							tusBekle(android.view.KeyEvent.KEYCODE_A + (k - 'a'), 0);
						} else if ((k >= 'A') && (k <= 'Z') && (k != 'I')) {
							tusBekle(android.view.KeyEvent.KEYCODE_A + (k - 'A'), android.view.KeyEvent.META_SHIFT_ON | android.view.KeyEvent.META_SHIFT_LEFT_ON);
						} else if ((k >= '0') && (k <= '9')) {
							tusBekle(android.view.KeyEvent.KEYCODE_0 + (k - '0'), 0);
						} else {
							// i/I de yapıştırılır: Türkçe klavye düzeninde i ve ı karışmasın
							android.content.ClipboardManager cm = (android.content.ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
							java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1);
							new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
								try {
									android.content.ClipData cd = android.content.ClipData.newPlainText("arac", ch);
									if (android.os.Build.VERSION.SDK_INT >= 33) {
										android.os.PersistableBundle e = new android.os.PersistableBundle();
										e.putBoolean("android.content.extra.IS_SENSITIVE", true);
										cd.getDescription().setExtras(e);
									}
									cm.setPrimaryClip(cd);
								} catch (Throwable ignore) {
								}
								l.countDown();
							});
							l.await(500, java.util.concurrent.TimeUnit.MILLISECONDS);
							Thread.sleep(40);
							tusBekle(android.view.KeyEvent.KEYCODE_PASTE, 0);
							Thread.sleep(60);
						}
					}
				}
			} catch (Throwable err) {
				Log.e(err, "Gizli ekrana yazilamadi");
			}
		});
	}

	private static void tusBekle(int kod, int meta) throws InterruptedException {
		gonder(SanalEkranServisi.TUS_META, p -> {
			p.writeInt(kod);
			p.writeInt(meta);
		}, true);
		Thread.sleep(25);
	}

	/** Bölünmüş ekrandaki ⌨ düğmesi: Araç Medya sayfasında klavyeyi gizli ekran için açar. */
	public static volatile Runnable klavyeAcDinleyici;

	/** Uygulamayı sanal ekranda açar. */
	public static boolean uygulamaAc(Context c, String paket) {
		if (ekranId < 0) return false;
		Intent i = c.getPackageManager().getLaunchIntentForPackage(paket);
		if ((i == null) || (i.getComponent() == null)) return false;
		// Uygulama kabuktan doğrudan değil, gizli ekrandaki kendi listemiz üzerinden açılır: Google Haritalar
		// kabuktan açılınca Android Auto tüm araba ekranını kendi Haritalar'ına geçiriyordu.
		String bilesen = c.getPackageName() + "/tr.hasan.arac.SanalBaslatici|" + paket;
		new Thread(() -> gonder(SanalEkranServisi.BASLAT, p -> p.writeString(bilesen), true), "AracSanalAc").start();
		return true;
	}

	private static String paket;

	/**
	 * Uygulamayı kabuk yetkisiyle doğrudan sanal ekranda açar. Tür 3 (güvenilmeyen ekran) için gerekli:
	 * orada yalnızca ekranın sahibi (kabuk) uygulama açabilir, yoksa uygulama telefon ekranında açılır.
	 */
	public static boolean dogrudanAc(Context c, String paket) {
		if (ekranId < 0) return false;
		Intent i = c.getPackageManager().getLaunchIntentForPackage(paket);
		if ((i == null) || (i.getComponent() == null)) return false;
		String bilesen = i.getComponent().flattenToShortString();
		new Thread(() -> gonder(SanalEkranServisi.BASLAT, p -> p.writeString(bilesen), true), "AracSanalDogrudan").start();
		return true;
	}

	/**
	 * Gizli ekran türü. Gizli ekranda Yandex kullanılınca (varsayılan) bir kereliğine klavyeli türe (4) geçilir:
	 * eski türde arama kutusuna basınca klavye telefonda açılıyordu.
	 */
	public static int tur(Context c) {
		android.content.SharedPreferences p = c.getSharedPreferences("arac_kilit", Context.MODE_PRIVATE);
		if (!p.getBoolean("sanalTurKlavye", false)) {
			String ilk = c.getSharedPreferences("arac_bolunmus", Context.MODE_PRIVATE).getString("gizliIlk", "yandex");
			android.content.SharedPreferences.Editor e = p.edit().putBoolean("sanalTurKlavye", true);
			if ("yandex".equals(ilk)) e.putInt("sanalTur", 3);
			e.apply();
			if ("yandex".equals(ilk)) return 3;
		}
		return p.getInt("sanalTur", 2);
	}

	/** Gizli ekran türü 3 mü (güvenilmeyen ekran)? */
	public static boolean guvensizTur(Context c) {
		return c.getSharedPreferences("arac_kilit", Context.MODE_PRIVATE).getInt("sanalTur", 2) == 2;
	}

	/** Kendi uygulama listemizi sanal ekranda açar. */
	public static void baslatici(Context c) {
		paket = c.getPackageName();
		if (ekranId < 0) return;
		String bilesen = paket + "/tr.hasan.arac.SanalBaslatici";
		new Thread(() -> gonder(SanalEkranServisi.BASLAT, p -> p.writeString(bilesen), true), "AracSanalListe").start();
	}

	/** Ana ekran düğmesi: sanal ekranda uygulama listemizi açar (telefonun ana ekranı orada görünmüyor). */
	public static void anaEkran() {
		if (ekranId < 0) return;
		if (paket != null) {
			String bilesen = paket + "/tr.hasan.arac.SanalBaslatici";
			new Thread(() -> gonder(SanalEkranServisi.BASLAT, p -> p.writeString(bilesen), true), "AracSanalAna").start();
			return;
		}
		new Thread(() -> gonder(SanalEkranServisi.BASLAT, p -> p.writeString("android.intent.category.HOME"), true), "AracSanalAna").start();
	}

	/** Telefonun ekran ışığını kapatır (kapali=true) ya da geri açar. Shizuku gerekir; ayar "panelKapat". */
	/** Son istenen durum: her dokunuşta tekrar tekrar "aç" komutu gönderilmesin. */
	private static volatile Boolean panelSon;

	public static void panel(Context c, boolean kapali) {
		if (Boolean.valueOf(kapali).equals(panelSon)) return;
		panelSon = kapali;
		panel(c, kapali, 0);
	}

	private static void panel(Context c, boolean kapali, int deneme) {
		if (!"hazir".equals(AracKilit.shizukuDurum(c))) {
			// Shizuku henüz bağlanmadıysa bir dakikaya kadar yeniden dene
			if (deneme == 0) AdbYerel.shizukuBaslat(c, "panel");
			if (kapali && (deneme < 12)) new android.os.Handler(android.os.Looper.getMainLooper())
					.postDelayed(() -> panel(c, true, deneme + 1), 5000);
			else android.util.Log.w("AracTani", "telefon ekrani: shizuku hazir degil");
			return;
		}
		if (kapali && !c.getSharedPreferences("arac_kilit", Context.MODE_PRIVATE).getBoolean("panelKapat", true)) return;
		bagla(c.getApplicationContext(), () -> new Thread(() -> {
			IBinder b = servis;
			if (b == null) return;
			Parcel d = Parcel.obtain(), r = Parcel.obtain();
			try {
				d.writeInterfaceToken(SanalEkranServisi.TANIM);
				d.writeInt(kapali ? 0 : 2);
				b.transact(SanalEkranServisi.PANEL, d, r, 0);
				r.readException();
				android.util.Log.w("AracTani", "telefon ekrani " + (kapali ? "kapat" : "ac") + ": " + r.readString());
			} catch (Throwable err) {
				android.util.Log.w("AracTani", "telefon ekrani hatasi: " + err);
			} finally {
				d.recycle();
				r.recycle();
			}
		}, "AracPanel").start());
	}

	private interface Yazici {
		void yaz(Parcel p);
	}

	private static void gonder(int kod, Yazici y, boolean bekle) {
		IBinder b = servis;
		if (b == null) return;
		Parcel d = Parcel.obtain(), r = bekle ? Parcel.obtain() : null;
		try {
			d.writeInterfaceToken(SanalEkranServisi.TANIM);
			if (y != null) y.yaz(d);
			b.transact(kod, d, r, bekle ? 0 : IBinder.FLAG_ONEWAY);
			if (r != null) {
				r.readException();
				if (kod == SanalEkranServisi.BASLAT) {
					int ok = (r.dataAvail() >= 4) ? r.readInt() : -9;
					String cikti = (r.dataAvail() > 0) ? r.readString() : "";
					android.util.Log.w("AracTani", "sanal baslat sonuc=" + ok + " ekran=" + ekranId + " cikti=" + cikti);
				}
			}
		} catch (Throwable err) {
			Log.e(err, "Sanal ekran komutu gonderilemedi: ", kod);
		} finally {
			d.recycle();
			if (r != null) r.recycle();
		}
	}
}
