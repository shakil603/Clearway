package app.clearway.shield.browser;

import android.content.Context;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import java.util.function.Consumer;

import app.clearway.shield.data.Store;

/** Reads blob:/data: URLs in page context and hands the bytes to the app. */
public final class BlobDownload {
    private BlobDownload() {}

    public static void start(WebView web, String url, String mime, Consumer<String> ok, Consumer<String> fail) {
        Context c = web.getContext();
        Downloads downloads = new Downloads(c, new Store(c));
        String name = "__cwBlob" + Long.toHexString(System.nanoTime());
        web.addJavascriptInterface(new Bridge(downloads, name, web, ok, fail), name);
        String js = "(function(){"
                + "var u=" + org.json.JSONObject.quote(url) + ";"
                + "var b=window[" + org.json.JSONObject.quote(name) + "];"
                + "function guess(){try{var p=new URL(u).pathname.split('/').pop();return p&&p.length<80?p:'download';}catch(e){return 'download';}}"
                + "function send(blob,n){var r=new FileReader();r.onload=function(){"
                + "try{var s=String(r.result);var i=s.indexOf(',');b.save(n,blob.type||'application/octet-stream',s.substring(i+1));}"
                + "catch(e){b.fail('Could not read file');}};r.onerror=function(){b.fail('Could not read file');};r.readAsDataURL(blob);}"
                + "try{fetch(u).then(function(r){return r.blob();}).then(function(bl){send(bl,guess());})"
                + ".catch(function(){b.fail('Could not read this download');});}catch(e){b.fail('Could not read this download');}"
                + "})();";
        web.evaluateJavascript(js, null);
    }

    private static final class Bridge {
        private final Downloads downloads;
        private final String name;
        private final WebView web;
        private final Consumer<String> ok, fail;

        Bridge(Downloads d, String name, WebView web, Consumer<String> ok, Consumer<String> fail) {
            this.downloads = d; this.name = name; this.web = web; this.ok = ok; this.fail = fail;
        }

        @JavascriptInterface public void save(String fileName, String mime, String base64) {
            if (base64 == null || base64.length() > 280_000_000) { finish(); web.post(() -> fail.accept("File is too large")); return; }
            Downloads.Result r = downloads.saveBase64(fileName, mime, base64);
            finish();
            web.post(() -> { if (r.ok) ok.accept(r.message); else fail.accept(r.message); });
        }

        @JavascriptInterface public void fail(String message) {
            finish();
            web.post(() -> fail.accept(message == null ? "Download failed" : message));
        }

        private void finish() {
            web.post(() -> { try { web.removeJavascriptInterface(name); } catch (Exception ignored) {} });
        }
    }
}
