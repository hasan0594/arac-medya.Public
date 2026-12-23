package me.aap.fermata.addon.web;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.GeolocationPermissions;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.webkit.WebViewAssetLoader;

import me.aap.fermata.ui.activity.MainActivityDelegate;
import me.aap.fermata.ui.view.BodyLayout;
import me.aap.fermata.ui.view.VideoView;

/**
 * Araç Medya: video oynarken Fermata'nın düğmeleri yerine kendi oynatıcı ekranımız
 * (oynatici.html) videonun üstüne şeffaf olarak konur. Araba hareket edince görüntüyü
 * kapatıp sadece sesi bırakan "park sineması" da bu sayfada.
 */
final class AracOynatici {
	private static final String ETIKET = "arac_oynatici";
	private static final String ADRES = "https://appassets.androidplatform.net/assets/arac/oynatici.html";

	private AracOynatici() {
	}

	static void kur() {
		BodyLayout.aracModDinleyici = AracOynatici::modDegisti;
	}

	private static void modDegisti(BodyLayout b, BodyLayout.Mode mod) {
		try {
			MainActivityDelegate a = MainActivityDelegate.get(b.getContext());
			boolean bizim = a.getActiveFragment() instanceof AracFragment;
			VideoView vv = b.getVideoView();
			if (vv == null) return;
			if (bizim && (mod != BodyLayout.Mode.FRAME)) goster(vv);
			else gizle(vv);
		} catch (Exception ex) {
			me.aap.utils.log.Log.e(ex, "Oynatici");
		}
	}

	@SuppressLint("SetJavaScriptEnabled")
	private static void goster(VideoView vv) {
		View v = vv.findViewWithTag(ETIKET);
		if (v instanceof WebView w) {
			w.setVisibility(View.VISIBLE);
			w.evaluateJavascript("window.yenile&&yenile()", null);
			return;
		}
		Context ctx = vv.getContext();
		WebView w = new WebView(ctx);
		w.setTag(ETIKET);
		w.setBackgroundColor(Color.TRANSPARENT);
		WebSettings s = w.getSettings();
		s.setJavaScriptEnabled(true);
		s.setDomStorageEnabled(true);
		s.setGeolocationEnabled(true);
		s.setMediaPlaybackRequiresUserGesture(false);
		s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
		WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
				.addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(ctx)).build();
		w.setWebViewClient(new WebViewClient() {
			@Override
			public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
				return loader.shouldInterceptRequest(req.getUrl());
			}

			@Override
			public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
				AracKopru.sayfaBasladi(view, url);
				super.onPageStarted(view, url, favicon);
			}

			@Override
			public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
				// Oynatıcı katmanında yalnızca uygulamanın kendi sayfaları açılır
				return !AracKopru.yerelAdres(req.getUrl().toString());
			}
		});
		w.setWebChromeClient(new WebChromeClient() {
			@Override
			public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
				if (cb != null) cb.invoke(origin, true, false);
			}
		});
		w.addJavascriptInterface(new AracKopru(ctx, w), "AracMedya");
		FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.MATCH_PARENT);
		// 0: video, 1: altyazı, 2: başlık; saat (varsa) en sonda kalmalı
		vv.addView(w, Math.min(3, vv.getChildCount()), lp);
		w.loadUrl(ADRES);
	}

	private static void gizle(VideoView vv) {
		View v = vv.findViewWithTag(ETIKET);
		if (v instanceof WebView w) {
			w.evaluateJavascript("window.kapandi&&kapandi()", null);
			w.setVisibility(View.GONE);
		}
	}
}
