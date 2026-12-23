package me.aap.fermata.addon.web;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Locale;
import java.util.Random;

import me.aap.utils.log.Log;

/**
 * Araç Medya: Arka koltuk ekranı. Telefonun erişim noktasına bağlı tablet/telefonlar tarayıcıdan
 * http://TELEFON:8765 adresini açar; TV kanallarını ve YouTube'u kendi ekranlarında izler.
 * Sürücünün ekranıyla ilgisi yoktur. Ayar: arac_kilit/arkaKoltuk (varsayılan kapalı), kod: arkaKod.
 */
final class ArkaKoltuk {
	static final int PORT = 8765;
	private static ServerSocket sunucu;
	private static Context ctx;

	private ArkaKoltuk() {
	}

	static synchronized boolean acik() {
		return (sunucu != null) && !sunucu.isClosed();
	}

	static String kod(Context c) {
		var sp = c.getSharedPreferences("arac_kilit", Context.MODE_PRIVATE);
		String k = sp.getString("arkaKod", null);
		if (k == null) {
			k = String.format(Locale.ROOT, "%04d", new java.security.SecureRandom().nextInt(10000));
			sp.edit().putString("arkaKod", k).apply();
		}
		return k;
	}

	/** Ayar açıksa başlat. */
	static void ayaraGore(Context c) {
		if (c.getSharedPreferences("arac_kilit", Context.MODE_PRIVATE).getBoolean("arkaKoltuk", false))
			baslat(c);
	}

	static synchronized void baslat(Context c) {
		if (acik()) return;
		ctx = c.getApplicationContext();
		try {
			ServerSocket s = new ServerSocket(PORT);
			sunucu = s;
			Thread t = new Thread(() -> dinle(s), "ArkaKoltuk");
			t.setDaemon(true);
			t.start();
			android.util.Log.w("AracTani", "arka koltuk acildi: " + adresler());
		} catch (Exception ex) {
			android.util.Log.w("AracTani", "arka koltuk acilamadi: " + ex);
		}
	}

	static synchronized void durdur() {
		try {
			if (sunucu != null) sunucu.close();
		} catch (Exception ignore) {
		}
		sunucu = null;
	}

