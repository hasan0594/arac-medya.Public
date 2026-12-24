package me.aap.fermata.auto;

import android.view.KeyEvent;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Araç Medya: direksiyon ve ana ünite tuş testi. 20 saniye boyunca uygulamaya ulaşan tuşları ve
 * Android Auto oynatma komutlarını (sonraki, önceki, oynat...) sayar.
 */
public final class TusTesti {
	private static volatile long bitis;
	private static final Map<String, Integer> SAYIM = new LinkedHashMap<>();

	private TusTesti() {
	}

	public static synchronized void basla(int sn) {
		SAYIM.clear();
		bitis = System.currentTimeMillis() + sn * 1000L;
	}

	public static boolean suruyor() {
		return System.currentTimeMillis() < bitis;
	}

	public static long kalanSn() {
		return Math.max(0, (bitis - System.currentTimeMillis() + 999) / 1000);
	}

	/** Tuş olayı: yalnızca basılış sayılır. */
	public static void tus(KeyEvent e, String kaynak) {
		if (!suruyor() || (e == null) || (e.getAction() != KeyEvent.ACTION_DOWN) || (e.getRepeatCount() > 0)) return;
		kaydet(ad(e.getKeyCode()) + " (" + kaynak + ")");
	}

	/** Android Auto / sistem oynatma komutu. */
	public static void komut(String ad) {
		if (suruyor()) kaydet(ad + " (Android Auto komutu)");
	}

	private static synchronized void kaydet(String s) {
		Integer n = SAYIM.get(s);
		SAYIM.put(s, (n == null) ? 1 : n + 1);
		android.util.Log.w("AracTani", "tus testi: " + s);
	}

	/** {"suruyor":bool,"kalan":sn,"tuslar":[{"ad","sayi"}]} */
	public static synchronized String sonuc() {
		StringBuilder sb = new StringBuilder("{\"suruyor\":").append(suruyor()).append(",\"kalan\":").append(kalanSn()).append(",\"tuslar\":[");
		boolean ilk = true;
		for (Map.Entry<String, Integer> e : SAYIM.entrySet()) {
			if (!ilk) sb.append(',');
			ilk = false;
			sb.append("{\"ad\":").append(org.json.JSONObject.quote(e.getKey())).append(",\"sayi\":").append(e.getValue()).append('}');
		}
		return sb.append("]}").toString();
	}

	private static String ad(int k) {
		return switch (k) {
			case KeyEvent.KEYCODE_MEDIA_NEXT -> "Sonraki";
			case KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "Önceki";
			case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> "Oynat/Duraklat";
			case KeyEvent.KEYCODE_MEDIA_PLAY -> "Oynat";
			case KeyEvent.KEYCODE_MEDIA_PAUSE -> "Duraklat";
			case KeyEvent.KEYCODE_MEDIA_STOP -> "Durdur";
			case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> "İleri sar";
			case KeyEvent.KEYCODE_MEDIA_REWIND -> "Geri sar";
			case KeyEvent.KEYCODE_VOLUME_UP -> "Ses +";
			case KeyEvent.KEYCODE_VOLUME_DOWN -> "Ses −";
			case KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.KEYCODE_SEARCH -> "Sesli komut";
			case KeyEvent.KEYCODE_CALL -> "Telefon aç";
			case KeyEvent.KEYCODE_ENDCALL -> "Telefon kapat";
			case KeyEvent.KEYCODE_DPAD_UP -> "Yukarı";
			case KeyEvent.KEYCODE_DPAD_DOWN -> "Aşağı";
			case KeyEvent.KEYCODE_DPAD_LEFT -> "Sol";
			case KeyEvent.KEYCODE_DPAD_RIGHT -> "Sağ";
			case KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> "Seç";
			case KeyEvent.KEYCODE_BACK -> "Geri";
			default -> KeyEvent.keyCodeToString(k).replace("KEYCODE_", "");
		};
	}
}
