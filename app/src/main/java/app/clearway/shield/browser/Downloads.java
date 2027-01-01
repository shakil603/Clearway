package app.clearway.shield.browser;

import android.app.DownloadManager;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.Locale;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import app.clearway.shield.core.DownloadPolicy;
import app.clearway.shield.data.Store;

/** HTTP(S) downloads via DownloadManager plus blob/data downloads written locally. */
public final class Downloads {
    private final Context c;
    private final Store store;

    public Downloads(Context c, Store store) { this.c = c.getApplicationContext(); this.store = store; }

    public static final class Result {
        public final boolean ok;
        public final String message;
        public Result(boolean ok, String message) { this.ok = ok; this.message = message; }
    }

    public Result enqueue(String url, String userAgent, String cookie, String mime, String fileName) {
        try {
            String name = DownloadPolicy.safeFileName(fileName);
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
            r.setTitle(name);
            r.setDescription(c.getString(app.clearway.shield.R.string.app_name));
            if (mime != null) r.setMimeType(mime);
            if (userAgent != null) r.addRequestHeader("User-Agent", userAgent);
            if (cookie != null && !cookie.isEmpty()) r.addRequestHeader("Cookie", cookie);
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm == null) return new Result(false, "Download manager unavailable");
            long id = dm.enqueue(r);
            store.recordDownload(id, name, url, mime, 0);
            return new Result(true, name);
        } catch (Exception e) {
            return new Result(false, "Could not start download");
        }
    }

    /** Writes a base64 payload produced by the in-page blob reader. */
    public Result saveBase64(String fileName, String mime, String base64) {
        String name = DownloadPolicy.safeFileName(fileName);
        try {
            byte[] data = Base64.decode(base64, Base64.DEFAULT);
            if (data.length > 200 * 1024 * 1024) return new Result(false, "File is too large");
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, name);
                cv.put(MediaStore.Downloads.MIME_TYPE, mime == null ? "application/octet-stream" : mime);
                cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri uri = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) return new Result(false, "Could not create file");
                try (OutputStream os = c.getContentResolver().openOutputStream(uri)) {
                    if (os == null) return new Result(false, "Could not write file");
                    os.write(data);
                }
            } else {
                File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                if (!dir.exists() && !dir.mkdirs()) return new Result(false, "Downloads folder unavailable");
                File out = unique(dir, name);
                try (OutputStream os = new FileOutputStream(out)) { os.write(data); }
            }
            store.recordDownload(-1, name, "blob", mime, data.length);
            return new Result(true, name);
        } catch (IllegalArgumentException e) {
            return new Result(false, "Invalid file data");
        } catch (Exception e) {
            return new Result(false, "Could not save file");
        }
    }

    private static File unique(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 1; i < 1000; i++) {
            f = new File(dir, base + " (" + i + ")" + ext);
            if (!f.exists()) return f;
        }
        return new File(dir, System.currentTimeMillis() + "_" + name);
    }

    public void open(long id) {
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null || id < 0) return;
        Uri uri = dm.getUriForDownloadedFile(id);
        String type = dm.getMimeTypeForDownloadedFile(id);
        if (uri == null) return;
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW);
        i.setDataAndType(uri, type == null ? "*/*" : type);
        i.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                | android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        try { c.startActivity(i); } catch (Exception ignored) {}
    }

    /** One live snapshot of a download, so the UI reads the manager only once per refresh. */
    public static final class Info {
        public final String status;
        public final long soFar, total;
        public final String localPath;
        public Info(String status, long soFar, long total, String localPath) {
            this.status = status; this.soFar = soFar; this.total = total; this.localPath = localPath;
        }
        public boolean active() {
            return !status.isEmpty() && !"Completed".equals(status) && !"Failed".equals(status)
                    && !"Removed".equals(status) && !"Saved".equals(status);
        }
        public boolean complete() { return "Completed".equals(status); }
        public int percent() {
            return total > 0 ? (int) Math.min(100, Math.max(0, soFar * 100 / total)) : 0;
        }
    }

    public Info info(long id) {
        if (id < 0) return new Info("Saved", 0, 0, "");
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) return new Info("", 0, 0, "");
        try (Cursor cur = dm.query(new DownloadManager.Query().setFilterById(id))) {
            if (cur == null || !cur.moveToFirst()) return new Info("Removed", 0, 0, "");
            long soFar = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            long total = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
            int st = cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            String path = cur.getString(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_FILENAME));
            return new Info(labelForStatus(st, soFar, total), soFar, total, path == null ? "" : path);
        } catch (Exception e) { return new Info("", 0, 0, ""); }
    }

    public String status(long id) { return info(id).status; }

    /** Stops an *unfinished* download. DownloadManager discards the partial file when it does. */
    public void cancel(long id) {
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm != null && id >= 0) dm.remove(id);
    }

    /**
     * Deletes ONE downloaded file from the device. DownloadManager.remove() alone is not enough for
     * a completed file, so the actual file is removed too (directly on older Android, through
     * MediaStore on 10+). Returns false with an honest message when the file could not be removed,
     * so the caller never claims a deletion that did not happen.
     */
    public Result delete(long id, String name) {
        String safe = DownloadPolicy.safeFileName(name);
        Info before = info(id);
        List<File> candidates = deleteCandidates(before.localPath, safe);
        boolean dmRemoved = false;
        if (id >= 0) {
            DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm != null) {
                try { dm.remove(id); dmRemoved = true; } catch (Exception ignored) {}
            }
        }
        boolean fileDeleted = false;
        for (File f : candidates) {
            try { if (f.exists() && f.delete()) fileDeleted = true; } catch (Exception ignored) {}
        }
        int mediaRows = deleteMediaStoreRows(safe);
        boolean stillThere = false;
        for (File f : candidates) if (f.exists()) { stillThere = true; break; }
        if (fileDeleted || mediaRows > 0 || (dmRemoved && !stillThere)) {
            return new Result(true, "Deleted " + safe);
        }
        return new Result(false, "Could not delete " + safe + " - delete it from system Downloads");
    }

    /** Candidate paths for one file: the manager's path plus its name in the Downloads folder. */
    public static List<File> deleteCandidates(String localPath, String safeName) {
        List<File> out = new ArrayList<>();
        if (localPath != null && !localPath.isEmpty()) out.add(new File(localPath));
        File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (dir != null) out.add(new File(dir, safeName));
        return out;
    }

    private int deleteMediaStoreRows(String safeName) {
        if (Build.VERSION.SDK_INT < 29) return 0;
        int deleted = 0;
        try (Cursor cur = c.getContentResolver().query(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Downloads._ID, MediaStore.Downloads.RELATIVE_PATH},
                MediaStore.Downloads.DISPLAY_NAME + "=?", new String[]{safeName}, null)) {
            if (cur == null) return 0;
            while (cur.moveToNext()) {
                String rel = cur.getString(1);
                // Only touch files in Downloads that this app's own download created.
                if (rel != null && !rel.toLowerCase(Locale.ROOT)
                        .startsWith(Environment.DIRECTORY_DOWNLOADS.toLowerCase(Locale.ROOT))) continue;
                Uri uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cur.getLong(0));
                try { deleted += c.getContentResolver().delete(uri, null, null); }
                catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return deleted;
    }

    /** True when the download finished, so the UI never offers to "cancel" a file the user kept. */
    public boolean isComplete(long id) { return info(id).complete(); }

    /** One download the system still knows about, as far as this app can see it. */
    public static final class Row {
        public final long id;
        public final String name, url, status;
        public final long bytes;
        public Row(long id, String name, String url, long bytes, String status) {
            this.id = id; this.name = name; this.url = url; this.bytes = bytes; this.status = status;
        }
    }

    /**
     * Everything the system DownloadManager still has for this app, including downloads whose entry
     * was cleared from Clearway's own list. This is what makes "recover" possible without asking for
     * a storage permission: it is the app's own download table, not a folder scan.
     */
    public List<Row> knownOnDevice() {
        List<Row> out = new ArrayList<>();
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) return out;
        try (Cursor cur = dm.query(new DownloadManager.Query())) {
            if (cur == null) return out;
            int iId = cur.getColumnIndexOrThrow(DownloadManager.COLUMN_ID);
            int iTtl = cur.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE);
            int iSrc = cur.getColumnIndexOrThrow(DownloadManager.COLUMN_URI);
            int iLoc = cur.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_FILENAME);
            int iSoFar = cur.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR);
            int iTotal = cur.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES);
            int iSt = cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS);
            while (cur.moveToNext() && out.size() < 200) {
                long id = cur.getLong(iId);
                String title = cur.getString(iTtl);
                String local = cur.getString(iLoc);
                String name = title != null && !title.isEmpty() ? title
                        : (local != null ? new File(local).getName() : "download-" + id);
                long soFar = cur.getLong(iSoFar), total = cur.getLong(iTotal);
                out.add(new Row(id, name, cur.getString(iSrc),
                        Math.max(0, total), labelForStatus(cur.getInt(iSt), soFar, total)));
            }
        } catch (Exception e) {
            // No recoverable rows; the list is left exactly as it was.
        }
        return out;
    }

    /**
     * Which of {@code found} belong in the list but are missing from it. Pure, so the rule can be
     * tested without a download manager: de-duplicate against the current list by id (or by name for
     * locally written files), keep order, cap the result.
     */
    public static JSONArray planReimport(JSONArray existing, List<Row> found) {
        JSONArray out = new JSONArray();
        java.util.Set<String> seen = new java.util.HashSet<>();
        java.util.Set<String> listedNames = new java.util.HashSet<>();
        if (existing != null) {
            for (int i = 0; i < existing.length(); i++) {
                JSONObject o = existing.optJSONObject(i);
                if (o == null) continue;
                seen.add(Store.downloadKey(o));
                String n = o.optString("n", "").trim().toLowerCase(java.util.Locale.US);
                if (!n.isEmpty()) listedNames.add(n);
            }
        }
        if (found == null) return out;
        for (Row r : found) {
            if (r == null || r.name == null || r.name.trim().isEmpty()) continue;
            // A locally written file has no download id, so the name is the only identity it has.
            if (listedNames.contains(r.name.trim().toLowerCase(java.util.Locale.US))) continue;
            JSONObject o = new JSONObject();
            try {
                o.put("id", r.id); o.put("n", r.name); o.put("u", r.url == null ? "" : r.url);
                o.put("m", ""); o.put("s", r.bytes); o.put("d", System.currentTimeMillis());
            } catch (Exception e) { continue; }
            if (!seen.add(Store.downloadKey(o))) continue;
            out.put(o);
            if (out.length() >= 200) break;
        }
        return out;
    }

    /** Re-adds recovered rows to the list. @return how many were put back */
    public int reimport() {
        JSONArray plan = planReimport(store.downloads(), knownOnDevice());
        for (int i = 0; i < plan.length(); i++) {
            JSONObject o = plan.optJSONObject(i);
            if (o == null) continue;
            store.recordDownload(o.optLong("id", -1), o.optString("n"), o.optString("u"),
                    o.optString("m"), o.optLong("s", 0));
        }
        return plan.length();
    }

    /** Where the finished file actually is, so the list can say so instead of the user guessing. */
    public String localPath(long id) {
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null || id < 0) return "";
        try (Cursor cur = dm.query(new DownloadManager.Query().setFilterById(id))) {
            if (cur == null || !cur.moveToFirst()) return "";
            int i = cur.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_FILENAME);
            String s = cur.getString(i);
            return s == null ? "" : s;
        } catch (Exception e) { return ""; }
    }

    /** Status wording shared by the live row and the recovery scan. Long sizes avoid 2 GB overflow. */
    public static String labelForStatus(int status, long soFar, long total) {
        switch (status) {
            case DownloadManager.STATUS_SUCCESSFUL: return "Completed";
            case DownloadManager.STATUS_FAILED: return "Failed";
            case DownloadManager.STATUS_PAUSED: return "Paused";
            case DownloadManager.STATUS_PENDING: return "Pending";
            default: return total > 0
                    ? Math.min(100, Math.max(0, soFar * 100 / total)) + "%" : "Downloading";
        }
    }
}