	/** Telefonun yerel ağ adresleri (erişim noktası dahil). */
	static JSONArray adresler() {
		JSONArray out = new JSONArray();
		try {
			for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
				if (!n.isUp() || n.isLoopback()) continue;
				String ad = n.getName();
				if (ad.startsWith("rmnet") || ad.startsWith("ccmni") || ad.startsWith("dummy") || ad.startsWith("tun")) continue;
				for (InetAddress a : Collections.list(n.getInetAddresses())) {
					if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
					out.put("http://" + a.getHostAddress() + ":" + PORT);
				}
			}
		} catch (Exception ignore) {
		}
		return out;
	}

	private static void dinle(ServerSocket s) {
		while (!s.isClosed()) {
			try {
				Socket k = s.accept();
				Thread t = new Thread(() -> isle(k), "ArkaKoltukIstek");
				t.setDaemon(true);
				t.start();
			} catch (Exception ex) {
				if (!s.isClosed()) Log.d(ex, "Arka koltuk");
			}
		}
	}

	/* 5 yanlış koddan sonra o cihaz 10 dakika kilitlenir. */
	private static final java.util.Map<String, long[]> YANLIS = new java.util.HashMap<>();

	private static synchronized boolean kilitli(String ip) {
		long[] d = YANLIS.get(ip);
		if (d == null) return false;
		if (System.currentTimeMillis() - d[1] > 10 * 60 * 1000L) { YANLIS.remove(ip); return false; }
		return d[0] >= 5;
	}

	private static synchronized void yanlis(String ip) {
		long[] d = YANLIS.get(ip);
		if (d == null) YANLIS.put(ip, d = new long[2]);
		d[0]++;
		d[1] = System.currentTimeMillis();
	}

	private static synchronized void dogru(String ip) {
		YANLIS.remove(ip);
	}

	private static boolean yerel(InetAddress a) {
		return a.isSiteLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress();
	}

	private static void isle(Socket k) {
		try (k) {
			k.setSoTimeout(20000);
			if (!yerel(k.getInetAddress())) return;
			BufferedReader r = new BufferedReader(new InputStreamReader(k.getInputStream(), StandardCharsets.UTF_8));
			String ilk = r.readLine();
			if (ilk == null) return;
			String satir;
			while (((satir = r.readLine()) != null) && !satir.isEmpty()) {
				// başlıklar okunup geçilir
			}
			String[] p = ilk.split(" ");
			if (p.length < 2) return;
			Uri u = Uri.parse("http://x" + p[1]);
			String yol = u.getPath() == null ? "/" : u.getPath();
			OutputStream o = k.getOutputStream();
			if (yol.equals("/") || yol.equals("/index.html")) {
				gonder(o, 200, "text/html; charset=utf-8", varlik("arac/arka.html"));
				return;
			}
			if (!yol.startsWith("/api/")) {
				gonder(o, 404, "text/plain", "yok".getBytes(StandardCharsets.UTF_8));
				return;
			}
			String ip = k.getInetAddress().getHostAddress();
			if (kilitli(ip)) {
				json(o, 429, new JSONObject().put("hata", "kilit"));
				return;
			}
			if (!kod(ctx).equals(u.getQueryParameter("k"))) {
				yanlis(ip);
				json(o, 403, new JSONObject().put("hata", "kod"));
				return;
			}
			dogru(ip);
			switch (yol) {
				case "/api/kod" -> json(o, 200, new JSONObject().put("tamam", true));
				case "/api/tv" -> json(o, 200, AracKopru.listeAl(ctx, "tv"));
				case "/api/fav" -> json(o, 200, AracKopru.listeAl(ctx, "fav"));
				case "/api/adres" -> {
					String a = AracKopru.adresAl(ctx, u.getQueryParameter("id"));
					if (a == null) json(o, 404, new JSONObject().put("hata", "Yayın bulunamadı"));
					else json(o, 200, new JSONObject().put("adres", a));
				}
				case "/api/ara" -> json(o, 200, me.aap.fermata.auto.YtKaynak.ara(String.valueOf(u.getQueryParameter("q"))));
				case "/api/gecmis" -> json(o, 200, me.aap.fermata.auto.YtKaynak.gecmis(ctx));
				case "/api/yt" -> json(o, 200, new JSONObject().put("adres",
						me.aap.fermata.auto.YtKaynak.cozumle(String.valueOf(u.getQueryParameter("id")))));
				default -> gonder(o, 404, "text/plain", "yok".getBytes(StandardCharsets.UTF_8));
			}
		} catch (Throwable ex) {
			try {
				json(k.getOutputStream(), 500, new JSONObject().put("hata", String.valueOf(ex.getMessage())));
			} catch (Throwable ignore) {
			}
		}
	}

	private static byte[] varlik(String ad) throws Exception {
		try (InputStream in = ctx.getAssets().open(ad)) {
			ByteArrayOutputStream b = new ByteArrayOutputStream();
			byte[] buf = new byte[8192];
			int n;
			while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
			return b.toByteArray();
		}
	}

	private static void json(OutputStream o, int durum, Object j) throws Exception {
		gonder(o, durum, "application/json; charset=utf-8", j.toString().getBytes(StandardCharsets.UTF_8));
	}

	private static void gonder(OutputStream o, int durum, String tur, byte[] veri) throws Exception {
		String bas = "HTTP/1.1 " + durum + (durum == 200 ? " OK" : " Hata") + "\r\n" +
				"Content-Type: " + tur + "\r\nContent-Length: " + veri.length +
				"\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n";
		o.write(bas.getBytes(StandardCharsets.UTF_8));
		o.write(veri);
		o.flush();
	}
}
