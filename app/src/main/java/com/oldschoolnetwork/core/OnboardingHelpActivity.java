package com.oldschoolnetwork.core;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

public final class OnboardingHelpActivity extends Activity {
    private static final String WIKI = "https://oldschoolnetwork.online/downloads/docs/categories/account/";
    private WebView page;
    private String offline;
    private boolean online;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.bg_core_main);
        TextView title = new TextView(this);
        title.setText("ON Account Help");
        title.setTextColor(0xff33b5e5);
        title.setTextSize(22);
        int padding = Math.round(14 * getResources().getDisplayMetrics().density);
        title.setPadding(padding,padding,padding,padding);
        root.addView(title);

        LinearLayout nav = new LinearLayout(this);
        addButton(nav,"Back",this::finish);
        addButton(nav,"Offline help",this::showOffline);
        addButton(nav,"Online wiki",this::showWiki);
        root.addView(nav);
        page = new WebView(this);
        page.setBackgroundColor(Color.WHITE);
        page.getSettings().setAllowFileAccess(false);
        page.getSettings().setAllowContentAccess(false);
        page.getSettings().setJavaScriptEnabled(false);
        page.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view,String url) {
                Uri target = Uri.parse(url);
                return !online || !"https".equals(target.getScheme())
                        || !("oldschoolnetwork.online".equals(target.getHost()) || "www.oldschoolnetwork.online".equals(target.getHost()))
                        || target.getPath()==null || !target.getPath().startsWith("/downloads/docs/");
            }

            @Override public void onReceivedError(WebView view,int code,String description,String failingUrl) {
                if (online) {
                    showOffline();
                    android.widget.Toast.makeText(OnboardingHelpActivity.this,
                            "Online wiki unavailable. Offline help is open.",android.widget.Toast.LENGTH_LONG).show();
                }
            }
        });
        root.addView(page,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1f));
        setContentView(root);
        try (InputStream in = getAssets().open("onboarding-help.html");
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[1024];
            for (int count; (count=in.read(buffer))!=-1;) bytes.write(buffer,0,count);
            offline=bytes.toString("UTF-8");
        } catch (Exception missingHelp) {
            offline="<p>Check your email or use the online account wiki when a connection is available.</p>";
        }
        showOffline();
    }

    private void addButton(LinearLayout bar,String text,Runnable action) {
        Button button=new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setOnClickListener(view->action.run());
        bar.addView(button,new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f));
    }

    private void showOffline() {
        online=false;
        page.stopLoading();
        page.getSettings().setJavaScriptEnabled(false);
        page.getSettings().setBlockNetworkLoads(true);
        page.loadDataWithBaseURL("https://on-account-help.invalid/",offline,"text/html","UTF-8",null);
    }

    private void showWiki() {
        online=true;
        page.getSettings().setJavaScriptEnabled(true);
        page.getSettings().setBlockNetworkLoads(false);
        page.loadUrl(WIKI);
    }

    @Override public void onBackPressed() {
        if (online) showOffline();
        else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        page.stopLoading();
        ((ViewGroup) page.getParent()).removeView(page);
        page.destroy();
        super.onDestroy();
    }
}
