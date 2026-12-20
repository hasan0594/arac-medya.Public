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
	private static final Rect son = new Rect();
	/** Karta dokununca çağrılır (tam ekrana geç). */
	public static volatile Runnable dokununca;

	private MiniVideo() {
	}

	public static boolean acik() {
		return acik;
	}

	/** Videoyu gövdenin içindeki r alanında (piksel) göster. Gövde video modundaysa bir şey yapmaz. */
	@SuppressLint("ClickableViewAccessibility")
	public static void goster(BodyLayout b, Rect r) {
		if (!b.isFrameMode() || (r.width() < 40) || (r.height() < 30)) {
			gizle(b);
			return;
		}
		VideoView vv = b.getVideoView();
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
	}

	/** Önizlemeyi kapat, video penceresini eski haline getir (video sesi sürer). */
	public static void gizle(BodyLayout b) {
		if (!acik) return;
		android.util.Log.w("AracTani", "mini gizle");
		acik = false;
		son.setEmpty();
		VideoView vv = b.getVideoView();
		vv.setOnTouchListener(null);
		vv.setVisibility(View.GONE);
		vv.setTranslationZ(0);
		vv.getVideoSurface().setZOrderMediaOverlay(false);
		if (asil != null) vv.setLayoutParams(asil);
		asil = null;
	}
}
