package me.aap.fermata.addon.web;

import android.content.Context;
import android.webkit.JavascriptInterface;

import java.util.List;

import me.aap.fermata.R;
import me.aap.fermata.media.lib.MediaLib;
import me.aap.fermata.ui.activity.MainActivityDelegate;
import me.aap.fermata.ui.fragment.MediaLibFragment;
import me.aap.fermata.vfs.m3u.HazirListeler;
import me.aap.utils.app.App;
import me.aap.utils.log.Log;
import me.aap.utils.ui.fragment.ActivityFragment;

/**
 * Araç Medya: ana ekrandaki ve Araç sayfasındaki kutuların uygulama bölümlerini açması için
 * JavaScript köprüsü. Sayfada "AracMedya.ac('tv', '')" gibi çağrılır.
 */
class AracKopru {
	private final Context ctx;

	AracKopru(Context ctx) {
		this.ctx = ctx;
	}

	@JavascriptInterface
	public void ac(String hedef, String ek) {
		App.get().run(() -> MainActivityDelegate.getActivityDelegate(ctx).onSuccess(a -> {
			try {
				switch (hedef) {
					case "tv" -> a.showFragment(R.id.tv_fragment);
					case "youtube" -> a.showFragment(R.id.youtube_fragment);
					case "muzik" -> a.showFragment(R.id.folders_fragment);
					case "favoriler" -> a.showFragment(R.id.favorites_fragment);
					case "listeler" -> a.showFragment(R.id.playlists_fragment);
					case "ayarlar" -> a.showFragment(R.id.settings_fragment);
					case "ana" -> a.showFragment(R.id.ana_ekran_fragment);
					case "web" -> {
						ActivityFragment f = a.showFragment(R.id.web_browser_fragment);
						if ((f instanceof WebBrowserFragment w) && (ek != null) && !ek.isEmpty()) w.loadUrl(ek);
					}
					case "arac" -> {
						ActivityFragment f = a.showFragment(R.id.arac_fragment);
						if ((f instanceof AracFragment af) && (ek != null) && !ek.isEmpty()) {
							FermataWebView v = af.getWebView();
							if (v != null) v.loadUrl(AracAddon.START_URL + "#" + ek);
						}
					}
					case "radyo" -> {
						ActivityFragment f = a.showFragment(R.id.folders_fragment);
						if (f instanceof MediaLibFragment mf) {
							a.getLib().getFolders().<MediaLib.Item>getUnsortedChildren().main().onSuccess(
									(List<MediaLib.Item> list) -> {
										for (MediaLib.Item i : list) {
											if (HazirListeler.TURK_RADYOLARI_ADI.equals(i.getName()) &&
													(i instanceof MediaLib.BrowsableItem b)) {
												mf.openItem(b);
												break;
											}
										}
									});
						}
					}
					default -> Log.w("Bilinmeyen hedef: ", hedef);
				}
			} catch (Exception ex) {
				Log.e(ex, "Acilamadi: ", hedef);
			}
		}));
	}
}
