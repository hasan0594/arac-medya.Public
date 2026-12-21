package me.aap.fermata.auto;

import android.content.Context;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;

import javax.crypto.Cipher;

/**
 * Araç Medya: telefonun kendi hata ayıklama bağlantısına (127.0.0.1:5555, "adb tcpip 5555" ile açılır)
 * bağlanan küçük bir ADB istemcisi. Arabada USB "Android Auto moduna" geçince Shizuku durabiliyor;
 * bu bağlantıyla Shizuku Wi-Fi olmadan yeniden başlatılır. İlk bağlantıda telefonda bir kez
 * "USB hata ayıklamaya izin ver" sorulur ("Her zaman izin ver").
 */
public final class AdbYerel {
	private static final int A_CNXN = 0x4e584e43, A_AUTH = 0x48545541, A_OPEN = 0x4e45504f, A_OKAY = 0x59414b4f,
			A_CLSE = 0x45534c43, A_WRTE = 0x45545257;
	private static final int VERSIYON = 0x01000000, MAKS = 256 * 1024;
	private static final byte[] SHA1_ONEK = {0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14};

	private AdbYerel() {
	}

	/** Komutu çalıştırır, çıktısını döner. Hata olursa IOException. */
	public static String calistir(Context c, String komut, int zamanAsimiMs) throws Exception {
		KeyPair kp = anahtar(c);
		try (Socket s = new Socket()) {
			s.connect(new InetSocketAddress("127.0.0.1", 5555), 3000);
			s.setSoTimeout(zamanAsimiMs);
			DataInputStream in = new DataInputStream(s.getInputStream());
			OutputStream out = s.getOutputStream();
			gonder(out, A_CNXN, VERSIYON, MAKS, "host::\0".getBytes(StandardCharsets.UTF_8));
			boolean anahtarGonderildi = false, imzalandi = false;
			while (true) {
				Mesaj m = oku(in);
				if (m.komut == A_CNXN) break;
				if (m.komut != A_AUTH) continue;
				if ((m.arg0 == 1) && !imzalandi) {
					imzalandi = true;
					gonder(out, A_AUTH, 2, 0, imzala(kp, m.veri));
				} else if (!anahtarGonderildi) {
					anahtarGonderildi = true;
					// Telefonda "USB hata ayıklamaya izin ver?" çıkar; kullanıcının onayını bekle
					s.setSoTimeout(60000);
					gonder(out, A_AUTH, 3, 0, androidAnahtari((RSAPublicKey) kp.getPublic()));
				}
			}
			s.setSoTimeout(zamanAsimiMs);
			int yerel = 1;
			gonder(out, A_OPEN, yerel, 0, ("shell:" + komut + "\0").getBytes(StandardCharsets.UTF_8));
			ByteArrayOutputStream cikti = new ByteArrayOutputStream();
			while (true) {
				Mesaj m;
				try {
					m = oku(in);
				} catch (java.net.SocketTimeoutException e) {
					break; // Shizuku sunucusu arka plana geçti, kabuk açık kalmış olabilir
				}
				if (m.komut == A_WRTE) {
					cikti.write(m.veri);
					gonder(out, A_OKAY, yerel, m.arg0, new byte[0]);
					if (cikti.toString("UTF-8").contains("exit with 0")) break;
				} else if (m.komut == A_CLSE) {
					break;
				}
			}
			return cikti.toString("UTF-8");
		}
	}

	/** 5555 açık mı (adb tcpip 5555 yapılmış mı)? */
	public static boolean acikMi() {
		try (Socket s = new Socket()) {
			s.connect(new InetSocketAddress("127.0.0.1", 5555), 1500);
			return true;
		} catch (IOException e) {
			return false;
		}
	}

	private static final class Mesaj {
		int komut, arg0, arg1;
		byte[] veri;
	}

	private static Mesaj oku(DataInputStream in) throws IOException {
		byte[] b = new byte[24];
		in.readFully(b);
		ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
		Mesaj m = new Mesaj();
		m.komut = bb.getInt();
		m.arg0 = bb.getInt();
		m.arg1 = bb.getInt();
		int boy = bb.getInt();
		m.veri = new byte[boy];
		if (boy > 0) in.readFully(m.veri);
		return m;
	}

	private static void gonder(OutputStream out, int komut, int a0, int a1, byte[] veri) throws IOException {
		int top = 0;
		for (byte x : veri) top += (x & 0xff);
		ByteBuffer bb = ByteBuffer.allocate(24 + veri.length).order(ByteOrder.LITTLE_ENDIAN);
		bb.putInt(komut).putInt(a0).putInt(a1).putInt(veri.length).putInt(top).putInt(~komut);
		bb.put(veri);
		out.write(bb.array());
		out.flush();
	}

	/** ADB, 20 baytlık jetonu SHA-1 özeti gibi PKCS#1 v1.5 ile imzalatır. */
	private static byte[] imzala(KeyPair kp, byte[] jeton) throws Exception {
		Cipher c = Cipher.getInstance("RSA/ECB/PKCS1Padding");
		c.init(Cipher.ENCRYPT_MODE, kp.getPrivate());
		byte[] d = new byte[SHA1_ONEK.length + jeton.length];
		System.arraycopy(SHA1_ONEK, 0, d, 0, SHA1_ONEK.length);
		System.arraycopy(jeton, 0, d, SHA1_ONEK.length, jeton.length);
		return c.doFinal(d);
	}

