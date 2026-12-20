package me.aap.fermata.ui.view;

import android.annotation.SuppressLint;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.constraintlayout.widget.ConstraintLayout;

/**
 * Araç Medya: ana ekrandaki SON kartında canlı video önizlemesi.
 * Video penceresi (VideoView) küçültülüp kartın üstüne yerleştirilir; video çalmaya devam eder.
 * Karta dokununca tam ekrana geçilir.
 */
public final class MiniVideo {
	private static ViewGroup.LayoutParams asil;
	private static boolean acik;
	/** Önizlemenin ait olduğu video penceresi. Araba ekranı kapanıp yeniden açılınca yeni pencere gelir;
	 *  eski pencerenin "açık" durumu yenisine taşınmamalı (yoksa video siyah kalır). */
	private static java.lang.ref.WeakReference<VideoView> pencere = new java.lang.ref.WeakReference<>(null);
	private static final Rect son = new Rect();
	/** Karta dokununca çağrılır (tam ekrana geç). */
	public static volatile Runnable dokununca;

	private MiniVideo() {
	}

	public static boolean acik() {
		VideoView v = pencere.get();
		if (acik && ((v == null) || !v.isAttachedToWindow())) {
			acik = false;
			asil = null;
			son.setEmpty();
		}
		return acik;
	}

	/** Bu gövdenin penceresinde önizleme açık mı? */
	public static boolean acik(BodyLayout b) {
		return acik() && (pencere.get() == b.getVideoView());
	}

	/** Videoyu gövdenin içindeki r alanında (piksel) göster. Gövde video modundaysa bir şey yapmaz. */
	@SuppressLint("ClickableViewAccessibility")
	public static void goster(BodyLayout b, Rect r) {
		if (!b.isFrameMode() || (r.width() < 40) || (r.height() < 30)) {
			gizle(b);
			return;
		}
		VideoView vv = b.getVideoView();
		if (acik && (pencere.get() != vv)) {
			// Eski (kapanmış) araba ekranından kalan durum: sıfırla
			acik = false;
			asil = null;
			son.setEmpty();
		}
		if (!acik || !son.equals(r)) android.util.Log.w("AracTani", "mini goster " + r + " gorunur=" + vv.getVisibility());
		if (acik && son.equals(r) && (vv.getVisibility() == View.VISIBLE)) return;
		if (!acik) {
			asil = vv.getLayoutParams();
			// Video yüzeyi sayfanın üstünde görünsün (normalde arkasında durur)
			vv.getVideoSurface().setZOrderMediaOverlay(true);
		}
		ConstraintLayout.LayoutParams lp = new ConstraintLayout.LayoutParams(r.width(), r.height());
		lp.startToStart = ConstraintLayout.LayoutParams.PARENT_ID;
		lp.topToTop = ConstraintLayout.LayoutParams.PARENT_ID;
		lp.leftMargin = r.left;
		lp.topMargin = r.top;
		lp.setMarginStart(r.left);
		vv.setLayoutParams(lp);
		vv.setOnTouchListener((v, e) -> {
			if (e.getActionMasked() == MotionEvent.ACTION_UP) {
				Runnable d = dokununca;
				if (d != null) d.run();
			}
			return true;
		});
		vv.setTranslationZ(50);
		vv.setVisibility(View.VISIBLE);
		son.set(r);
		acik = true;
		pencere = new java.lang.ref.WeakReference<>(vv);
	}

	/** Önizlemeyi kapat, video penceresini eski haline getir (video sesi sürer). */
	public static void gizle(BodyLayout b) {
		if (!acik) return;
		VideoView vv = b.getVideoView();
		if (pencere.get() != vv) {
			// Başka (eski) pencereye aitti: sadece durumu sıfırla, bu pencereye dokunma
			acik = false;
			asil = null;
			son.setEmpty();
			return;
		}
		android.util.Log.w("AracTani", "mini gizle");
		acik = false;
		son.setEmpty();
		vv.setOnTouchListener(null);
		vv.setVisibility(View.GONE);
		vv.setTranslationZ(0);
		vv.getVideoSurface().setZOrderMediaOverlay(false);
		if (asil != null) vv.setLayoutParams(asil);
		asil = null;
	}
}
