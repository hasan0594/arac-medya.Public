package me.aap.fermata.auto;

import android.media.audiofx.Visualizer;

import me.aap.fermata.media.engine.AudioEffects;
import me.aap.utils.log.Log;

/**
 * Araç Medya: çalan sesin frekans dağılımı (müzikle hareket eden ışıklar için).
 * Android'in Visualizer aracını çalan oturuma bağlar; olmazsa null döner ve sayfa
 * kendi yumuşak animasyonunu kullanır.
 */
public final class Spektrum {
	private static final int BANT = 24;
	private static Visualizer vis;
	private static int oturum = -1;
	private static final float[] yumusak = new float[BANT];
	private static long sonHata;

	private Spektrum() {
	}

	/** 0-100 arası BANT değer; kullanılamıyorsa null. */
	public static synchronized int[] oku() {
		if (System.currentTimeMillis() - sonHata < 10000) return null; // hata sonrası 10 sn bekle
		try {
			int s = AudioEffects.aracSonOturum;
			if ((vis == null) || (s != oturum)) {
				birak();
				oturum = s;
				vis = new Visualizer(s);
				vis.setEnabled(false);
				int[] r = Visualizer.getCaptureSizeRange();
				vis.setCaptureSize(Math.min(1024, r[1]));
				vis.setScalingMode(Visualizer.SCALING_MODE_NORMALIZED);
				vis.setEnabled(true);
			}
			byte[] fft = new byte[vis.getCaptureSize()];
			if (vis.getFft(fft) != Visualizer.SUCCESS) return null;
			int n = fft.length / 2;
			int[] out = new int[BANT];
			// Logaritmik bantlar: bas sesler solda, tizler sağda
			for (int b = 0; b < BANT; b++) {
				int bas = (int) Math.max(1, Math.pow(n, (double) b / BANT));
				int son = (int) Math.max(bas + 1, Math.pow(n, (double) (b + 1) / BANT));
				double t = 0;
				int say = 0;
				for (int k = bas; (k < son) && (k < n); k++) {
					double re = fft[2 * k], im = fft[2 * k + 1];
					t += Math.hypot(re, im);
					say++;
				}
				double ort = (say == 0) ? 0 : t / say;
				double db = (ort <= 0) ? 0 : 20 * Math.log10(ort);
				float v = (float) Math.max(0, Math.min(1, db / 42.0));
				yumusak[b] = Math.max(v, yumusak[b] * 0.82f);
				out[b] = Math.round(yumusak[b] * 100);
			}
			return out;
		} catch (Throwable ex) {
			Log.d("Spektrum yok: ", ex);
			birak();
			oturum = -1;
			sonHata = System.currentTimeMillis();
			return null;
		}
	}

	public static synchronized void birak() {
		if (vis != null) {
			try {
				vis.setEnabled(false);
				vis.release();
			} catch (Throwable ignore) {
			}
			vis = null;
		}
	}
}
