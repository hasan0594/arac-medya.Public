package tr.hasan.arac;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Araç Medya: kendi APK'sını telefonun yükleyicisine verir ("Shizuku ile onar": uygulama kendini
 * Play Store kaynaklı olarak yeniden kurar). Sadece base.apk okunabilir; APK zaten herkese açık.
 */
public class ApkSaglayici extends ContentProvider {
	@Override
	public boolean onCreate() {
		return true;
	}

	private File apk() {
		return new File(getContext().getApplicationInfo().sourceDir);
	}

	/** Ayrıca "guncel.apk": indirilmiş güncelleme (yükleyiciyle Play Store kaynaklı kurmak için). */
	public static volatile File guncel;

	private File dosya(Uri uri) throws FileNotFoundException {
		String ad = uri.getLastPathSegment();
		if ("base.apk".equals(ad)) return apk();
		File g = guncel;
		if ("guncel.apk".equals(ad) && (g != null) && g.isFile()) return g;
		throw new FileNotFoundException();
	}

	@Override
	public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
		if (!"r".equals(mode)) throw new FileNotFoundException();
		return ParcelFileDescriptor.open(dosya(uri), ParcelFileDescriptor.MODE_READ_ONLY);
	}

	@Override
	public String getType(Uri uri) {
		return "application/vnd.android.package-archive";
	}

	@Override
	public Cursor query(Uri uri, String[] p, String s, String[] a, String o) {
		MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
		long boy;
		try {
			boy = dosya(uri).length();
		} catch (FileNotFoundException e) {
			boy = apk().length();
		}
		c.addRow(new Object[]{"arac-medya.apk", boy});
		return c;
	}

	@Override
	public Uri insert(Uri uri, ContentValues v) {
		return null;
	}

	@Override
	public int delete(Uri uri, String s, String[] a) {
		return 0;
	}

	@Override
	public int update(Uri uri, ContentValues v, String s, String[] a) {
		return 0;
	}
}
