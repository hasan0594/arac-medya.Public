package me.aap.fermata.addon.web;

import androidx.annotation.IdRes;
import androidx.annotation.Keep;
import androidx.annotation.NonNull;

import me.aap.fermata.addon.AddonInfo;
import me.aap.fermata.addon.FermataAddon;
import me.aap.utils.ui.fragment.ActivityFragment;

/**
 * Araç Medya: büyük kutulu ana ekran (assets/arac/ana.html).
 */
@Keep
@SuppressWarnings("unused")
public class AnaEkranAddon extends AracAddon {
	@NonNull
	private static final AddonInfo info = FermataAddon.findAddonInfo(AnaEkranAddon.class.getName());
	public static final String ANA_URL = "https://appassets.androidplatform.net/assets/arac/ana.html";

	@IdRes
	@Override
	public int getAddonId() {
		return me.aap.fermata.R.id.ana_ekran_fragment;
	}

	@NonNull
	@Override
	public AddonInfo getInfo() {
		return info;
	}

	@NonNull
	@Override
	public ActivityFragment createFragment() {
		return new AnaEkranFragment();
	}

	@Override
	String getLastUrl() {
		return ANA_URL;
	}
}
