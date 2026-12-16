package me.aap.fermata.media.service;

import android.content.Context;
import android.content.SharedPreferences;
import android.support.v4.media.session.PlaybackStateCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import me.aap.fermata.media.lib.MediaLib.PlayableItem;
import me.aap.utils.log.Log;

/**
 * Araç Medya: en sık açılan radyo, kanal ve parçaları sayar (ana ekrandaki "Sık açılanlar").
 */
public final class SikAcilanlar implements MediaSessionCallback.Listener {
	private static final String DOSYA = "sik_acilanlar";
	private static final String ANAHTAR = "liste";
	private static final int EN_FAZLA = 60;
	private static SikAcilanlar ornek; // güçlü referans: dinleyici zayıf tutulur
	private final SharedPreferences prefs;
	private String sonId;

	private SikAcilanlar(Context ctx) {
		prefs = ctx.getSharedPreferences(DOSYA, Context.MODE_PRIVATE);
	}

	public static synchronized void bagla(Context ctx, MediaSessionCallback cb) {
		if (ornek == null) ornek = new SikAcilanlar(ctx.getApplicationContext());
		cb.addBroadcastListener(ornek);
	}

	@Override
	public void onPlaybackStateChanged(MediaSessionCallback cb, PlaybackStateCompat state) {
		if (state.getState() != PlaybackStateCompat.STATE_PLAYING) return;
		PlayableItem i = cb.getCurrentItem();
		if (i == null) return;
		String id = i.getId();
		if (id.equals(sonId)) return;
		sonId = id;
		i.getMediaDescription().onSuccess(md -> {
			CharSequence t = md.getTitle();
			say(id, (t != null) ? t.toString() : i.getName());
		});
	}

	private synchronized void say(String id, String ad) {
		try {
			JSONObject o = new JSONObject(prefs.getString(ANAHTAR, "{}"));
			JSONObject k = o.optJSONObject(id);
			if (k == null) k = new JSONObject();
			k.put("ad", ad);
			k.put("sayi", k.optInt("sayi") + 1);
			k.put("son", System.currentTimeMillis());
			o.put(id, k);
			if (o.length() > EN_FAZLA) {
				// En az açılanı sil
				String sil = null;
				int en = Integer.MAX_VALUE;
				for (Iterator<String> it = o.keys(); it.hasNext(); ) {
					String key = it.next();
					int s = o.getJSONObject(key).optInt("sayi");
					if (s < en) {
						en = s;
						sil = key;
					}
				}
				if (sil != null) o.remove(sil);
			}
			prefs.edit().putString(ANAHTAR, o.toString()).apply();
		} catch (Exception ex) {
			Log.e(ex, "Sik acilanlar kaydedilemedi");
		}
	}

	/**
	 * En çok açılan n öğe: [{"id":…, "ad":…}] biçiminde JSON.
	 */
	public static String enCok(Context ctx, int n) {
		JSONArray out = new JSONArray();
		try {
			SharedPreferences p = ctx.getSharedPreferences(DOSYA, Context.MODE_PRIVATE);
			JSONObject o = new JSONObject(p.getString(ANAHTAR, "{}"));
			List<String[]> l = new ArrayList<>();
			for (Iterator<String> it = o.keys(); it.hasNext(); ) {
				String key = it.next();
				JSONObject k = o.getJSONObject(key);
				l.add(new String[]{key, k.optString("ad"), String.valueOf(k.optInt("sayi")),
						String.valueOf(k.optLong("son"))});
			}
			l.sort((a, b) -> {
				int c = Integer.compare(Integer.parseInt(b[2]), Integer.parseInt(a[2]));
				return (c != 0) ? c : Long.compare(Long.parseLong(b[3]), Long.parseLong(a[3]));
			});
			for (int i = 0; (i < l.size()) && (i < n); i++) {
				out.put(new JSONObject().put("id", l.get(i)[0]).put("ad", l.get(i)[1]));
			}
		} catch (Exception ex) {
			Log.e(ex, "Sik acilanlar okunamadi");
		}
		return out.toString();
	}
}
