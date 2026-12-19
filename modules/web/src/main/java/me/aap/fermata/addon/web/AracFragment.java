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
		AracOynatici.kur();
		FermataWebView webView = view.findViewById(R.id.browserWebView);
		ViewGroup fullScreenView = view.findViewById(R.id.browserFullScreenView);
		FermataChromeClient chromeClient = new AracChromeClient(webView, fullScreenView);
		webView.init(addon, new AracWebClient(ctx), chromeClient);
		// Kanal ve radyo logoları çoğu zaman http adreslerinde
		webView.getSettings().setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
		webView.addJavascriptInterface(new AracKopru(ctx, webView), "AracMedya");
		String bek = (getFragmentId() == me.aap.fermata.R.id.arac_fragment) ? me.aap.fermata.auto.AracSesli.bekleyen : null;
		if (bek != null) me.aap.fermata.auto.AracSesli.bekleyen = null;
		webView.loadUrl((bek != null) ? komutAdresi(bek) : addon.getLastUrl());
		if (getFragmentId() == me.aap.fermata.R.id.arac_fragment) {
			// Sesli komutla navigasyon: "#ev", "#git:abant", "#yakin:Benzinlik"
			me.aap.fermata.auto.AracSesli.haritaKomutu = k -> {
				FermataWebView v = getWebView();
				if (v != null) v.loadUrl(komutAdresi(k));
			};
		}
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

	/**
	 * Radyo gibi uzantısız M3U yayınları Fermata'da "video" sayılır; bizim ekranlarımızda bunlar
	 * ses olarak çalar. Sadece TV kanalları ve gerçek video dosyaları tam ekran açılır.
	 */
	static boolean videoMu(me.aap.fermata.media.lib.MediaLib.PlayableItem i) {
		if ((i == null) || !i.isVideo()) return false;
		return !(i.getId().startsWith(me.aap.fermata.media.lib.M3uTrackItem.SCHEME + ":") && i.isStream());
	}

	/** TV kanalları bu ekranın üstünde tam ekran oynar; radyo çalarken ekran değişmez. */
	@Override
	public boolean isVideoModeSupported() {
		try {
			var a = getActivityDelegate();
			var i = a.getMediaServiceBinder().getCurrentItem();
			if ((i == null) || videoMu(i)) return true;
			// TV'den radyoya geçildiyse tam ekran videodan çık
			if (!a.getBody().isFrameMode()) a.getBody().setMode(BodyLayout.Mode.FRAME);
			return false;
		} catch (Exception ex) {
			return true;
		}
	}

	@Override
	public boolean onBackPressed() {
		MainActivityDelegate a = getActivityDelegate();
		BodyLayout b = a.getBody();
		if (!b.isFrameMode()) {
			// Videodan çıkınca kanal listesine dönülür. Ayar açıksa video arka planda sürer
			// (ana ekrandaki SON kartında canlı önizleme), kapalıysa yayın durur.
			if (!videoArkaPlan(getContext())) a.getMediaSessionCallback().onStop();
			b.setMode(BodyLayout.Mode.FRAME);
			FermataWebView v = getWebView();
			if (v != null) v.evaluateJavascript("window.videoKapandi&&videoKapandi()", null);
			return true;
		}
		return super.onBackPressed();
	}

	/** "sayfa:youtube.html?q=..." başka sayfayı, diğerleri haritayı (#komut) açar. */
	private static String komutAdresi(String k) {
		if (k.startsWith("sayfa:")) {
			String u = AracAddon.START_URL;
			return u.substring(0, u.lastIndexOf('/') + 1) + k.substring(6);
		}
		return AracAddon.START_URL + "#" + komutHash(k);
	}

	/** Aynı komut art arda verilince de sayfa haberdar olsun diye sonuna zaman eklenir. */
	private static String komutHash(String k) {
		return android.net.Uri.encode(k, ":") + "~" + System.currentTimeMillis();
	}

	public static boolean videoArkaPlan(android.content.Context c) {
		return (c != null) && c.getSharedPreferences("arac_ayar", android.content.Context.MODE_PRIVATE)
				.getBoolean("video_arka", true);
	}

	@Override
	public boolean isVoiceCommandsSupported() {
		return false;
	}
}
