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

	@Nullable
	@Override
	protected WebBrowserAddon getAddon() {
		return AddonManager.get().getAddon(AnaEkranAddon.class);
	}
}
