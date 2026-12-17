package me.aap.fermata.addon.web;

import androidx.annotation.Nullable;

import me.aap.fermata.addon.AddonManager;

/**
 * Araç Medya: ana ekran.
 */
public class AnaEkranFragment extends AracFragment {

	@Override
	public int getFragmentId() {
		return me.aap.fermata.R.id.ana_ekran_fragment;
	}

	/** Ana Ekran'da yüzen düğme gizlenir; başka bölüme geçince yeniden görünür. */
	private static final me.aap.utils.ui.view.FloatingButton.Mediator GIZLI =
			new me.aap.utils.ui.view.FloatingButton.Mediator() {
				@Override
				public void enable(me.aap.utils.ui.view.FloatingButton fb,
													 me.aap.utils.ui.fragment.ActivityFragment f) {
					// Başka yerler düğmeyi "görünür" yapabildiği için saydam ve dokunulmaz yapılır
					fb.setOnClickListener(null);
					fb.setOnLongClickListener(null);
					fb.setClickable(false);
					fb.setLongClickable(false);
					fb.setFocusable(false);
					fb.setAlpha(0f);
				}

				@Override
				public void disable(me.aap.utils.ui.view.FloatingButton fb) {
					fb.setOnClickListener(null);
					fb.setOnLongClickListener(null);
					fb.setClickable(true);
					fb.setLongClickable(true);
					fb.setFocusable(true);
					fb.setAlpha(0.92f);
				}
			};

	@Override
	public me.aap.utils.ui.view.FloatingButton.Mediator getFloatingButtonMediator() {
		return GIZLI;
	}

	@Nullable
	@Override
	protected WebBrowserAddon getAddon() {
		return AddonManager.get().getAddon(AnaEkranAddon.class);
	}
}
