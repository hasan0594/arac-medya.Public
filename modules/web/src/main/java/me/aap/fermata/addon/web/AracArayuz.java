package me.aap.fermata.addon.web;

import android.view.View;

import me.aap.fermata.ui.activity.MainActivityDelegate;
import me.aap.fermata.ui.fragment.FloatingButtonMediator;
import me.aap.fermata.ui.fragment.NavBarMediator;
import me.aap.utils.ui.activity.ActivityDelegate;
import me.aap.utils.ui.fragment.ActivityFragment;
import me.aap.utils.ui.view.FloatingButton;
import me.aap.utils.ui.view.NavBarView;

/**
 * Araç Medya: Fermata'nın görünümünü kendi ekranlarımızda gizleyen parçalar.
 */
final class AracArayuz {

	private AracArayuz() {
	}

	/**
	 * Alt çubuk gizlenir. tam=true ise Fermata'nın alt çalma çubuğu da gizlenir
	 * (bizim sayfalarımız çalan yayını kendisi gösterir).
	 */
	static final class Nav extends NavBarMediator {
		private final boolean tam;

		Nav(boolean tam) {
			this.tam = tam;
		}

		@Override
		public void enable(NavBarView nb, ActivityFragment f) {
			nb.removeAllViews();
			MainActivityDelegate.get(nb.getContext()).setAracArayuz(true, tam);
		}

		@Override
		public void disable(NavBarView nb) {
			nb.removeAllViews();
			MainActivityDelegate.get(nb.getContext()).setAracArayuz(false, false);
		}
	}

	/** Ana ekran, TV, Radyo, Ayarlar: alt çubuk ve çalma çubuğu gizli. */
	static final Nav NAV_TAM = new Nav(true);
	/** YouTube ve tarayıcı: sadece alt çubuk gizli. */
	static final Nav NAV = new Nav(false);

	/**
	 * Yüzen düğme: bizim sayfalarımızda görünmez (sol şerit var); video oynarken
	 * geri tuşu olarak görünür.
	 */
	static final FloatingButtonMediator BUTON = new FloatingButtonMediator() {
		@Override
		public void enable(FloatingButton fb, ActivityFragment f) {
			super.enable(fb, f);
			uygula(fb);
		}

		@Override
		public void onActivityEvent(FloatingButton fb, ActivityDelegate a, long e) {
			super.onActivityEvent(fb, a, e);
			uygula(fb);
		}

		@Override
		public void onClick(View v) {
			MainActivityDelegate a = MainActivityDelegate.get(v.getContext());
			if (a.isVideoMode()) a.onBackPressed();
		}

		@Override
		public boolean onLongClick(View v) {
			MainActivityDelegate.get(v.getContext()).startVoiceAssistant();
			return true;
		}

		@Override
		public void disable(FloatingButton fb) {
			super.disable(fb);
			goster(fb, true);
		}

		private void uygula(FloatingButton fb) {
			// Video ekranında kendi oynatıcı düğmelerimiz var; yüzen düğme hiç görünmez
			goster(fb, false);
		}

		private void goster(FloatingButton fb, boolean g) {
			fb.setAlpha(g ? 0.92f : 0f);
			fb.setClickable(g);
			fb.setLongClickable(g);
			fb.setFocusable(g);
			if (g) fb.setImageResource(getBackIcon());
		}
	};
}
