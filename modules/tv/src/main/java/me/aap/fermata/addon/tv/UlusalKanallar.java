package me.aap.fermata.addon.tv;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

import me.aap.fermata.addon.tv.m3u.TvM3uFile;
import me.aap.fermata.addon.tv.m3u.TvM3uFileSystem;
import me.aap.utils.app.App;
import me.aap.utils.log.Log;

/**
 * Araç Medya: Türkiye ulusal kanallarının (yayıncıların kendi açık canlı yayınları) hazır listesi.
 * Dosya her açılışta uygulamanın içindeki güncel listeyle yenilenir; TV'ye kaynak olarak bir kez eklenir.
 * Kullanıcı silerse bir daha eklenmez. Kendi IPTV listesini TV › + ile herkes ayrıca ekleyebilir.
 */
final class UlusalKanallar {
	static final String AD = "Türkiye Ulusal Kanalları";
	private static final String VARLIK = "arac_ulusal_tv.m3u";
	private static boolean yapildi;

	private UlusalKanallar() {
	}

	static synchronized void kur(TvRootItem root) {
		if (yapildi) return;
		yapildi = true;
		try {
			Context ctx = App.get();
			File f = new File(ctx.getFilesDir(), VARLIK);
			try (InputStream in = ctx.getAssets().open(VARLIK); OutputStream out = new FileOutputStream(f)) {
				byte[] b = new byte[8192];
				for (int n; (n = in.read(b)) != -1; ) out.write(b, 0, n);
			}
			SharedPreferences sp = ctx.getSharedPreferences("arac_tv", Context.MODE_PRIVATE);
			if (sp.getBoolean("ulusalEklendi_v1", false)) return;
			TvM3uFile m3u = TvM3uFileSystem.getInstance().yeniDosya();
			m3u.setName(AD);
			m3u.setUrl(f.getAbsolutePath());
			m3u.setVideo(true);
			root.addSource(m3u);
			sp.edit().putBoolean("ulusalEklendi_v1", true).apply();
		} catch (Exception ex) {
			Log.e(ex, "Ulusal kanallar eklenemedi");
		}
	}
}
