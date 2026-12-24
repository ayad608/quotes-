package com.ayad608.alwatania;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

public class MainActivity extends Activity {

    private static final String HOME = "https://ayad608.github.io/quotes-/";
    private static final int REQ_FILE = 1001;
    private static final int REQ_CAMERA = 1002;
    private static final int REQ_STORAGE = 1003;

    private WebView web;
    private ValueCallback<Uri[]> filePathCallback;
    private String pendingName, pendingB64, pendingMime;
    private long lastBackPress = 0;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        web = new WebView(this);
        setContentView(web, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        if (Build.VERSION.SDK_INT >= 26) s.setSafeBrowsingEnabled(true);

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        if (Build.VERSION.SDK_INT >= 21) cm.setAcceptThirdPartyCookies(web, true);

        web.addJavascriptInterface(new Bridge(), "AndroidBridge");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                return route(url);
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                v.evaluateJavascript(BRIDGE_JS, null);
            }

            @Override
            public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError err) {
                if (req != null && req.isForMainFrame()) showOffline();
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb,
                                             FileChooserParams params) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = cb;
                Intent i;
                try {
                    i = params.createIntent();
                } catch (Exception e) {
                    i = new Intent(Intent.ACTION_GET_CONTENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                }
                try {
                    startActivityForResult(i, REQ_FILE);
                } catch (Exception e) {
                    filePathCallback = null;
                    return false;
                }
                return true;
            }

            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        try {
                            if (Build.VERSION.SDK_INT >= 23
                                    && checkSelfPermission(android.Manifest.permission.CAMERA)
                                       != PackageManager.PERMISSION_GRANTED) {
                                requestCamera();
                            }
                            request.grant(request.getResources());
                        } catch (Exception e) {
                            try { request.deny(); } catch (Exception ignored) { }
                        }
                    }
                });
            }
        });

        web.setDownloadListener(new DownloadListener() {
            public void onDownloadStart(String url, String ua, String cd, String mime, long len) {
                if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                    } catch (Exception e) { }
                }
            }
        });

        requestCamera();
        web.loadUrl(HOME);
    }

    private boolean route(String url) {
        if (url == null) return false;
        if (url.startsWith("https://ayad608.github.io/quotes-")) return false;
        if (url.startsWith("https://accounts.google.com")
                || url.startsWith("https://quotes-nr.firebaseapp.com")
                || url.startsWith("https://quotes-nr.web.app")) return false;
        if (url.startsWith("http://") || url.startsWith("https://")) {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception e) { }
            return true;
        }
        return false;
    }

    private void showOffline() {
        String html = "<!doctype html><html dir='rtl'><head><meta charset='utf-8'>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<style>body{font-family:sans-serif;background:#eef4f8;color:#0f2438;text-align:center;padding:60px 24px}"
                + "h2{color:#0d366e}button{margin-top:24px;background:#0d366e;color:#fff;border:0;border-radius:12px;"
                + "padding:14px 34px;font-size:18px}</style></head><body>"
                + "<h2>مفيش اتصال بالنت</h2>"
                + "<p>اتأكد من النت وحاول تاني.</p>"
                + "<button onclick=\"location.replace('" + HOME + "')\">إعادة المحاولة</button>"
                + "</body></html>";
        web.loadDataWithBaseURL(HOME, html, "text/html", "utf-8", null);
    }

    private void requestCamera() {
        if (Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.CAMERA}, REQ_CAMERA);
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == REQ_STORAGE) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
                if (pendingB64 != null) writeLegacy(pendingName, pendingB64, pendingMime);
            } else if (pendingName != null) {
                toastNow("تم الحفظ داخل مجلد التطبيق فقط");
                writeAppDir(pendingName, pendingB64, pendingMime);
            }
            pendingName = pendingB64 = pendingMime = null;
        }
    }

    /* ================= حفظ الملفات من التطبيق ================= */

    private void saveBytes(final String name, final String b64, final String mime) {
        byte[] data;
        try { data = Base64.decode(b64, Base64.DEFAULT); }
        catch (Exception e) { toastNow("تعذر فك الملف"); return; }

        if (Build.VERSION.SDK_INT >= 29) {
            try {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Alwatania");
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri != null) {
                    OutputStream os = getContentResolver().openOutputStream(uri);
                    os.write(data);
                    os.close();
                    toastNow("تم حفظ " + name + " في مجلد التنزيلات");
                    return;
                }
            } catch (Exception e) { }
        }

        if (Build.VERSION.SDK_INT < 29 && Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                   != PackageManager.PERMISSION_GRANTED) {
            pendingName = name; pendingB64 = b64; pendingMime = mime;
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
            return;
        }
        writeLegacy(name, b64, mime);
    }

    private void writeLegacy(String name, String b64, String mime) {
        try {
            byte[] data = Base64.decode(b64, Base64.DEFAULT);
            File dir = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), "Alwatania");
            if (!dir.exists()) dir.mkdirs();
            File out = new File(dir, name);
            FileOutputStream fos = new FileOutputStream(out);
            fos.write(data);
            fos.close();
            toastNow("تم حفظ " + name + " في مجلد التنزيلات");
        } catch (Exception e) {
            writeAppDir(name, b64, mime);
        }
    }

    private void writeAppDir(String name, String b64, String mime) {
        try {
            byte[] data = Base64.decode(b64, Base64.DEFAULT);
            File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (dir == null) dir = getFilesDir();
            if (!dir.exists()) dir.mkdirs();
            File out = new File(dir, name);
            FileOutputStream fos = new FileOutputStream(out);
            fos.write(data);
            fos.close();
            toastNow("تم حفظ " + name + " داخل مجلد التطبيق");
        } catch (Exception e) {
            toastNow("تعذر حفظ الملف");
        }
    }

    private void doPrint() {
        try {
            PrintManager pm = (PrintManager) getSystemService(PRINT_SERVICE);
            PrintDocumentAdapter adapter = web.createPrintDocumentAdapter("الوطنية");
            pm.print("الوطنية", adapter, new PrintAttributes.Builder().build());
        } catch (Exception e) {
            toastNow("تعذر فتح الطباعة");
        }
    }

    private void toastNow(final String msg) {
        runOnUiThread(new Runnable() {
            public void run() { Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show(); }
        });
    }

    public class Bridge {
        @JavascriptInterface
        public void saveBase64(final String name, final String b64, final String mime) {
            runOnUiThread(new Runnable() {
                public void run() { saveBytes(name, b64, mime); }
            });
        }

        @JavascriptInterface
        public void printPage() {
            runOnUiThread(new Runnable() {
                public void run() { doPrint(); }
            });
        }

        @JavascriptInterface
        public void toast(String msg) { toastNow(msg); }
    }

    /* ================= دورة الحياة ================= */

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_FILE) {
            if (filePathCallback == null) { super.onActivityResult(req, res, data); return; }
            Uri[] result = null;
            if (res == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    int n = data.getClipData().getItemCount();
                    result = new Uri[n];
                    for (int i = 0; i < n; i++) result[i] = data.getClipData().getItemAt(i).getUri();
                } else if (data.getData() != null) {
                    result = new Uri[]{data.getData()};
                }
            }
            filePathCallback.onReceiveValue(result);
            filePathCallback = null;
            return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (web != null && web.canGoBack()) { web.goBack(); return true; }
            long now = System.currentTimeMillis();
            if (now - lastBackPress < 2000) return super.onKeyDown(keyCode, event);
            lastBackPress = now;
            Toast.makeText(this, "اضغط رجوع تاني للخروج", Toast.LENGTH_SHORT).show();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (web != null) web.onPause();
        CookieManager.getInstance().flush();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.loadUrl("about:blank");
            web.destroy();
        }
        super.onDestroy();
    }

    /* ================= الجسر مع صفحة التطبيق ================= */
    private static final String BRIDGE_JS =
        "(function(){if(window.__alwataniaBridge)return;window.__alwataniaBridge=1;"
      + "function b64(blob){return new Promise(function(res,rej){var r=new FileReader();"
      + "r.onload=function(){var s=String(r.result||'');var i=s.indexOf(',');res(i>=0?s.slice(i+1):'')};"
      + "r.onerror=rej;r.readAsDataURL(blob)})}"
      + "var orig=window.saveFile;"
      + "window.saveFile=async function(name,data){"
      + "  try{var blob=(data instanceof Blob)?data:new Blob([data],{type:'application/json'});"
      + "    var b=await b64(blob);"
      + "    AndroidBridge.saveBase64(String(name||'file'),b,blob.type||'application/octet-stream');"
      + "    try{if(typeof toast==='function')toast('تم حفظ الملف: '+name)}catch(e){}"
      + "    return true;"
      + "  }catch(e){try{if(orig)return await orig(name,data)}catch(_){}return false}"
      + "};"
      + "window.print=function(){try{AndroidBridge.printPage()}catch(e){}};"
      + "})();";
}
