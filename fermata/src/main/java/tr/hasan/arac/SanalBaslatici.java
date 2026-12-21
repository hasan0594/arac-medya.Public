package tr.hasan.arac;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Araç Medya: bölünmüş ekrandaki gizli (sanal) ekranın başlatıcısı. Samsung'un ana ekranı sanal
 * ekranda kendini göstermediği için orada bu uygulama listesi açılır; dokunulan uygulama aynı ekranda açılır.
 */
public class SanalBaslatici extends Activity {
	private final List<ResolveInfo> liste = new ArrayList<>();

	@Override
	protected void onCreate(Bundle b) {
		super.onCreate(b);
		PackageManager pm = getPackageManager();
		Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
		for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
			if (!getPackageName().equals(r.activityInfo.packageName)) liste.add(r);
		}
		Collections.sort(liste, (x, y) -> String.valueOf(x.loadLabel(pm)).compareToIgnoreCase(String.valueOf(y.loadLabel(pm))));

		LinearLayout kok = new LinearLayout(this);
		kok.setOrientation(LinearLayout.VERTICAL);
		kok.setBackgroundColor(0xFF0B1020);
		TextView baslik = new TextView(this);
		baslik.setText("Telefon uygulamaları");
		baslik.setTextColor(Color.WHITE);
		baslik.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
		int p = dp(14);
		baslik.setPadding(p, p, p, dp(6));
		kok.addView(baslik);

		GridView g = new GridView(this);
		g.setNumColumns(GridView.AUTO_FIT);
		g.setColumnWidth(dp(92));
		g.setVerticalSpacing(dp(10));
		g.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
		g.setPadding(dp(8), 0, dp(8), dp(8));
		g.setAdapter(new BaseAdapter() {
			public int getCount() { return liste.size(); }
			public Object getItem(int n) { return liste.get(n); }
			public long getItemId(int n) { return n; }

			public View getView(int n, View v, ViewGroup ust) {
				LinearLayout h;
				if (v instanceof LinearLayout l) h = l;
				else {
					h = new LinearLayout(SanalBaslatici.this);
					h.setOrientation(LinearLayout.VERTICAL);
					h.setGravity(Gravity.CENTER_HORIZONTAL);
					h.setPadding(dp(4), dp(8), dp(4), dp(8));
					GradientDrawable z = new GradientDrawable();
					z.setCornerRadius(dp(16));
					z.setColor(0xFF161D33);
					h.setBackground(z);
					ImageView im = new ImageView(SanalBaslatici.this);
					h.addView(im, new LinearLayout.LayoutParams(dp(48), dp(48)));
					TextView t = new TextView(SanalBaslatici.this);
					t.setTextColor(0xFFE6EAF5);
					t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
					t.setGravity(Gravity.CENTER);
					t.setMaxLines(2);
					t.setEllipsize(TextUtils.TruncateAt.END);
					t.setPadding(0, dp(6), 0, 0);
					h.addView(t);
				}
				ResolveInfo r = liste.get(n);
				Drawable ik = r.loadIcon(getPackageManager());
				((ImageView) h.getChildAt(0)).setImageDrawable(ik);
				((TextView) h.getChildAt(1)).setText(r.loadLabel(getPackageManager()));
				return h;
			}
		});
		g.setOnItemClickListener((a, v, n, id) -> {
			ResolveInfo r = liste.get(n);
			ac(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
					.setClassName(r.activityInfo.packageName, r.activityInfo.name), r.activityInfo.packageName);
		});
		kok.addView(g, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
		setContentView(kok);
		istenen(getIntent());
	}

	@Override
	protected void onNewIntent(Intent i) {
		super.onNewIntent(i);
		istenen(i);
	}

	/** Araç Medya'dan istenen uygulamayı (ör. son kullanılan) bu ekranda aç. */
	private void istenen(Intent i) {
		String p = (i == null) ? null : i.getStringExtra("paket");
		if (p == null) return;
		i.removeExtra("paket");
		Intent ac = getPackageManager().getLaunchIntentForPackage(p);
		if (ac != null) getWindow().getDecorView().postDelayed(() -> ac(ac, p), 300);
	}

	private void ac(Intent ac, String paket) {
		getSharedPreferences("arac_bolunmus", Context.MODE_PRIVATE).edit().putString("sonUyg", paket).apply();
		ac.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
		// Tür 3: güvenilmeyen ekranda uygulamayı ancak kabuk açabilir (yoksa telefonda açılır)
		if (me.aap.fermata.auto.SanalEkran.guvensizTur(this) && me.aap.fermata.auto.SanalEkran.dogrudanAc(this, paket)) return;
		try {
			// Aynı (sanal) ekranda aç
			android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
			if ((android.os.Build.VERSION.SDK_INT >= 30) && (getDisplay() != null)) o.setLaunchDisplayId(getDisplay().getDisplayId());
			// Samsung sanal ekranda uygulamayı küçük açılır pencere (freeform) yapıyordu: tam ekran iste
			try {
				android.app.ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class).invoke(o, 1);
			} catch (Throwable ignore) {
			}
			startActivity(ac, o.toBundle());
		} catch (Exception e) {
			startActivity(ac);
		}
	}

	private int dp(int d) {
		return Math.round(d * getResources().getDisplayMetrics().density);
	}
}
