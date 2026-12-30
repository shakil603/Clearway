package app.clearway.shield;

import android.content.Context;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;

/** Builds the document-start script: AdGuard scriptlets + cosmetic CSS + Popup Blocker. */
public final class Injection {
    private Injection() {}

    public static String readAsset(Context c, String path) throws Exception {
        try (InputStream in = c.getAssets().open(path);
             BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[8192]; int n;
            while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
            return sb.toString();
        }
    }

    public static String build(Context c, String bridgeName) throws Exception {
        String lib = readAsset(c, "rules/scriptlets-lib.js");
        String popup = readAsset(c, "popupblocker.user.js");
        String excludes = readAsset(c, "rules/popup-excludes.json");
        StringBuilder sb = new StringBuilder(lib.length() + popup.length() + 8192);
        sb.append("(function(){\n'use strict';\n");
        sb.append("var BRIDGE_NAME=").append(JSONObject.quote(bridgeName)).append(";\n");
        sb.append("var bridge=window[BRIDGE_NAME];try{delete window[BRIDGE_NAME];}catch(e){window[BRIDGE_NAME]=undefined;}\n");
        sb.append("if(!bridge||!/^https?:$/.test(location.protocol))return;\n");
        sb.append("var rules={};try{rules=JSON.parse(bridge.pageRules(location.href));}catch(e){}\n");
        sb.append("if(rules.enabled){\n");
        sb.append("try{var css=(rules.css||[]).join('\\n');if(css){var st=document.createElement('style');st.textContent=css;st.setAttribute('data-clearway','cosmetic');(document.head||document.documentElement).appendChild(st);}}catch(e){}\n");
        sb.append("try{var sc=rules.scriptlets||[];for(var i=0;i<sc.length;i++){if(window.__cwRunScriptlet)window.__cwRunScriptlet(sc[i][0],sc[i][1]);}}catch(e){}\n");
        sb.append("}\n");
        // AdGuard Popup Blocker userscript, wrapped with a GM shim. Upstream
        // metadata exclusions are honoured to avoid known site breakage.
        sb.append("var EXCLUDES=").append(excludes).append(";\n");
        sb.append("var h=location.hostname;var excluded=false;for(var j=0;j<EXCLUDES.length;j++){var d=EXCLUDES[j];if(h===d||h.endsWith('.'+d)){excluded=true;break;}}\n");
        sb.append("if(rules.enabled && !excluded){\n");
        sb.append("var unsafeWindow=window;\n");
        sb.append("function GM_getValue(k,d){try{var v=bridge.gmGet(k);return v===null||v===undefined?d:JSON.parse(v);}catch(e){return d;}}\n");
        sb.append("function GM_setValue(k,v){try{bridge.gmSet(k,JSON.stringify(v));}catch(e){}}\n");
        sb.append("function GM_deleteValue(k){try{bridge.gmDelete(k);}catch(e){}}\n");
        sb.append("function GM_listValues(){try{return JSON.parse(bridge.gmList());}catch(e){return [];}}\n");
        sb.append("function GM_getResourceURL(n){try{return bridge.resourceUrl(n);}catch(e){return '';}}\n");
        sb.append(popup).append("\n");
        sb.append("}\n");
        sb.append("})();\n");
        return sb.toString();
    }

    private static final class JSONObject {
        static String quote(String s) { return org.json.JSONObject.quote(s); }
    }
}
