package me.aap.fermata.addon.web;

import androidx.annotation.Nullable;

import me.aap.fermata.addon.AddonManager;

/**
 * Araç Medya: ana ekran. Ana ekran, TV, Radyo, Ayarlar ve Araç sayfaları aynı
 * ekranda, kendi tasarımımızla açılır.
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
