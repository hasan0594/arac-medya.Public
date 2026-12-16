package me.aap.fermata.addon.web;

import android.content.Context;

import androidx.annotation.IdRes;
import androidx.annotation.Keep;
import androidx.annotation.NonNull;

import me.aap.fermata.addon.AddonInfo;
import me.aap.fermata.addon.FermataAddon;
import me.aap.utils.misc.ChangeableCondition;
import me.aap.utils.pref.PreferenceSet;
import me.aap.utils.pref.PreferenceStore;
import me.aap.utils.ui.fragment.ActivityFragment;

/**
 * Araç Medya: "Araç" bölümü. Harita, yakındaki yerler, park yerim, sürüş analizi ve hava
 * durumu, uygulamanın içindeki assets/arac/index.html sayfasında çalışır.
 */
@Keep
@SuppressWarnings("unused")
public class AracAddon extends WebBrowserAddon {
	@NonNull
	private static final AddonInfo info = FermataAddon.findAddonInfo(AracAddon.class.getName());
	public static final String START_URL = "https://appassets.androidplatform.net/assets/arac/index.html";

	@IdRes
	@Override
	public int getAddonId() {
		return me.aap.fermata.R.id.arac_fragment;
	}

	@NonNull
	@Override
	public AddonInfo getInfo() {
		return info;
	}

	@NonNull
	@Override
	public ActivityFragment createFragment() {
		return new AracFragment();
	}

	@Override
	public void contributeSettings(Context ctx, PreferenceStore store, PreferenceSet set,
																 ChangeableCondition visibility) {
		// Ayar yok: sayfa kendi ayarlarını kendi tutar.
	}

	@Override
	String getLastUrl() {
		return START_URL;
	}

	@Override
	void setLastUrl(String url) {
		// Son adres kaydedilmez, bölüm her zaman Araç sayfasıyla açılır.
	}
}
