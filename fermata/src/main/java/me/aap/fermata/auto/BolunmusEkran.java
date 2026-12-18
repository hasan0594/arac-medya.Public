package me.aap.fermata.auto;

/**
 * Araç Medya: bölünmüş ekran (solda bizim ekranımız, sağda telefonun ekranı).
 * Asıl iş arabadaki etkinlikte yapılır; o etkinlik açılınca işleyiciyi buraya koyar.
 */
public final class BolunmusEkran {
	/** Arabadaki etkinlik açıkken dolu: aç/kapat. */
	public static volatile Runnable isleyici;
	public static volatile boolean acik;

	private BolunmusEkran() {
	}

	/** Arabadaysa açar/kapatır ve true döner; telefonda false. */
	public static boolean degistir() {
		Runnable r = isleyici;
		if (r == null) return false;
		r.run();
		return true;
	}
}
