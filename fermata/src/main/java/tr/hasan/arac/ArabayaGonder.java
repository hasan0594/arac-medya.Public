package tr.hasan.arac;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.function.Consumer;

import me.aap.fermata.auto.YtKaynak;
import me.aap.utils.log.Log;

/**
 * Araç Medya: "Arabaya gönder". Telefonda YouTube'da bir videoyu Paylaş › Araç Medya ile gönderince
 * video arabada (Araç Medya açıksa) çalmaya başlar. Ekranda bir şey göstermez, hemen kapanır.
 */
public class ArabayaGonder extends Activity {

	@Override
	protected void onCreate(Bundle b) {
		super.onCreate(b);
		Intent i = getIntent();
		String metin = null;
		if (i != null) {
			metin = i.getStringExtra(Intent.EXTRA_TEXT);
			if ((metin == null) && (i.getData() != null)) metin = i.getData().toString();
		}
		String id = YtKaynak.metindenId(metin);
		if (id == null) {
			Toast.makeText(this, "Bu paylaşımda YouTube videosu bulunamadı", Toast.LENGTH_LONG).show();
			finish();
			return;
		}
		Consumer<JSONObject> oyn = YtKaynak.oynatici;
		if (oyn == null) {
			Toast.makeText(this, "Araç Medya arabada açık değil. Önce arabada Araç Medya'yı açın.", Toast.LENGTH_LONG).show();
			finish();
			return;
		}
		Toast.makeText(this, "Arabaya gönderiliyor…", Toast.LENGTH_SHORT).show();
		android.content.Context app = getApplicationContext();
		new Thread(() -> {
			JSONObject v;
			try {
				v = YtKaynak.bilgi(id);
			} catch (Throwable err) {
				Log.e(err, "Paylasilan video bilgisi alinamadi");
				try {
					v = new JSONObject().put("id", id).put("ad", "YouTube videosu");
				} catch (Exception e) {
					return;
				}
			}
			android.util.Log.w("AracTani", "arabaya gonder: " + v.optString("ad"));
			JSONObject son = v;
			new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
				Consumer<JSONObject> o = YtKaynak.oynatici;
				if (o != null) {
					o.accept(son);
					Toast.makeText(app, "Arabada oynatılıyor: " + son.optString("ad"), Toast.LENGTH_SHORT).show();
				}
			});
		}, "ArabayaGonder").start();
		finish();
	}
}
