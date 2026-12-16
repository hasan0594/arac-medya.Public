package me.aap.fermata.vfs.m3u;

import me.aap.utils.async.FutureSupplier;
import me.aap.utils.log.Log;

/**
 * Araç Medya: uygulamaya hazır eklenen M3U listeleri (ör. Türk radyoları).
 */
public final class HazirListeler {
	public static final String TURK_RADYOLARI_ADI = "Türk Radyoları";
	public static final String TURK_RADYOLARI_URL =
			"https://de1.api.radio-browser.info/m3u/stations/search?countrycode=TR" +
					"&order=votes&reverse=true&hidebroken=true&limit=150";

	private HazirListeler() {
	}

	/**
	 * Verilen adresteki M3U listesini indirir ve bir klasör kaynağı olarak hazırlar.
	 * Başarısız olursa boş (null) sonuç döner ve yarım kalan kayıt silinir.
	 */
	public static FutureSupplier<M3uFile> ekle(String name, String url, boolean video) {
		M3uFileSystem fs = M3uFileSystem.getInstance();
		M3uFile f = fs.newFile();
		f.setName(name);
		f.setUrl(url);
		f.setVideo(video);
		f.setMaxAge(M3uFile.M3U_FILE_AGE);
		return fs.load(f).onCompletion((r, err) -> {
			if (r == null) {
				if (err != null) Log.e(err, "Hazir liste yuklenemedi: ", url);
				M3uFileSystemProvider.removePlaylist(f);
			}
		});
	}
}
