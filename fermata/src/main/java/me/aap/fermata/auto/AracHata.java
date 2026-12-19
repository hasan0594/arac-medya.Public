package me.aap.fermata.auto;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Araç Medya: çökme kaydı. Uygulama çökerse hatanın ayrıntısı bir dosyaya yazılır; Tanılama
 * raporu bunu ve Android'in tuttuğu son kapanma nedenlerini gösterir.
 */
public final class AracHata {
	private static File dosya;

	private AracHata() {
	}

	public static void kur(Context c) {
		dosya = new File(c.getFilesDir(), "son_cokme.txt");
		Thread.UncaughtExceptionHandler eski = Thread.getDefaultUncaughtExceptionHandler();
		Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
			try (PrintWriter w = new PrintWriter(new FileWriter(dosya, false))) {
				w.println(zaman(System.currentTimeMillis()) + " — iş parçacığı: " + t.getName());
				e.printStackTrace(w);
			} catch (Throwable ignore) {
			}
			if (eski != null) eski.uncaughtException(t, e);
		});
	}

	/** Rapor için: son çökme ve son kapanma nedenleri. */
	public static String rapor(Context c) {
		StringBuilder sb = new StringBuilder();
		File f = (dosya != null) ? dosya : new File(c.getFilesDir(), "son_cokme.txt");
		if (f.isFile()) {
			sb.append("[Son çökme]\n");
			try (InputStream in = new java.io.FileInputStream(f)) {
				byte[] b = new byte[(int) Math.min(f.length(), 12000)];
				int n = in.read(b);
				sb.append(new String(b, 0, Math.max(0, n), java.nio.charset.StandardCharsets.UTF_8)).append('\n');
			} catch (Exception e) {
				sb.append("okunamadı: ").append(e).append('\n');
			}
		}
		if (Build.VERSION.SDK_INT >= 30) {
			try {
				ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
				List<ApplicationExitInfo> l = am.getHistoricalProcessExitReasons(c.getPackageName(), 0, 6);
				sb.append("[Son kapanmalar]\n");
				for (ApplicationExitInfo i : l) {
					sb.append(zaman(i.getTimestamp())).append("  ").append(i.getProcessName())
							.append("  neden=").append(i.getReason()).append(" (").append(i.getDescription()).append(")")
							.append("  durum=").append(i.getStatus()).append('\n');
					if ((i.getReason() == ApplicationExitInfo.REASON_CRASH_NATIVE) || (i.getReason() == ApplicationExitInfo.REASON_ANR)) {
						try (InputStream in = i.getTraceInputStream()) {
							if (in != null) {
								byte[] b = new byte[6000];
								int n = in.read(b);
								if (n > 0) sb.append(new String(b, 0, n, java.nio.charset.StandardCharsets.UTF_8)).append('\n');
							}
						} catch (Exception ignore) {
						}
					}
				}
			} catch (Throwable ignore) {
			}
		}
		return sb.toString();
	}

	private static String zaman(long t) {
		return new SimpleDateFormat("dd.MM HH:mm:ss", Locale.ROOT).format(new Date(t));
	}
}
