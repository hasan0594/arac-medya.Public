package me.aap.fermata.auto;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static me.aap.utils.ui.UiUtils.toPx;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.car.app.SurfaceContainer;

import me.aap.fermata.R;
import me.aap.utils.log.Log;

/**
 * Araç Medya: arabada bölünmüş ekran. Bizim ekranımız sola daralır, sağda telefonun ekranı
 * görünür; sağ tarafa dokununca dokunuş telefona gider (Ayna ile aynı altyapı).
 */
final class Bolunmus {
	/** Sol (Araç Medya) payı: dokunarak sırayla değişir. */
	private static final float[] PAYLAR = {0.52f, 0.40f, 0.30f};
	private static int payNo;
	private static FrameLayout panel;
	private static MirrorDisplay md;
	private static SurfaceContainer sc;

	private Bolunmus() {
	}

	static void kur(MainCarActivity a) {
		BolunmusEkran.isleyici = () -> new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
			if (BolunmusEkran.acik) kapat(a);
			else ac(a);
		});
	}

	static void birak(MainCarActivity a) {
		if (BolunmusEkran.acik) kapat(a);
		BolunmusEkran.isleyici = null;
	}

	@SuppressLint("ClickableViewAccessibility")
	private static void ac(MainCarActivity a) {
		View ekran = a.findViewById(R.id.main_activity);
		if (ekran == null || !(ekran.getParent() instanceof ViewGroup kok)) return;
		Context ctx = a.getContext();
		int w = kok.getWidth(), h = kok.getHeight();
		if (w <= 0 || h <= 0) return;
		android.content.SharedPreferences sp = ctx.getSharedPreferences("arac_bolunmus", Context.MODE_PRIVATE);
		payNo = Math.max(0, Math.min(PAYLAR.length - 1, sp.getInt("pay", 0)));
		int yon = sp.getInt("yon", 0);
		MirrorDisplay.zorlaMod = yon;
		int sol = Math.round(w * PAYLAR[payNo]), sag = w - sol;

		ViewGroup.LayoutParams lp = ekran.getLayoutParams();
		lp.width = sol;
		ekran.setLayoutParams(lp);

		// Shizuku hazırsa: telefon ekranı yerine görünmeyen ikinci ekran (telefon kilitli kalabilir)
		sanal = SanalEkran.kullan(ctx);
		// Araba bağlanınca Shizuku birkaç saniye geç hazır oluyor: o arada telefon ekranının aynası
		// gösterilmesin, gizli ekran hazırlanana kadar beklensin (en çok ~30 sn, sonra ayna)
		boolean sanalIstek = ctx.getSharedPreferences("arac_kilit", Context.MODE_PRIVATE).getBoolean("sanal", true);
		long simdi = System.currentTimeMillis();
		if (sanal || (simdi - bekleBas > 120000)) { bekleSay = 0; bekleBas = simdi; }
		boolean bekle = sanalIstek && !sanal && (bekleSay < 20);
		md = (sanal || bekle) ? null : MirrorDisplay.get();
		panel = new FrameLayout(ctx);
		panel.setBackgroundColor(Color.BLACK);
		panel.setLayoutParams(new FrameLayout.LayoutParams(sag, MATCH_PARENT));
		panel.setTranslationX(sol);
		// Düğmeler üstte ayrı şeritte, görüntü onun altında (düğmeler görüntünün üstüne binmesin)
		int serit = (int) toPx(ctx, 52);
		SurfaceView s = new SurfaceView(ctx);
		FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT);
		slp.topMargin = serit;
		s.setLayoutParams(slp);
		s.setOnTouchListener((v, e) -> {
			if (sanal && SanalEkran.aktif()) {
				SanalEkran.dokun(e);
				return true;
			}
			if (md == null) return true;
			if (sc != null) md.setSurface(sc);
			return md.motionEvent(e);
		});
		s.getHolder().addCallback(new SurfaceHolder.Callback() {
			@Override
			public void surfaceCreated(@NonNull SurfaceHolder hd) {
				var r = hd.getSurfaceFrame();
				sc = new SurfaceContainer(hd.getSurface(), r.width(), r.height(),
						ctx.getResources().getDisplayMetrics().densityDpi);
				if (sanal) {
					if (!SanalEkran.aktif() && !sanalAciliyor) sanalAc(a, hd.getSurface(), r.width(), r.height());
				}
				else if (md != null) md.setSurface(sc);
			}

			@Override
			public void surfaceChanged(@NonNull SurfaceHolder hd, int f, int ww, int hh) {
				sc = new SurfaceContainer(hd.getSurface(), ww, hh, ctx.getResources().getDisplayMetrics().densityDpi);
				if (sanal) {
					if (!SanalEkran.aktif() && !sanalAciliyor) sanalAc(a, hd.getSurface(), ww, hh);
				} else if (md != null) md.setSurface(sc);
			}

			@Override
			public void surfaceDestroyed(@NonNull SurfaceHolder hd) {
				if (sanal) SanalEkran.kapat();
				else if ((sc != null) && (md != null)) md.releaseSurface(sc);
				sc = null;
			}
		});
		panel.addView(s);
		if (bekle) {
			android.widget.TextView hz = new android.widget.TextView(ctx);
			hz.setText("Gizli ekran hazırlanıyor…");
			hz.setTextColor(0xFFC9D2E3);
			hz.setTextSize(15);
			hz.setGravity(Gravity.CENTER);
			hz.setLayoutParams(new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));
			panel.addView(hz);
			if (bekleSay == 0) AdbYerel.shizukuBaslat(ctx, "bolunmus");
			new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
				if (panel == null) return; // bu arada kapatıldı
				bekleSay++;
				if (SanalEkran.kullan(ctx) || (bekleSay >= 20)) {
					android.util.Log.w("AracTani", "bolunmus: gizli ekran bekleme bitti, hazir=" + SanalEkran.kullan(ctx) + " deneme=" + bekleSay);
					yenidenAc(a);
				} else {
					yenidenBekle(a);
				}
			}, 1500);
		}
		// Sürüşte video uygulaması açıksa sağ tarafı ört (ses sürer); araç durunca kalkar
		android.widget.TextView ort = new android.widget.TextView(ctx);
		ort.setText("Sürüş sırasında video gösterilmez\nAraç durunca görüntü geri gelir");
		ort.setTextColor(0xFFF3F1EC);
		ort.setTextSize(16);
		ort.setGravity(android.view.Gravity.CENTER);
		ort.setBackgroundColor(0xF2060608);
		ort.setClickable(true);
		ort.setVisibility(View.GONE);
		FrameLayout.LayoutParams olp = new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT);
		olp.topMargin = serit;
		ort.setLayoutParams(olp);
		panel.addView(ort);
		ortu = ort;
		ortuDenetle(ctx, ort);
		View seritArka = new View(ctx);
		seritArka.setBackgroundColor(0xFF0E1428);
		seritArka.setLayoutParams(new FrameLayout.LayoutParams(MATCH_PARENT, serit));
		panel.addView(seritArka);
		panel.addView(dugmeler(a));
		// Sol ile sağı ayıran ince çizgi
		View cizgi = new View(ctx);
		cizgi.setBackgroundColor(0x553DDBC4);
		cizgi.setLayoutParams(new FrameLayout.LayoutParams((int) toPx(ctx, 2), MATCH_PARENT));
		panel.addView(cizgi);
		kok.addView(panel);
		BolunmusEkran.acik = true;
		Log.i("Bolunmus ekran acildi");
	}

	private static boolean sanal;
	private static View ortu;
	private static boolean ortuAcik;
	private static long hizliBas, yavasBas;
	private static final java.util.Set<String> VIDEO = new java.util.HashSet<>(java.util.Arrays.asList(
			"com.netflix.mediaclient", "com.google.android.youtube", "com.google.android.apps.youtube.music",
			"com.disney.disneyplus", "com.amazon.avod.thirdpartyclient", "com.exxen.android", "com.blutv",
			"tv.tabii.app", "com.mubi", "tv.twitch.android.app", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill",
			"com.dmdigital.gain", "com.digiturk.ligtv", "com.dsmart.go", "tr.com.turkcell.tvplus", "com.hbo.hbonow",
			"com.vimeo.android.videoapp", "org.videolan.vlc", "com.mxtech.videoplayer.ad", "com.instagram.android",
			"com.facebook.katana", "com.google.android.apps.youtube.kids", "com.netflix.ninja"));

	private static void ortuDenetle(Context ctx, View o) {
		if ((o == null) || (o != ortu) || (panel == null)) return;
		String son = ctx.getSharedPreferences("arac_bolunmus", Context.MODE_PRIVATE).getString("sonUyg", "");
		boolean video = (son != null) && VIDEO.contains(son);
		double kmh = SurusTakip.anlikHiz();
		long t = System.currentTimeMillis();
		if (!video) { ortuAcik = false; hizliBas = yavasBas = 0; }
		else if (kmh >= 15) { yavasBas = 0; if (hizliBas == 0) hizliBas = t; if (t - hizliBas >= 3000) ortuAcik = true; }
		else if ((kmh >= 0) && (kmh <= 5)) { hizliBas = 0; if (yavasBas == 0) yavasBas = t; if (t - yavasBas >= 4000) ortuAcik = false; }
		else if (kmh < 0) { hizliBas = 0; }
		o.setVisibility(ortuAcik ? View.VISIBLE : View.GONE);
		o.postDelayed(() -> ortuDenetle(ctx, o), 1000);
	}

	/** Sanal ekranı aç; olmazsa telefon ekranını yansıtmaya dön. */
	private static volatile boolean sanalAciliyor;

	/** Yandex Navigasyon, yoksa Yandex Haritalar. */
	static final String[] YANDEX = {"ru.yandex.yandexnavi", "ru.yandex.yandexmaps"};

	private static void sanalAc(MainCarActivity a, android.view.Surface s, int w, int h) {
		sanalAciliyor = true;
		Context ctx = a.getContext();
		android.content.SharedPreferences dp = ctx.getSharedPreferences("arac_bolunmus", Context.MODE_PRIVATE);
		// Klavyeli türde ekran küçük (≈400x350): 160 yoğunlukta klavye bütün ekranı kaplıyor, harfler üst üste
		// biniyordu. Bir kereliğine 110'a indirilir; "A" düğmesiyle değiştirilebilir.
		if ((SanalEkran.tur(ctx) == 3) && !dp.getBoolean("dpiKlavye", false))
			dp.edit().putBoolean("dpiKlavye", true).putInt("dpi", 110).apply();
		int dpi = dp.getInt("dpi", Math.max(120, ctx.getResources().getDisplayMetrics().densityDpi));
		SanalEkran.olustur(ctx, s, w, h, dpi, id -> {
			sanalAciliyor = false;
			if (id >= 0) {
				Log.i("Sanal ekran acildi: ", id);
				android.util.Log.w("AracTani", "sanal ekran acildi id=" + id + " " + w + "x" + h + " dpi=" + dpi + " tur=" + SanalEkran.tur(ctx));
				android.content.SharedPreferences bp = ctx.getSharedPreferences("arac_bolunmus", Context.MODE_PRIVATE);
				String son = bp.getString("sonUyg", null);
				// Varsayılan: gizli ekranda önce Yandex navigasyon açılır (orada sorunsuz çalışıyor)
				if ("yandex".equals(bp.getString("gizliIlk", "yandex"))) {
					for (String y : YANDEX) {
						if (SanalEkran.uygulamaAc(ctx, y)) {
							android.util.Log.w("AracTani", "gizli ekranda yandex acildi: " + y);
							return;
						}
					}
				}
				// Son kullanılan uygulama yoksa ya da açılamazsa kendi uygulama listemizi göster (Samsung ana ekranı burada boş kalır)
				if ((son == null) || !SanalEkran.uygulamaAc(ctx, son)) SanalEkran.baslatici(ctx);
				return;
			}
			Log.w("Sanal ekran acilamadi, yansitmaya donuluyor: ", SanalEkran.hata());
			android.util.Log.w("AracTani", "sanal ekran acilamadi: " + SanalEkran.hata());
			android.widget.Toast.makeText(ctx, "Sanal ekran açılamadı, telefon ekranı gösteriliyor", android.widget.Toast.LENGTH_LONG).show();
			sanal = false;
			md = MirrorDisplay.get();
			if (sc != null) md.setSurface(sc);
		});
	}

	/** Boyut / yön değişince paneli yeni ölçüyle baştan kur. */
	private static int bekleSay;
	private static long bekleBas;

	/** Shizuku hazır olana kadar 1,5 sn'de bir yeniden bakar (paneli yeniden kurmadan). */
	private static void yenidenBekle(MainCarActivity a) {
		Context ctx = a.getContext();
		new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
			if (panel == null) return;
			bekleSay++;
			if (SanalEkran.kullan(ctx) || (bekleSay >= 20)) {
				android.util.Log.w("AracTani", "bolunmus: gizli ekran bekleme bitti, hazir=" + SanalEkran.kullan(ctx) + " deneme=" + bekleSay);
				yenidenAc(a);
			} else {
				yenidenBekle(a);
			}
		}, 1500);
	}

	private static void yenidenAc(MainCarActivity a) {
		kapat(a);
		new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> ac(a), 250);
	}

	private static void kapat(MainCarActivity a) {
		View ekran = a.findViewById(R.id.main_activity);
		if (ekran != null) {
			ViewGroup.LayoutParams lp = ekran.getLayoutParams();
			lp.width = MATCH_PARENT;
			ekran.setLayoutParams(lp);
		}
		if (panel != null) {
			if (panel.getParent() instanceof ViewGroup g) g.removeView(panel);
			panel = null;
			ortu = null;
		}
		if (md != null) {
			if (sc != null) md.releaseSurface(sc);
			md.release();
			md = null;
		}
		if (sanal) SanalEkran.kapat();
		sanal = false;
		sc = null;
		MirrorDisplay.zorlaMod = 0;
		BolunmusEkran.acik = false;
	}

	/** Sağ panelin üstünde: telefonun ana ekranı, uygulamalar, geri ve kapat. */
	private static View dugmeler(MainCarActivity a) {
		Context ctx = a.getContext();
		int b = (int) toPx(ctx, 40), p = (int) toPx(ctx, 6);
		LinearLayout l = new LinearLayout(ctx);
		l.setOrientation(LinearLayout.HORIZONTAL);
		l.setPadding(p, p, p, p);
		FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
				ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
		l.setLayoutParams(flp);
		l.addView(dugme(ctx, b, R.drawable.home, null, v -> {
			if (sanal) SanalEkran.baslatici(a.getContext());
			else MirrorActivity.onHomeButtonClick();
		}));
		l.addView(dugme(ctx, b, R.drawable.back, null, v -> {
			if (sanal) SanalEkran.tus(android.view.KeyEvent.KEYCODE_BACK);
			else MirrorActivity.onBackButtonClick();
		}));
		if (sanal) {
			// Araç Medya klavyesi: sol taraftaki sayfada açılır, yazılan gizli ekrandaki kutuya gider
			l.addView(dugme(ctx, b, 0, "⌨", v -> {
				Runnable r = SanalEkran.klavyeAcDinleyici;
				if (r != null) r.run();
				else android.widget.Toast.makeText(ctx, "Önce Araç Medya ana ekranını açın", android.widget.Toast.LENGTH_SHORT).show();
			}));
			// Yazı boyutu (Mola'daki "120" düğmesi): sanal ekranın yoğunluğu 100 → 110 → 130 → 160 → 200
			l.addView(dugme(ctx, b, 0, "A", v -> {
				var sp = ctx.getSharedPreferences("arac_bolunmus", Context.MODE_PRIVATE);
				int d = sp.getInt("dpi", 160);
				d = (d < 105) ? 110 : (d < 115) ? 130 : (d < 145) ? 160 : (d < 180) ? 200 : 100;
				sp.edit().putInt("dpi", d).apply();
				android.widget.Toast.makeText(ctx, "Yoğunluk: " + d, android.widget.Toast.LENGTH_SHORT).show();
				yenidenAc(a);
			}));
		} else l.addView(dugme(ctx, b, 0, "⟳", v -> {
			var sp = ctx.getSharedPreferences("arac_bolunmus", Context.MODE_PRIVATE);
			int yeni = (sp.getInt("yon", 0) == 1) ? 2 : 1;
			sp.edit().putInt("yon", yeni).apply();
			MirrorDisplay.yonUygula(yeni);
			yenidenAc(a);
		}));
		l.addView(dugme(ctx, b, 0, "⇔", v -> {
			var sp = ctx.getSharedPreferences("arac_bolunmus", Context.MODE_PRIVATE);
			sp.edit().putInt("pay", (payNo + 1) % PAYLAR.length).apply();
			yenidenAc(a);
		}));
		l.addView(dugme(ctx, b, 0, "✕", v -> kapat(a)));
		return l;
	}

	private static View dugme(Context ctx, int b, int ikon, String yazi, View.OnClickListener tik) {
		GradientDrawable bg = new GradientDrawable();
		bg.setShape(GradientDrawable.OVAL);
		bg.setColor(0xCC15203A);
		View v;
		if (ikon != 0) {
			ImageView i = new ImageView(ctx);
			i.setImageResource(ikon);
			i.setColorFilter(Color.WHITE);
			int ip = b / 4;
			i.setPadding(ip, ip, ip, ip);
			v = i;
		} else {
			TextView t = new TextView(ctx);
			t.setText(yazi);
			t.setTextColor(Color.WHITE);
			t.setTextSize(18);
			t.setGravity(Gravity.CENTER);
			v = t;
		}
		v.setBackground(bg);
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(b, b);
		lp.setMarginStart(b / 5);
		v.setLayoutParams(lp);
		v.setOnClickListener(tik);
		return v;
	}
}
