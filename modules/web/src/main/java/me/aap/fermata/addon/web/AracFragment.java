package me.aap.fermata.addon.web;

import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import me.aap.fermata.addon.AddonManager;
import me.aap.fermata.ui.activity.MainActivityDelegate;

/**
 * Araç Medya: "Araç" bölümünün ekranı.
 */
public class AracFragment extends WebBrowserFragment {

	@Override
	public int getFragmentId() {
		return me.aap.fermata.R.id.arac_fragment;
	}

	@Override
	public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
		WebBrowserAddon addon = getAddon();
		if (addon == null) return;

		Context ctx = view.getContext();
		FermataWebView webView = view.findViewById(R.id.browserWebView);
		ViewGroup fullScreenView = view.findViewById(R.id.browserFullScreenView);
		FermataChromeClient chromeClient = new AracChromeClient(webView, fullScreenView);
		webView.init(addon, new AracWebClient(ctx), chromeClient);
		webView.addJavascriptInterface(new AracKopru(ctx), "AracMedya");
		webView.loadUrl(addon.getLastUrl());
		MainActivityDelegate.getActivityDelegate(ctx).onSuccess(this::registerListeners);
	}

	@Nullable
	@Override
	protected WebBrowserAddon getAddon() {
		return AddonManager.get().getAddon(AracAddon.class);
	}

	@Override
	public me.aap.utils.ui.view.ToolBarView.Mediator getToolBarMediator() {
		// Ana ekran ve Araç sayfasında adres çubuğu gösterilmez
		return me.aap.utils.ui.view.ToolBarView.Mediator.Invisible.instance;
	}

	@Override
	public boolean isVoiceCommandsSupported() {
		return false;
	}
}
