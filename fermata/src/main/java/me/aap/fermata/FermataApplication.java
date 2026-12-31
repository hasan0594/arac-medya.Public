package me.aap.fermata;

import static me.aap.fermata.ui.activity.MainActivityPrefs.LOCALE;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.os.IBinder;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.util.Locale;

import me.aap.fermata.addon.AddonManager;
import me.aap.fermata.media.engine.BitmapCache;
import me.aap.fermata.ui.activity.MainActivityPrefs;
import me.aap.fermata.vfs.FermataVfsManager;
import me.aap.utils.app.App;
import me.aap.utils.app.NetSplitCompatApp;
import me.aap.utils.log.Log;
import me.aap.utils.pref.PreferenceStore;
import me.aap.utils.pref.SharedPreferenceStore;
import me.aap.utils.ui.activity.ActivityDelegate;

/**
 * @author Andrey Pavlenko
 */
public class FermataApplication extends NetSplitCompatApp {
	private FermataVfsManager vfsManager;
	private BitmapCache bitmapCache;
	private volatile SharedPreferenceStore preferenceStore;
	private volatile AddonManager addonManager;
	private int mirroringMode;
	private ServiceConnection eventService;

	public static FermataApplication get() {
		return App.get();
	}

	/**
	 * Araç Medya: "Araç Medya Ayna" Android Auto'da ayrı uygulama olarak görünüyordu; araba bağlanınca
	 * Android Auto bazen onu açıyor, ekran önce telefonun aynası olarak geliyordu. Bir kereliğine gizlenir;
	 * Ayarlar › Sistem › "Ayrı ayna uygulaması" ile geri açılabilir (bölünmüş ekran bundan etkilenmez).
	 */
	private static void aynaIlkAyar(android.content.Context c) {
		try {
			android.content.SharedPreferences p = c.getSharedPreferences("arac_kilit", MODE_PRIVATE);
			if (p.getBoolean("aynaGizlendi_v1", false)) return;
			p.edit().putBoolean("aynaGizlendi_v1", true).apply();
			aynaAyarla(c, false);
		} catch (Throwable ignore) {
		}
	}

	public static void aynaAyarla(android.content.Context c, boolean acik) {
		c.getPackageManager().setComponentEnabledSetting(
				new android.content.ComponentName(c.getPackageName(), "tr.hasan.arac.AracAyna"),
				acik ? android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
						: android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
				android.content.pm.PackageManager.DONT_KILL_APP);
	}

	public static boolean aynaAcik(android.content.Context c) {
		return c.getPackageManager().getComponentEnabledSetting(
				new android.content.ComponentName(c.getPackageName(), "tr.hasan.arac.AracAyna"))
				!= android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
	}

	/** Araç Medya: bellek kullanımı 16 MB'den fazla değişince tanılama kaydına yazılır (bellek taşması araması). */
	private static void bellekIzle() {
		Thread t = new Thread(() -> {
			long son = -1;
			Runtime r = Runtime.getRuntime();
			for (; ; ) {
				try {
					Thread.sleep(30000);
				} catch (InterruptedException e) {
					return;
				}
				long mb = (r.totalMemory() - r.freeMemory()) >> 20, max = r.maxMemory() >> 20;
				if ((son < 0) || (Math.abs(mb - son) >= 16) || (mb > max * 0.8)) {
					son = mb;
					android.util.Log.w("AracTani", "bellek " + mb + "/" + max + " MB, thread=" + Thread.activeCount());
				}
			}
		}, "AracBellek");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		t.start();
	}

	@Override
	public void onCreate() {
		super.onCreate();
		me.aap.fermata.auto.AracHata.kur(this);
		me.aap.fermata.auto.AracKilit.acilistaDenetle(this);
		bellekIzle();
		aynaIlkAyar(this);
		vfsManager = new FermataVfsManager();
		bitmapCache = new BitmapCache();
	}

	@Override
	protected void attachBaseContext(Context ctx) {
		me.aap.fermata.auto.AracYedek.eskiPaketTasi(ctx);
		var ps = SharedPreferenceStore.create(ctx.getSharedPreferences("fermata", MODE_PRIVATE));
		if (ps.hasPref(LOCALE)) {
			var loc = MainActivityPrefs.Lang.get(ps.getIntPref(LOCALE)).locale;
			var cfg = ctx.getResources().getConfiguration();
			cfg.setLocale(loc);
			Locale.setDefault(loc);
			ctx = ctx.createConfigurationContext(cfg);
		} else {
			preferenceStore = ps;
		}
		super.attachBaseContext(ctx);
	}

	public boolean isConnectedToAuto() {
		return BuildConfig.AUTO && ActivityDelegate.getContextToDelegate() != null;
	}

	public FermataVfsManager getVfsManager() {
		return vfsManager;
	}

	public BitmapCache getBitmapCache() {
		return bitmapCache;
	}

	public PreferenceStore getPreferenceStore() {
		SharedPreferenceStore ps = preferenceStore;

		if (ps == null) {
			synchronized (this) {
				if ((ps = preferenceStore) == null) {
					preferenceStore =
							ps = SharedPreferenceStore.create(getSharedPreferences("fermata", MODE_PRIVATE));
				}
			}
		}

		return ps;
	}

	public SharedPreferences getDefaultSharedPreferences() {
		return ((SharedPreferenceStore) getPreferenceStore()).getSharedPreferences();
	}

	public AddonManager getAddonManager() {
		AddonManager mgr = addonManager;

		if (mgr == null) {
			synchronized (this) {
				if ((mgr = addonManager) == null) {
					addonManager = mgr = new AddonManager(getPreferenceStore());
				}
			}
		}

		return mgr;
	}

	@Override
	protected int getMaxNumberOfThreads() {
		return 5;
	}

	@NonNull
	@Override
	public File getLogFile() {
		File dir = getExternalFilesDir(null);
		if (dir == null) dir = getFilesDir();
		return new File(dir, "Fermata.log");
	}

	@Nullable
	@Override
	public String getCrashReportEmail() {
		// Araç Medya: çökme raporu özgün Fermata yazarına gitmesin; alıcıyı kullanıcı seçer
		return "";
	}

	public boolean isMirroringMode() {
		return BuildConfig.AUTO && getMirroringMode() != 0;
	}

	public boolean isMirroringLandscape() {
		return BuildConfig.AUTO && getMirroringMode() == 1;
	}

	public int getMirroringMode() {
		return mirroringMode;
	}

	public void setMirroringMode(int mirroringMode) {
		if (!BuildConfig.AUTO) return;
		this.mirroringMode = mirroringMode;

		if (mirroringMode == 0) {
			if (eventService != null) {
				unbindService(eventService);
				eventService = null;
			}
		} else if (eventService == null) {
			eventService = new ServiceConnection() {
				@Override
				public void onServiceConnected(ComponentName name, IBinder service) {
					Log.d("Connected to XposedEventDispatcherService");
				}

				@Override
				public void onServiceDisconnected(ComponentName name) {
					Log.d("Disconnected from XposedEventDispatcherService");
				}
			};
			try {
				Log.i("Starting XposedEventDispatcherService");
				var i = new Intent();
				i.setComponent(
						new ComponentName(this, "tr.hasan.arac.AracXposed"));
				bindService(i, eventService, Context.BIND_AUTO_CREATE);
			} catch (Exception err) {
				eventService = null;
				Log.e(err, "Failed to bind EventDispatcherService");
			}
		}
	}
}
