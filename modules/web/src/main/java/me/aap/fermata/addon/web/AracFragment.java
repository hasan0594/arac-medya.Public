package me.aap.fermata.addon.web;

import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebSettings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import me.aap.fermata.addon.AddonManager;
import me.aap.fermata.ui.activity.MainActivityDelegate;
import me.aap.fermata.ui.view.BodyLayout;

/**
 * Araç Medya: kendi tasarımımızın gösterildiği ekran (Araç sayfası; Ana Ekran bunu genişletir).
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
		// Kanal ve radyo logoları çoğu zaman http adreslerinde
		webView.getSettings().setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
		webView.addJavascriptInterface(new AracKopru(ctx, webView), "AracMedya");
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
		// Kendi ekranlarımızda adres çubuğu gösterilmez
		return me.aap.utils.ui.view.ToolBarView.Mediator.Invisible.instance;
	}

	@Override
	public me.aap.fermata.ui.fragment.NavBarMediator getNavBarMediator() {
		return AracArayuz.NAV_TAM;
	}

	@Override
	public me.aap.utils.ui.view.FloatingButton.Mediator getFloatingButtonMediator() {
		return AracArayuz.BUTON;
	}

	/** TV kanalları bu ekranın üstünde tam ekran oynar. */
	@Override
	public boolean isVideoModeSupported() {
		return true;
	}

	@Override
	public boolean onBackPressed() {
		MainActivityDelegate a = getActivityDelegate();
		BodyLayout b = a.getBody();
		if (!b.isFrameMode()) {
			// Videodan çıkınca yayın durur, kanal listesine dönülür
			a.getMediaSessionCallback().onStop();
			b.setMode(BodyLayout.Mode.FRAME);
			FermataWebView v = getWebView();
			if (v != null) v.evaluateJavascript("window.videoKapandi&&videoKapandi()", null);
			return true;
		}
		return super.onBackPressed();
	}

	@Override
	public boolean isVoiceCommandsSupported() {
		return false;
	}
}
