package me.aap.fermata.addon.web;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.webkit.WebViewAssetLoader;

import me.aap.utils.log.Log;

/**
 * Araç Medya: Araç sayfasını uygulama içinden (güvenli https adresiyle) yükler ve
 * yol tarifi bağlantılarını Google Haritalar / Waze uygulamasında açar.
 */
class AracWebClient extends FermataWebClient {
	private final WebViewAssetLoader loader;

	AracWebClient(Context ctx) {
		loader = new WebViewAssetLoader.Builder()
				.addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(ctx))
				.build();
	}

	@Nullable
	@Override
	public WebResourceResponse shouldInterceptRequest(@NonNull WebView view,
																										@NonNull WebResourceRequest request) {
		return loader.shouldInterceptRequest(request.getUrl());
	}

	@Override
	public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
		AracKopru.sayfaBasladi(view, url);
		super.onPageStarted(view, url, favicon);
	}

	@Override
	public boolean shouldOverrideUrlLoading(@NonNull WebView view,
																					@NonNull WebResourceRequest request) {
		Uri uri = request.getUrl();
		String scheme = uri.getScheme();
		String host = uri.getHost();
		boolean external = (scheme != null) && !scheme.equals("http") && !scheme.equals("https");
		if (!external && (host != null)) {
			external = host.endsWith("waze.com") || host.equals("maps.google.com") ||
					(host.endsWith("google.com") && uri.getPath() != null && uri.getPath().startsWith("/maps"));
		}
		if (!external && request.isForMainFrame() && !AracKopru.yerelAdres(uri.toString())) external = true;
		if (!external) return super.shouldOverrideUrlLoading(view, request);

		try {
			Intent i = new Intent(Intent.ACTION_VIEW, uri);
			i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
			view.getContext().startActivity(i);
		} catch (ActivityNotFoundException ex) {
			Log.e(ex, "Acilamadi: ", uri);
		}
		return true;
	}
}
