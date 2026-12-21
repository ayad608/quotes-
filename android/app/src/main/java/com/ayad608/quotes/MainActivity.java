package com.ayad608.quotes;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * Full-screen WebView shell for the quotes app (https://ayad608.github.io/quotes-/).
 * The web app itself is not bundled or modified: the shell only supplies a home screen icon,
 * a full-screen window, a file picker for the JSON restore, and a way for the page to save
 * the files it generates (PDF, Word, JSON backup) into the phone's Downloads folder.
 */
public class MainActivity extends Activity {

    private static final String START_URL = "https://ayad608.github.io/quotes-/";
    private static final String FOLDER = "عروض الأسعار";
    private static final int REQ_FILE = 1001;
    private static final int REQ_WRITE = 1002;

    private WebView web;
    private ProgressBar spinner;
    private LinearLayout errorBox;
    private ValueCallback<Uri[]> filePathCallback;
    private String pendingName, pendingMime, pendingB64;

    /** Runs inside the page: routes the app's generated files to the Android saver. */
    private static final String PAGE_PATCH =
        "(function(){"
      + "if(window.__qapk)return;window.__qapk=1;"
      + "function b64(b,cb){var fr=new FileReader();fr.onload=function(){var s=String(fr.result);"
      + "var i=s.indexOf(',');cb(s.slice(i+1));};fr.readAsDataURL(b);}"
      + "var orig=HTMLAnchorElement.prototype.click;"
      + "HTMLAnchorElement.prototype.click=function(){"
      + "try{var href=this.href||'',name=this.download||'';"
      + "if(name&&(href.indexOf('blob:')===0||href.indexOf('data:')===0)){"
      + "fetch(href).then(function(r){return r.blob();}).then(function(b){"
      + "b64(b,function(d){try{AndroidSaver.saveFile(name,b.type||'application/octet-stream',d);}"
      + "catch(e){AndroidSaver.toast('تعذر حفظ الملف');}});"
      + "}).catch(function(){AndroidSaver.toast('تعذر حفظ الملف');});return;}}catch(e){}"
      + "return orig.apply(this,arguments);};"
      + "try{if(!navigator.share){Object.defineProperty(navigator,'share',{configurable:true,value:function(d){"
      + "d=d||{};if(d.files)return Promise.reject(new Error('files'));"
      + "AndroidSaver.shareText(d.title||'',d.text||'');return Promise.resolve();}});"
      + "Object.defineProperty(navigator,'canShare',{configurable:true,value:function(){return false;}});}}catch(e){}"
      + "})();";

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        int bg = night ? 0xFF0D1A21 : 0xFFEEF3F6;

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(bg);

        web = new WebView(this);
        web.setBackgroundColor(bg);
        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        spinner = new ProgressBar(this);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        root.addView(spinner, sp);

        errorBox = new LinearLayout(this);
        errorBox.setOrientation(LinearLayout.VERTICAL);
        errorBox.setGravity(Gravity.CENTER);
        errorBox.setPadding(48, 48, 48, 48);
        errorBox.setVisibility(View.GONE);
        TextView msg = new TextView(this);
        msg.setText("مفيش اتصال بالإنترنت.\nافتح النت وجرب تاني.");
        msg.setGravity(Gravity.CENTER);
        msg.setTextSize(16);
        Button retry = new Button(this);
        retry.setText("جرب تاني");
        retry.setOnClickListener(v -> loadHome());
        errorBox.addView(msg);
        errorBox.addView(retry);
        root.addView(errorBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setLoadWithOverviewMode(false);
        s.setUseWideViewPort(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setMediaPlaybackRequiresUserGesture(true);
        if (Build.VERSION.SDK_INT >= 26) s.setSafeBrowsingEnabled(true);
        if (Build.VERSION.SDK_INT >= 33) s.setAlgorithmicDarkeningAllowed(false);

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        WebView.setWebContentsDebuggingEnabled(false);

        web.addJavascriptInterface(new Saver(), "AndroidSaver");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                String scheme = u.getScheme() == null ? "" : u.getScheme();
                if ("http".equals(scheme) || "https".equals(scheme)) {
                    String host = u.getHost() == null ? "" : u.getHost();
                    if (host.endsWith("ayad608.github.io")
                            || host.endsWith("githubusercontent.com")
                            || host.endsWith("googleapis.com")
                            || host.endsWith("gstatic.com")
                            || host.endsWith("jsdelivr.net")
                            || host.endsWith("unpkg.com")
                            || host.endsWith("cdnjs.cloudflare.com")) {
                        return false;
                    }
                    openOutside(u);
                    return true;
                }
                if ("mailto".equals(scheme) || "tel".equals(scheme) || "whatsapp".equals(scheme)
                        || "sms".equals(scheme) || "geo".equals(scheme) || "intent".equals(scheme)) {
                    openOutside(u);
                    return true;
                }
                return false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                spinner.setVisibility(View.GONE);
                view.evaluateJavascript(PAGE_PATCH, null);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
                if (req != null && req.isForMainFrame()) {
                    spinner.setVisibility(View.GONE);
                    web.setVisibility(View.GONE);
                    errorBox.setVisibility(View.VISIBLE);
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> cb,
                                             FileChooserParams params) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = cb;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                String[] accept = params == null ? null : params.getAcceptTypes();
                if (accept != null && accept.length > 0) {
                    java.util.ArrayList<String> mimes = new java.util.ArrayList<>();
                    for (String a : accept) {
                        if (a == null) continue;
                        for (String part : a.split(",")) {
                            part = part.trim().toLowerCase();
                            if (part.isEmpty()) continue;
                            if (part.contains("/")) mimes.add(part);
                            else if (part.startsWith(".")) {
                                String ext = part.substring(1);
                                if ("json".equals(ext)) mimes.add("application/json");
                                else if ("zip".equals(ext)) mimes.add("application/zip");
                                else if ("txt".equals(ext)) mimes.add("text/plain");
                                else mimes.add("*/*");
                            }
                        }
                    }
                    if (!mimes.isEmpty()) i.putExtra(Intent.EXTRA_MIME_TYPES, mimes.toArray(new String[0]));
                }
                if (params != null && params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) {
                    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                }
                try {
                    startActivityForResult(i, REQ_FILE);
                    return true;
                } catch (Exception e) {
                    filePathCallback = null;
                    return false;
                }
            }
        });

        web.setDownloadListener((url, ua, cd, mime, len) -> {
            if (url == null || url.startsWith("blob:") || url.startsWith("data:")) return;
            try {
                DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
                String cookie = CookieManager.getInstance().getCookie(url);
                if (cookie != null) r.addRequestHeader("Cookie", cookie);
                r.addRequestHeader("User-Agent", ua);
                r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,
                        URLUtil.guessFileName(url, cd, mime));
                DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                if (dm != null) dm.enqueue(r);
                toast("بيتم تنزيل الملف");
            } catch (Exception e) {
                toast("تعذر تنزيل الملف");
            }
        });

        loadHome();
    }

    private void loadHome() {
        errorBox.setVisibility(View.GONE);
        web.setVisibility(View.VISIBLE);
        spinner.setVisibility(View.VISIBLE);
        web.loadUrl(START_URL);
    }

    private void openOutside(Uri u) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, u));
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_FILE) {
            Uri[] out = null;
            if (resultCode == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    int n = data.getClipData().getItemCount();
                    out = new Uri[n];
                    for (int k = 0; k < n; k++) out[k] = data.getClipData().getItemAt(k).getUri();
                } else if (data.getData() != null) {
                    out = new Uri[]{data.getData()};
                }
            }
            if (filePathCallback != null) {
                filePathCallback.onReceiveValue(out);
                filePathCallback = null;
            }
            return;
        }
        if (requestCode == REQ_WRITE) {
            if (pendingB64 != null) {
                String n = pendingName, m = pendingMime, d = pendingB64;
                pendingName = pendingMime = pendingB64 = null;
                if (Build.VERSION.SDK_INT < 29
                        && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        != PackageManager.PERMISSION_GRANTED) {
                    toast("محتاج إذن التخزين لحفظ الملف");
                    return;
                }
                saveBase64(n, m, d);
            }
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    private void toast(final String text) {
        runOnUiThread(() -> Toast.makeText(MainActivity.this, text, Toast.LENGTH_LONG).show());
    }

    private static String cleanName(String raw) {
        String name = raw == null ? "" : raw.trim();
        name = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (name.isEmpty()) name = "ملف";
        if (name.length() > 120) {
            int dot = name.lastIndexOf('.');
            String ext = (dot > 0 && name.length() - dot <= 8) ? name.substring(dot) : "";
            name = name.substring(0, 120 - ext.length()) + ext;
        }
        return name;
    }

    private void saveBase64(String rawName, String mime, String b64) {
        final String name = cleanName(rawName);
        final String type = (mime == null || mime.isEmpty()) ? "application/octet-stream" : mime;
        byte[] bytes;
        try {
            bytes = Base64.decode(b64, Base64.DEFAULT);
        } catch (Exception e) {
            toast("تعذر حفظ الملف");
            return;
        }
        if (bytes == null || bytes.length == 0) {
            toast("تعذر حفظ الملف");
            return;
        }

        if (Build.VERSION.SDK_INT >= 29) {
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, name);
                v.put(MediaStore.Downloads.MIME_TYPE, type);
                v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER);
                v.put(MediaStore.Downloads.IS_PENDING, 1);
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) throw new IOException("insert failed");
                try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                    if (os == null) throw new IOException("no stream");
                    os.write(bytes);
                    os.flush();
                }
                ContentValues done = new ContentValues();
                done.put(MediaStore.Downloads.IS_PENDING, 0);
                getContentResolver().update(uri, done, null, null);
                toast("تم حفظ الملف في التنزيلات › " + FOLDER);
            } catch (Exception e) {
                toast("تعذر حفظ الملف");
            }
            return;
        }

        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            pendingName = name;
            pendingMime = type;
            pendingB64 = b64;
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_WRITE);
            return;
        }

        try {
            File dir = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), FOLDER);
            if (!dir.exists() && !dir.mkdirs()) throw new IOException("mkdir failed");
            File out = new File(dir, name);
            try (FileOutputStream fos = new FileOutputStream(out)) {
                fos.write(bytes);
            }
            toast("تم حفظ الملف في التنزيلات › " + FOLDER);
        } catch (Exception e) {
            toast("تعذر حفظ الملف");
        }
    }

    /** Bridge exposed to the page as AndroidSaver. */
    public class Saver {
        @JavascriptInterface
        public void saveFile(final String name, final String mime, final String b64) {
            runOnUiThread(() -> saveBase64(name, mime, b64));
        }

        @JavascriptInterface
        public void toast(final String text) {
            MainActivity.this.toast(text);
        }

        @JavascriptInterface
        public void shareText(final String title, final String text) {
            runOnUiThread(() -> {
                try {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("text/plain");
                    if (title != null && !title.isEmpty()) send.putExtra(Intent.EXTRA_SUBJECT, title);
                    send.putExtra(Intent.EXTRA_TEXT, text == null ? "" : text);
                    startActivity(Intent.createChooser(send, "مشاركة"));
                } catch (Exception e) {
                    toast("تعذرت المشاركة");
                }
            });
        }
    }
}
