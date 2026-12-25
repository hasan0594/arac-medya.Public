package tr.hasan.arac;

import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import me.aap.fermata.auto.SanalEkran;

/**
 * Araç Medya: gizli ekran için görünmez klavye (giriş yöntemi).
 * <p>
 * Gizli ekran açıkken telefonun klavyesinin yerine geçer. Kendisi hiçbir şey göstermez, böylece
 * gizli ekranda (ör. Yandex) Samsung klavyesi çıkmaz. Arama kutusuna dokununca arabadaki Araç Medya
 * klavyesini açar; o klavyeden basılan harfler doğrudan bu giriş yöntemi üzerinden kutuya yazılır
 * (Türkçe harfler dahil, pano gerekmez). Gizli ekran kapanınca eski klavyeye geri dönülür.
 */
public class AracIme extends InputMethodService {
	public static final String KLAS = "tr.hasan.arac.AracIme";
	private static volatile AracIme ben;
	private final Handler ana = new Handler(Looper.getMainLooper());
	private long sonAcma;

	public static String kimlik(Context c) {
		return c.getPackageName() + "/" + KLAS;
	}

	/** Şu an bu giriş yöntemi bir yazı kutusuna bağlı mı? */
	public static boolean bagli() {
		AracIme i = ben;
		return (i != null) && (i.getCurrentInputConnection() != null) && i.yaziKutusu(i.getCurrentInputEditorInfo());
	}

	/** Araç Medya klavyesinden gelen tuşu kutuya yazar. tur: "k", "sil", "bosluk", "giris". false: bağlı değil. */
	public static boolean yaz(String tur, String ch) {
		AracIme i = ben;
		if ((i == null) || (i.getCurrentInputConnection() == null)) return false;
		i.ana.post(() -> i.isle(tur, ch));
		return true;
	}

	@Override
	public void onCreate() {
		super.onCreate();
		ben = this;
	}

	@Override
	public void onDestroy() {
		if (ben == this) ben = null;
		super.onDestroy();
	}

	@Override
	public View onCreateInputView() {
		View v = new View(this);
		v.setMinimumHeight(0);
		return v;
	}

	@Override
	public boolean onEvaluateInputViewShown() {
		return false; // hiçbir zaman klavye alanı açma
	}

	@Override
	public boolean onEvaluateFullscreenMode() {
		return false;
	}

	@Override
	public void onStartInput(EditorInfo ei, boolean yeniden) {
		super.onStartInput(ei, yeniden);
		if (!SanalEkran.aktif()) {
			// Gizli ekran kapalı (uygulama çökmüş ya da araba ayrılmış olabilir): telefonun klavyesine dön
			eskiyeDon();
			return;
		}
		if (yeniden || !yaziKutusu(ei)) return;
		// Araç Medya'nın kendi sayfalarındaki kutular kendi klavyesini zaten açıyor
		if ((ei.packageName != null) && ei.packageName.equals(getPackageName())) return;
		long t = System.currentTimeMillis();
		if (t - sonAcma < 1500) return;
		sonAcma = t;
		Runnable r = SanalEkran.klavyeAcDinleyici;
		if (r != null) ana.post(r);
	}

	boolean yaziKutusu(EditorInfo ei) {
		return (ei != null) && ((ei.inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_NULL);
	}

	private void isle(String tur, String ch) {
		InputConnection ic = getCurrentInputConnection();
		if (ic == null) return;
		switch (tur) {
			case "sil" -> {
				CharSequence s = ic.getSelectedText(0);
				if ((s != null) && (s.length() > 0)) ic.commitText("", 1);
				else ic.deleteSurroundingText(1, 0);
			}
			case "bosluk" -> ic.commitText(" ", 1);
			case "giris" -> {
				EditorInfo ei = getCurrentInputEditorInfo();
				int eylem = (ei == null) ? EditorInfo.IME_ACTION_NONE : (ei.imeOptions & EditorInfo.IME_MASK_ACTION);
				boolean girisYok = (ei != null) && ((ei.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0);
				if (!girisYok && (eylem != EditorInfo.IME_ACTION_NONE) && (eylem != EditorInfo.IME_ACTION_UNSPECIFIED)) {
					ic.performEditorAction(eylem);
				} else {
					sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
				}
			}
			default -> {
				if ((ch != null) && !ch.isEmpty()) ic.commitText(ch, 1);
			}
		}
	}

	private void eskiyeDon() {
		if (android.os.Build.VERSION.SDK_INT < 28) return;
		String eski = getSharedPreferences("arac_bolunmus", MODE_PRIVATE).getString("eskiKlavye", null);
		try {
			if ((eski != null) && !eski.isEmpty() && !eski.endsWith(KLAS)) {
				switchInputMethod(eski);
				return;
			}
		} catch (Throwable ignore) {
		}
		try {
			switchToPreviousInputMethod();
		} catch (Throwable ignore) {
		}
	}
}