	/** Android'in adbkey.pub biçimi (mincrypt RSAPublicKey yapısı, base64) + " ad\0". */
	private static byte[] androidAnahtari(RSAPublicKey k) {
		BigInteger n = k.getModulus();
		int kelime = 2048 / 32;
		BigInteger r32 = BigInteger.ONE.shiftLeft(32);
		BigInteger n0inv = n.mod(r32).modInverse(r32).negate().mod(r32);
		BigInteger rr = BigInteger.ONE.shiftLeft(4096).mod(n);
		ByteBuffer bb = ByteBuffer.allocate(4 + 4 + 256 + 256 + 4).order(ByteOrder.LITTLE_ENDIAN);
		bb.putInt(kelime);
		bb.putInt(n0inv.intValue());
		bb.put(kucukUc(n, 256));
		bb.put(kucukUc(rr, 256));
		bb.putInt(k.getPublicExponent().intValue());
		String s = Base64.encodeToString(bb.array(), Base64.NO_WRAP) + " AracMedya@telefon\0";
		return s.getBytes(StandardCharsets.UTF_8);
	}

	private static byte[] kucukUc(BigInteger v, int boy) {
		byte[] b = v.toByteArray(); // büyük uçlu
		byte[] r = new byte[boy];
		for (int i = 0; i < boy && i < b.length; i++) r[i] = b[b.length - 1 - i];
		return r;
	}

	private static synchronized KeyPair anahtar(Context c) throws Exception {
		File ozel = new File(c.getFilesDir(), "adbkey"), acik = new File(c.getFilesDir(), "adbkey.pub.der");
		KeyFactory kf = KeyFactory.getInstance("RSA");
		if (ozel.isFile() && acik.isFile()) {
			return new KeyPair(kf.generatePublic(new X509EncodedKeySpec(oku(acik))),
					kf.generatePrivate(new PKCS8EncodedKeySpec(oku(ozel))));
		}
		KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
		g.initialize(2048);
		KeyPair kp = g.generateKeyPair();
		try (OutputStream o = new FileOutputStream(ozel)) {
			o.write(kp.getPrivate().getEncoded());
		}
		try (OutputStream o = new FileOutputStream(acik)) {
			o.write(kp.getPublic().getEncoded());
		}
		return kp;
	}

	private static byte[] oku(File f) throws IOException {
		try (InputStream in = new FileInputStream(f)) {
			ByteArrayOutputStream b = new ByteArrayOutputStream();
			byte[] buf = new byte[4096];
			for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
			return b.toByteArray();
		}
	}

	/** Son deneme sonucu (Ayarlar'da gösterilir). */
	public static volatile String sonDurum = "";

	/** Bağlantıyı dener (izin sorusu bu sırada çıkar); Shizuku çalışıyorsa sadece dener, durmuşsa başlatır. */
	public static void dene(Context c) {
		Context app = c.getApplicationContext();
		if (!"hazir".equals(AracKilit.shizukuDurum(app))) {
			shizukuBaslat(app, "dugme");
			return;
		}
		sonDurum = "Bağlanılıyor… telefonda izin sorulursa \"Her zaman izin ver\" de.";
		new Thread(() -> {
			try {
				String o = calistir(app, "echo arac-tamam", 10000);
				sonDurum = o.contains("arac-tamam")
						? "Hazır ✓ Arabada Shizuku durursa kendiliğinden yeniden başlar."
						: "Bağlandı ama yanıt gelmedi: " + o.trim();
			} catch (Throwable err) {
				sonDurum = "Olmadı: " + err.getMessage();
			}
			android.util.Log.w("AracTani", "adb 5555 deneme: " + sonDurum);
		}, "AracAdbDene").start();
	}

	/* ---------------- Shizuku'yu yeniden başlat ---------------- */

	private static volatile boolean basliyor;

	/** Shizuku durmuşsa 5555 üzerinden yeniden başlatır (arka planda). */
	public static void shizukuBaslat(Context c, String neden) {
		Context app = c.getApplicationContext();
		if (basliyor || "hazir".equals(AracKilit.shizukuDurum(app))) return;
		basliyor = true;
		new Thread(() -> {
			try {
				if (!acikMi()) {
					android.util.Log.w("AracTani", "shizuku yeniden (" + neden + "): 5555 kapali (bilgisayarda shizuku_baslat.bat)");
					sonDurum = "5555 kapalı: telefonu bilgisayara bağlayıp shizuku_baslat.bat'ı çalıştır.";
					return;
				}
				String k = "p=$(pm path moe.shizuku.privileged.api | head -1 | cut -d: -f2); $(dirname $p)/lib/arm64/libshizuku.so";
				sonDurum = "Shizuku başlatılıyor…";
				String o = calistir(app, k, 15000);
				String son = o.trim();
				if (son.length() > 160) son = son.substring(son.length() - 160);
				android.util.Log.w("AracTani", "shizuku yeniden (" + neden + "): " + son.replace('\n', ' '));
				for (int i = 0; (i < 10) && !"hazir".equals(AracKilit.shizukuDurum(app)); i++) Thread.sleep(1000);
				android.util.Log.w("AracTani", "shizuku yeniden sonuc: " + AracKilit.shizukuDurum(app));
				sonDurum = "hazir".equals(AracKilit.shizukuDurum(app)) ? "Shizuku yeniden başladı ✓" : "Shizuku başlamadı: " + son;
			} catch (Throwable err) {
				android.util.Log.w("AracTani", "shizuku yeniden hata (" + neden + "): " + err);
				sonDurum = "Olmadı: " + err.getMessage();
			} finally {
				basliyor = false;
			}
		}, "AracShizukuYeniden").start();
	}
}
