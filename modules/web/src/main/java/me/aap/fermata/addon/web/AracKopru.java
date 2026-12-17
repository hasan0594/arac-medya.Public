package me.aap.fermata.addon.web;

import android.content.Context;
import android.webkit.JavascriptInterface;

import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.json.JSONObject;

import me.aap.fermata.R;
import me.aap.fermata.media.lib.MediaLib;
import me.aap.fermata.media.service.FermataServiceUiBinder;
import me.aap.fermata.media.service.MediaSessionCallback;
import me.aap.fermata.media.service.SikAcilanlar;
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

	/**
	 * Şu an çalan: {"var":true,"ad":"…","alt":"…","caliyor":true}
	 */
	@JavascriptInterface
	public String calan() {
		FutureTask<String> t = new FutureTask<>(() -> {
			JSONObject o = new JSONObject();
			MainActivityDelegate a = MainActivityDelegate.getActivityDelegate(ctx).peek();
			if (a == null) return o.put("var", false).toString();
			FermataServiceUiBinder b = a.getMediaServiceBinder();
			MediaLib.PlayableItem i = b.getCurrentItem();
			if (i == null) return o.put("var", false).toString();
			android.support.v4.media.MediaDescriptionCompat md = i.getMediaDescription().peek();
			String ad = ((md != null) && (md.getTitle() != null)) ? md.getTitle().toString() : i.getName();
			String alt = ((md != null) && (md.getSubtitle() != null)) ? md.getSubtitle().toString() : "";
			return o.put("var", true).put("ad", ad).put("alt", alt).put("caliyor", b.isPlaying()).toString();
		});
		App.get().run(t);
		try {
			return t.get(500, TimeUnit.MILLISECONDS);
		} catch (Exception ex) {
			return "{\"var\":false}";
		}
	}

	/**
	 * Oynatma kontrolü: "oynat", "duraklat", "sonraki", "onceki".
	 */
	@JavascriptInterface
	public void kontrol(String k) {
		App.get().run(() -> MainActivityDelegate.getActivityDelegate(ctx).onSuccess(a -> {
			MediaSessionCallback cb = a.getMediaSessionCallback();
			switch (k) {
				case "oynat" -> cb.onPlay();
				case "duraklat" -> cb.onPause();
				case "sonraki" -> cb.onSkipToNext();
				case "onceki" -> cb.onSkipToPrevious();
				default -> Log.w("Bilinmeyen kontrol: ", k);
			}
		}));
	}

	/**
	 * Kurulu sürüm, ör. "1.8.3".
	 */
	@JavascriptInterface
	public String surum() {
		return me.aap.fermata.BuildConfig.VERSION_NAME;
	}

	/**
	 * İndirilip kurulmayı bekleyen yeni sürüm (yoksa ""). Gerekirse arka planda kontrol eder.
	 */
	@JavascriptInterface
	public String guncelleme() {
		me.aap.fermata.auto.OtoGuncelleme.kontrolEt(ctx, false);
		return me.aap.fermata.auto.OtoGuncelleme.bekleyenSurum(ctx);
	}

	/**
	 * Güncelleme durumu: "guncel", "denetleniyor", "indiriliyor", "hata" ya da "".
	 */
	@JavascriptInterface
	public String guncellemeDurumu() {
		return me.aap.fermata.auto.OtoGuncelleme.durum();
	}

	/**
	 * "Güncellemeleri denetle": hemen GitHub'a bakar.
	 */
	@JavascriptInterface
	public void denetle() {
		me.aap.fermata.auto.OtoGuncelleme.simdiDenetle(ctx);
	}

	/**
	 * Bekleyen güncellemeyi şimdi kurar (kullanıcı "Kur"a bastığında).
	 */
	@JavascriptInterface
	public void guncelle() {
		me.aap.fermata.auto.OtoGuncelleme.simdiKur(ctx);
	}

	/**
	 * En sık açılan n öğe (JSON dizi).
	 */
	@JavascriptInterface
	public String sik(int n) {
		return SikAcilanlar.enCok(ctx, n);
	}

	/**
	 * Kimliği verilen radyo/kanal/parçayı çalar.
	 */
	@JavascriptInterface
	public void oyna(String id) {
		App.get().run(() -> MainActivityDelegate.getActivityDelegate(ctx).onSuccess(a ->
				a.getLib().getItem(id).main().onSuccess(i -> {
					if (i instanceof MediaLib.PlayableItem p) a.getMediaServiceBinder().playItem(p);
				})));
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
					case "ses" -> a.startVoiceAssistant();
					case "uygulama" -> me.aap.fermata.auto.TelefonUygulamasi.ac(ctx, ek);
					case "web" -> {
						// Yayın siteleri masaüstü sürümüyle açılır
						if ((ek != null) && (ek.contains("netflix.") || ek.contains("disneyplus.") ||
								ek.contains("primevideo."))) {
							WebBrowserAddon wa = me.aap.fermata.addon.AddonManager.get().getAddon(WebBrowserAddon.class);
							if ((wa != null) && !wa.isDesktopVersion()) wa.setDesktopVersion(true);
						}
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
