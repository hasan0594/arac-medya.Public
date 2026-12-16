package me.aap.fermata.addon.web;

import static android.content.pm.PackageManager.PERMISSION_GRANTED;

import android.Manifest;
import android.content.Context;
import android.view.ViewGroup;
import android.webkit.GeolocationPermissions;

import androidx.core.content.ContextCompat;

/**
 * Araç Medya: Uygulamanın konum izni zaten varsa, Araç sayfasına konumu hemen verir.
 * (Araba ekranında izin penceresi açılamadığı için eski yol "izin verilmedi" diyordu.)
 */
class AracChromeClient extends FermataChromeClient {

	AracChromeClient(FermataWebView web, ViewGroup fullScreenView) {
		super(web, fullScreenView);
	}

	@Override
	public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
		if (cb != null) {
			Context ctx = getWebView().getContext();
			boolean ok = (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PERMISSION_GRANTED) ||
					(ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PERMISSION_GRANTED);
			if (ok) {
				cb.invoke(origin, true, true);
				return;
			}
		}
		super.onGeolocationPermissionsShowPrompt(origin, cb);
	}
}
