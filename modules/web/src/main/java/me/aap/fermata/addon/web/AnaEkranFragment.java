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
					fb.setVisibility(android.view.View.GONE);
				}

				@Override
				public void disable(me.aap.utils.ui.view.FloatingButton fb) {
					fb.setOnClickListener(null);
					fb.setOnLongClickListener(null);
					fb.setVisibility(android.view.View.VISIBLE);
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
