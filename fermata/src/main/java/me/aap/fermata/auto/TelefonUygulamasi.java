package me.aap.fermata.auto;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import me.aap.utils.log.Log;

/**
 * Araç Medya: telefondaki uygulamaları açar ("netflix aç", ana ekrandaki Netflix kutusu…).
 * Uygulama kurulu değilse Play Store'daki sayfasını açar.
 * Not: Netflix gibi korumalı uygulamaların görüntüsü arabaya aktarılamaz; telefonda açılır.
 */
public final class TelefonUygulamasi {
	/** Sesli komutta söylenen ad -> paket adı. */
	private static final Map<String, String> UYGULAMALAR = new LinkedHashMap<>();

	static {
		UYGULAMALAR.put("netflix", "com.netflix.mediaclient");
		UYGULAMALAR.put("disney plus", "com.disney.disneyplus");
		UYGULAMALAR.put("disney+", "com.disney.disneyplus");
		UYGULAMALAR.put("disney", "com.disney.disneyplus");
		UYGULAMALAR.put("prime video", "com.amazon.avod.thirdpartyclient");
		UYGULAMALAR.put("amazon prime", "com.amazon.avod.thirdpartyclient");
		UYGULAMALAR.put("prime", "com.amazon.avod.thirdpartyclient");
		UYGULAMALAR.put("spotify", "com.spotify.music");
		UYGULAMALAR.put("whatsapp", "com.whatsapp");
		UYGULAMALAR.put("waze", "com.waze");
		UYGULAMALAR.put("google haritalar", "com.google.android.apps.maps");
		UYGULAMALAR.put("haritalar", "com.google.android.apps.maps");
	}

	/** "netflix aç", "netflix'i aç", "netflix uygulamasını aç", "disney plus'ı başlat" … */
	private static final Pattern KOMUT = Pattern.compile(
			"^(.+?)(?:['’]?(?:i|ı|u|ü|yi|yı|yu|yü|ni|nı))?(?: uygulamas[ıi](?:n[ıi])?)? (?:aç|başlat|çalıştır)$");

	private TelefonUygulamasi() {
	}

	/**
	 * Sesli komut bir telefon uygulamasını açmaksa açar ve true döner.
	 */
	public static boolean sesliKomut(Context ctx, String cmd) {
		if (cmd == null) return false;
		Matcher m = KOMUT.matcher(cmd.trim().toLowerCase(new Locale("tr")));
		if (!m.matches()) return false;
		String paket = UYGULAMALAR.get(m.group(1).trim());
		if (paket == null) return false;
		ac(ctx, paket);
		return true;
	}

	/**
	 * Paketi verilen uygulamayı telefonda açar; kurulu değilse Play Store'u açar.
	 */
	public static void ac(Context ctx, String paket) {
		Context app = ctx.getApplicationContext();
		try {
			Intent i = app.getPackageManager().getLaunchIntentForPackage(paket);
			if (i == null) {
				i = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + paket));
			}
			i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
			app.startActivity(i);
		} catch (Exception ex) {
			Log.e(ex, "Uygulama acilamadi: ", paket);
		}
	}
}
