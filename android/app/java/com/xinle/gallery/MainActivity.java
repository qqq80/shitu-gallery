package com.xinle.gallery;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.media.FaceDetector;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 旅行画廊 · 主界面
 *
 * 数据继承的三个前提，全部在此固定：
 *  1. ORIGIN 恒为 https://localhost/ —— localStorage 的 origin 永不变化；
 *  2. assets/yueji.html 由 shouldInterceptRequest 提供，页面本身无外部资源依赖；
 *  3. JS Bridge 把每次写入同步镜像到 filesDir（见 MirrorStore），
 *     并在页面最前面注入恢复脚本作为兜底。
 *  4. 照片不复制进 App：页面只保存 MediaStore id，图片经 /photo/{id}?w=N 路由
 *     从系统相册实时解码返回（Java 侧做内存 LRU，避免重复解码）。
 */
public class MainActivity extends Activity {
    private static final String TAG = "XinleCare";
    static final String APP_ORIGIN = "https://localhost/";
    private static final int REQ_FILE = 1002;
    private static final int REQ_PICK = 1003;
    private static final int REQ_PERM = 1004;
    /** 缩略图宽度档位：请求宽度向上取整到档位，同一档位共用 LRU 缓存。 */
    private static final int[] WIDTH_BUCKETS = { 240, 400, 640, 960, 1280, 1600, 2560 };
    private static final int PHOTO_CACHE_ENTRIES = 36;
    /** 与页面令牌一致：--ui-bg 浅色 / 深色，用于窗口与 WebView 底色，消除冷启动闪屏。 */
    private static final String BG_LIGHT = "#F4F6F5";
    private static final String BG_DARK = "#0F1210";
    /** 系统字体缩放达到该值进入大字模式（页面 html[data-bigfont]）。 */
    private static final float BIGFONT_SCALE = 1.15f;

    private WebView web;
    private MirrorStore mirror;
    private String pageCache;
    private ValueCallback<Uri[]> fileCallback;
    private boolean backPending = false;
    private boolean pendingPickAfterPerm = false;
    private final LinkedHashMap<String, byte[]> photoCache =
        new LinkedHashMap<String, byte[]>(32, 0.75f, true);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mirror = new MirrorStore(getApplicationContext());
        setupWindow();
        web = new WebView(this);
        setContentView(web);
        configureWebView();
        web.loadUrl(APP_ORIGIN);
    }

    private void setupWindow() {
        applyChrome(isNight());
    }

    /** 系统是否深色模式。 */
    private boolean isNight() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
    }

    /** 系统字体是否调到大字档。 */
    private boolean isBigFont() {
        return getResources().getConfiguration().fontScale >= BIGFONT_SCALE;
    }

    /**
     * 沉浸式 + 深浅色外观同步：
     *  状态栏 / 导航栏透明，页面背景铺到屏幕边缘（安全区留给页面 env(safe-area-inset-*)）；
     *  浅色用深色系统栏图标，深色用浅色图标；窗口与 WebView 底色跟随令牌 --ui-bg。
     */
    private void applyChrome(boolean night) {
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        int bg = Color.parseColor(night ? BG_DARK : BG_LIGHT);
        w.setBackgroundDrawable(new ColorDrawable(bg));
        if (web != null) web.setBackgroundColor(bg);
        View d = w.getDecorView();
        int flags = d.getSystemUiVisibility()
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN      // 内容延伸到状态栏下方
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION // 内容延伸到导航栏下方
            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE;         // 布局不随系统栏显隐跳动
        if (Build.VERSION.SDK_INT >= 23) {
            if (night) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            else flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        }
        if (Build.VERSION.SDK_INT >= 26) {
            if (night) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            else flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        d.setSystemUiVisibility(flags);
    }

    private void configureWebView() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);          // 关键：localStorage 可用
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(false);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setTextZoom(100);
        s.setMediaPlaybackRequiresUserGesture(true);
        if (Build.VERSION.SDK_INT >= 21) {
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        }
        web.setBackgroundColor(Color.parseColor(isNight() ? BG_DARK : BG_LIGHT));
        web.addJavascriptInterface(new Bridge(), "YuejiBridge");
        web.setWebChromeClient(new WebChromeClient() {
            // WebView 默认不会打开系统文件选择器；按网页 accept 类型区分备份 JSON 与背景图片
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb,
                                             FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;
                boolean wantImage = false;
                String[] accept = params.getAcceptTypes();
                if (accept != null) {
                    for (String t : accept) {
                        if (t != null && t.toLowerCase().contains("image/")) wantImage = true;
                    }
                }
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                if (wantImage) {
                    i.setType("image/*");
                    i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] { "image/*" });
                } else {
                    i.setType("application/json");
                    i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] { "application/json", "text/plain", "*/*" });
                }
                try {
                    startActivityForResult(Intent.createChooser(i, wantImage ? "选择背景图片" : "选择备份文件"), REQ_FILE);
                    return true;
                } catch (Exception e) {
                    fileCallback = null;
                    Log.e(TAG, "open file chooser failed", e);
                    return false;
                }
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
                return intercept(req.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (isLocal(u)) return false;
                // 外链（如 DeepSeek 平台）交给系统浏览器，避免困在 WebView 里
                try {
                    v.getContext().startActivity(
                        new Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Exception e) {
                    Log.w(TAG, "open external failed: " + u);
                }
                return true;
            }

            @Override
            public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame()) {
                    Log.e(TAG, "main frame error " + err.getErrorCode() + " " + err.getDescription());
                }
            }
        });
    }

    private WebResourceResponse intercept(Uri u) {
        if (!isLocal(u)) return null;   // DeepSeek 等外部请求走真实网络
        String path = u.getPath();
        if (path == null) path = "/";
        Map<String, String> h = new HashMap<String, String>();
        h.put("Cache-Control", "no-store, no-cache, must-revalidate");
        h.put("X-Content-Type-Options", "nosniff");
        if ("/".equals(path) || "/index.html".equals(path) || "/app.html".equals(path)) {
            byte[] body = getPage().getBytes(StandardCharsets.UTF_8);
            return new WebResourceResponse("text/html", "utf-8", 200, "OK", h,
                new ByteArrayInputStream(body));
        }
        if (path.startsWith("/photo/")) {
            return photoResponse(u, path);
        }
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", h,
            new ByteArrayInputStream(new byte[0]));
    }

    /** 返回相册图片：按 ?w= 档位解码缩放后转 JPEG，内存里保留 LRU 复用。 */
    private WebResourceResponse photoResponse(Uri u, String path) {
        Map<String, String> h = new HashMap<String, String>();
        h.put("Cache-Control", "no-store");
        h.put("X-Content-Type-Options", "nosniff");
        long id;
        try {
            id = Long.parseLong(path.substring("/photo/".length()));
        } catch (Exception e) {
            id = -1;
        }
        int wantW = 0;
        try {
            String q = u.getQueryParameter("w");
            if (q != null) wantW = Integer.parseInt(q);
        } catch (Exception ignored) { }
        byte[] jpeg = id > 0 ? loadPhoto(id, wantW) : null;
        if (jpeg == null) {
            return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", h,
                new ByteArrayInputStream(new byte[0]));
        }
        return new WebResourceResponse("image/jpeg", null, 200, "OK", h,
            new ByteArrayInputStream(jpeg));
    }

    /**
     * 批量查询 MediaStore id 是否仍存在（分批 IN 查询，SQLite 变量上限内）。
     * 查询失败（如权限被撤销）时按「全部存在」返回，宁可不动索引也不误删。
     */
    private String filterExistingIds(String csv) {
        if (csv == null || csv.isEmpty()) return "";
        String[] ids = csv.split(",");
        StringBuilder out = new StringBuilder();
        final int step = 300;
        for (int i = 0; i < ids.length; i += step) {
            int end = Math.min(ids.length, i + step);
            StringBuilder sel = new StringBuilder("_id IN (");
            List<String> args = new ArrayList<String>();
            for (int j = i; j < end; j++) {
                String one = ids[j].trim();
                if (one.isEmpty()) continue;
                if (args.size() > 0) sel.append(',');
                sel.append('?');
                args.add(one);
            }
            if (args.isEmpty()) continue;
            sel.append(')');
            Cursor c = null;
            try {
                c = getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        new String[]{MediaStore.Images.Media._ID}, sel.toString(),
                        args.toArray(new String[0]), null);
                if (c != null) {
                    while (c.moveToNext()) {
                        long id = c.getLong(0);
                        for (int j = i; j < end; j++) {
                            if (ids[j].trim().equals(String.valueOf(id))) { out.append(id).append(','); break; }
                        }
                    }
                }
            } catch (Exception e) {
                return csv;
            } finally {
                if (c != null) c.close();
            }
        }
        int len = out.length();
        if (len > 0 && out.charAt(len - 1) == ',') out.setLength(len - 1);
        return out.toString();
    }

    private static int bucketWidth(int want) {
        if (want <= 0) return WIDTH_BUCKETS[WIDTH_BUCKETS.length - 1];
        for (int b : WIDTH_BUCKETS) if (want <= b) return b;
        return WIDTH_BUCKETS[WIDTH_BUCKETS.length - 1];
    }

    /**
     * 从 MediaStore 读取 imageId 对应的图片并缩放到指定宽度（长边）。
     * 不落盘、不复制原图；原图被删除或权限被撤销时返回 null，页面显示占位。
     */
    private byte[] loadPhoto(long imageId, int wantW) {
        int bucket = bucketWidth(wantW);
        String key = imageId + "@" + bucket;
        synchronized (photoCache) {
            byte[] hit = photoCache.get(key);
            if (hit != null) return hit;
        }
        ContentResolver cr = getContentResolver();
        Uri uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, imageId);
        InputStream in = null;
        Bitmap bmp = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            in = cr.openInputStream(uri);
            if (in == null) return null;
            BitmapFactory.decodeStream(in, null, bounds);
            closeQuietly(in);
            in = null;
            int ow = bounds.outWidth, oh = bounds.outHeight;
            if (ow <= 0 || oh <= 0) return null;

            int sample = 1;
            int longSide = Math.max(ow, oh);
            while (longSide / (sample * 2) >= bucket) sample *= 2;

            BitmapFactory.Options opt = new BitmapFactory.Options();
            opt.inSampleSize = sample;
            in = cr.openInputStream(uri);
            if (in == null) return null;
            bmp = BitmapFactory.decodeStream(in, null, opt);
            closeQuietly(in);
            in = null;
            if (bmp == null) return null;

            int w = bmp.getWidth(), h = bmp.getHeight();
            int ls = Math.max(w, h);
            if (ls > bucket) {
                float scale = (float) bucket / ls;
                int nw = Math.max(1, Math.round(w * scale));
                int nh = Math.max(1, Math.round(h * scale));
                Bitmap scaled = Bitmap.createScaledBitmap(bmp, nw, nh, true);
                if (scaled != bmp) {
                    bmp.recycle();
                    bmp = scaled;
                }
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            if (!bmp.compress(Bitmap.CompressFormat.JPEG, 86, bos)) return null;
            byte[] data = bos.toByteArray();
            synchronized (photoCache) {
                photoCache.put(key, data);
                while (photoCache.size() > PHOTO_CACHE_ENTRIES) {
                    Iterator<Map.Entry<String, byte[]>> it = photoCache.entrySet().iterator();
                    if (!it.hasNext()) break;
                    it.next();
                    it.remove();
                }
            }
            return data;
        } catch (SecurityException se) {
            Log.w(TAG, "photo access denied: " + imageId);
            return null;
        } catch (Exception e) {
            Log.w(TAG, "load photo failed: " + imageId, e);
            return null;
        } finally {
            closeQuietly(in);
            if (bmp != null) bmp.recycle();
        }
    }

    private static void closeQuietly(InputStream in) {
        if (in != null) try { in.close(); } catch (Exception ignored) { }
    }

    private static boolean isLocal(Uri u) {
        return u != null
            && "https".equalsIgnoreCase(u.getScheme())
            && "localhost".equalsIgnoreCase(u.getHost());
    }

    /** 读取 assets 页面并把镜像数据内联进去（恢复不依赖 JS Bridge 时序，零闪烁）。 */
    private synchronized String getPage() {
        if (pageCache != null) return pageCache;
        String html = readAsset("yueji.html");
        if (html == null) {
            return "<!doctype html><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<body style=\"font-family:sans-serif;padding:24px;color:#352830\">"
                + "页面资源缺失，请重新安装应用。</body>";
        }
        String bootSrc = readAsset("boot.js");
        if (bootSrc == null) bootSrc = "";
        pageCache = PageInjector.inject(html, bootSrc, mirror.readValid());
        // 系统深浅色 / 字体缩放写进 <html> 属性：页面首屏直接按它切令牌（无闪屏），
        // 页面脚本读到后作为「跟随系统」的值，用户手动选择再覆盖。
        String htmlTag = "<html lang=\"zh-CN\" data-theme=\"" + (isNight() ? "dark" : "light") + "\""
            + (isBigFont() ? " data-bigfont" : "") + ">";
        String plainTag = "<html lang=\"zh-CN\">";
        int hi = pageCache.indexOf(plainTag);
        if (hi >= 0) {
            pageCache = pageCache.substring(0, hi) + htmlTag + pageCache.substring(hi + plainTag.length());
        }
        // 沉浸式兜底：WebView 里 env(safe-area-inset-*) 常取不到值，
        // 注入真实系统栏高度到 CSS 变量，页面用 max() 取较大者，避免内容被遮挡。
        String insets = "<style>:root{--sbh:" + systemBarHeight("status_bar_height")
            + "px;--nbh:" + systemBarHeight("navigation_bar_height") + "px}</style>";
        pageCache = pageCache.replaceFirst("</head>", insets + "</head>");
        return pageCache;
    }

    /** 读取系统栏高度（dp，与 CSS 像素一致）作为沉浸式 safe-area 兜底；取不到返回 0。 */
    private int systemBarHeight(String dimenName) {
        int id = getResources().getIdentifier(dimenName, "dimen", "android");
        if (id > 0) {
            try {
                float density = getResources().getDisplayMetrics().density;
                return Math.round(getResources().getDimensionPixelSize(id) / density);
            } catch (Exception ignored) { }
        }
        return 0;
    }

    private String readAsset(String name) {
        InputStream in = null;
        try {
            in = getAssets().open(name);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) bos.write(b, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            Log.e(TAG, "read asset failed", e);
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) { }
        }
    }

    private class Bridge {
        @JavascriptInterface
        public String readMirror() { return mirror.readValid(); }

        @JavascriptInterface
        public void writeMirror(String data) { mirror.write(data); }

        /** 批量检查照片是否仍在系统相册：入参逗号分隔的 MediaStore id，返回仍存在的 id（逗号分隔）。 */
        @JavascriptInterface
        public String existingIds(String csv) { return filterExistingIds(csv); }
    /**
     * 批量人脸检测：入参逗号分隔的照片 id，返回检测到人脸的 id（逗号分隔）。
     * 用系统自带 FaceDetector 离线识别，零依赖不联网；单张失败按「无人脸」处理，
     * 由页面侧缓存结果（gallery.faces），只对新增照片补算。
     */
    @JavascriptInterface
    public String detectFaces(String csv) { return detectFaceIds(csv); }

    private String detectFaceIds(String csv) {
        if (csv == null || csv.isEmpty()) return "";
        String[] ids = csv.split(",");
        StringBuilder out = new StringBuilder();
        ContentResolver cr = getContentResolver();
        for (int i = 0; i < ids.length; i++) {
            long id;
            try { id = Long.parseLong(ids[i].trim()); } catch (Exception e) { continue; }
            if (id <= 0) continue;
            if (bitmapHasFace(cr, id)) out.append(id).append(',');
        }
        int len = out.length();
        if (len > 0 && out.charAt(len - 1) == ',') out.setLength(len - 1);
        return out.toString();
    }

    /** 单张照片人脸检测：解码到约 320px 小图（RGB_565 + 偶数宽度），置信度 0.3 以上算有人脸。 */
    private boolean bitmapHasFace(ContentResolver cr, long imageId) {
        Uri uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, imageId);
        Bitmap bmp = null;
        InputStream in = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            in = cr.openInputStream(uri);
            if (in == null) return false;
            BitmapFactory.decodeStream(in, null, bounds);
            closeQuietly(in);
            in = null;
            int ow = bounds.outWidth, oh = bounds.outHeight;
            if (ow <= 0 || oh <= 0) return false;

            int sample = 1;
            int longSide = Math.max(ow, oh);
            while (longSide / (sample * 2) >= 320) sample *= 2;
            BitmapFactory.Options opt = new BitmapFactory.Options();
            opt.inSampleSize = sample;
            opt.inPreferredConfig = Bitmap.Config.RGB_565;
            in = cr.openInputStream(uri);
            if (in == null) return false;
            bmp = BitmapFactory.decodeStream(in, null, opt);
            closeQuietly(in);
            in = null;
            if (bmp == null) return false;

            // FaceDetector 硬性要求：RGB_565 且宽度为偶数
            if (bmp.getConfig() != Bitmap.Config.RGB_565) {
                Bitmap c = bmp.copy(Bitmap.Config.RGB_565, false);
                bmp.recycle();
                bmp = c;
            }
            int w = bmp.getWidth(), h = bmp.getHeight();
            if (w < 4 || h < 4) return false;
            if (w % 2 != 0) {
                Bitmap c = Bitmap.createScaledBitmap(bmp, w - 1, h, true);
                bmp.recycle();
                bmp = c;
            }

            final int maxFaces = 4;
            FaceDetector.Face[] faces = new FaceDetector.Face[maxFaces];
            FaceDetector fd = new FaceDetector(bmp.getWidth(), bmp.getHeight(), maxFaces);
            int found = fd.findFaces(bmp, faces);
            if (found <= 0) return false;
            double best = 0;
            for (int i = 0; i < found && i < faces.length; i++) {
                if (faces[i] != null) best = Math.max(best, faces[i].confidence());
            }
            return best >= 0.3;
        } catch (Throwable t) {
            Log.w(TAG, "face detect failed: " + imageId);
            return false;
        } finally {
            closeQuietly(in);
            if (bmp != null) bmp.recycle();
        }
    }


        /** 打开系统相册多选照片；结果通过 window.__onPhotosPicked 回传（只回 MediaStore id）。 */
        @JavascriptInterface
        public void pickPhotos() {
            runOnUiThread(new Runnable() {
                @Override public void run() { startPickFlow(); }
            });
        }

        /** 页面主题变化（用户手动切换 / 跟随系统）时同步系统栏图标与窗口底色。 */
        @JavascriptInterface
        public void setTheme(final String theme) {
            final boolean night = "dark".equals(theme);
            runOnUiThread(new Runnable() {
                @Override public void run() { applyChrome(night); }
            });
        }

        /** 导出备份：写到应用外部专属 Download 目录，无需存储权限，系统文件管理器可见。 */
        @JavascriptInterface
        public void saveBackup(final String content) {
            try {
                File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                if (dir == null) dir = getFilesDir();
                if (!dir.exists() && !dir.mkdirs()) Log.w(TAG, "mkdirs download failed");
                String name = "旅行画廊备份-"
                    + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()) + ".json";
                File f = new File(dir, name);
                OutputStreamWriter w = new OutputStreamWriter(
                    new FileOutputStream(f), StandardCharsets.UTF_8);
                w.write(content);
                w.flush();
                w.close();
                final String path = f.getAbsolutePath();
                final String fname = name;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        final String dirPath = new File(path).getParent();
                        // 由用户决定是否跳转，不自动跳；目录打不开时可一键复制路径
                        new AlertDialog.Builder(MainActivity.this)
                            .setTitle("备份已保存")
                            .setMessage(fname + "\n\n目录：" + dirPath)
                            .setPositiveButton("跳转目录", new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface dlg, int which) {
                                    openBackup(path);
                                }
                            })
                            .setNeutralButton("复制目录", new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface dlg, int which) {
                                    copyText(dirPath);
                                    if (Build.VERSION.SDK_INT >= 33) {
                                        // Android 13+ 系统会自带「已复制」提示
                                    } else {
                                        Toast.makeText(MainActivity.this,
                                            "目录路径已复制，可粘贴到文件管理器", Toast.LENGTH_LONG).show();
                                    }
                                }
                            })
                            .setNegativeButton("取消", null)
                            .show();
                    }
                });
            } catch (Exception e) {
                Log.e(TAG, "save backup failed", e);
            }
        }
    }

    private boolean hasImagePermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            return checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES)
                == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
            == PackageManager.PERMISSION_GRANTED;
    }

    private void startPickFlow() {
        if (!hasImagePermission()) {
            pendingPickAfterPerm = true;
            String perm = Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_IMAGES
                : Manifest.permission.READ_EXTERNAL_STORAGE;
            requestPermissions(new String[] { perm }, REQ_PERM);
            return;
        }
        launchPicker();
    }

    private void launchPicker() {
        try {
            Intent i = new Intent(Intent.ACTION_PICK);
            i.setData(MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(i, REQ_PICK);
        } catch (Exception e) {
            Log.e(TAG, "launch picker failed", e);
            notifyPickDenied();
        }
    }

    /** 把选中的 content:// Uri 解析成 MediaStore id 与宽高，回传给页面。 */
    private String buildPickedJson(List<Uri> uris) {
        JSONArray arr = new JSONArray();
        ContentResolver cr = getContentResolver();
        for (int i = 0; i < uris.size(); i++) {
            Uri u = uris.get(i);
            long id;
            try { id = ContentUris.parseId(u); } catch (Exception e) { continue; }
            if (id <= 0) continue;
            int w = 0, h = 0;
            long dt = 0;
            Cursor c = null;
            try {
                Uri item = ContentUris.withAppendedId(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
                c = cr.query(item, new String[] {
                    MediaStore.Images.Media.WIDTH, MediaStore.Images.Media.HEIGHT,
                    MediaStore.Images.Media.DATE_TAKEN
                }, null, null, null);
                if (c != null && c.moveToFirst()) {
                    w = c.getInt(0);
                    h = c.getInt(1);
                    dt = c.isNull(2) ? 0 : c.getLong(2);
                }
            } catch (Exception ignored) {
            } finally {
                if (c != null) try { c.close(); } catch (Exception ignored) { }
            }
            try {
                JSONObject o = new JSONObject();
                o.put("id", id);
                o.put("dt", dt);
                o.put("w", w);
                o.put("h", h);
                arr.put(o);
            } catch (Exception ignored) { }
        }
        return arr.toString();
    }

    private void deliverPicked(final String json) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (web != null) {
                    web.evaluateJavascript(
                        "window.__onPhotosPicked&&window.__onPhotosPicked(" + json + ")", null);
                }
            }
        });
    }

    private void notifyPickDenied() {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (web != null) {
                    web.evaluateJavascript(
                        "window.__onPickDenied&&window.__onPickDenied()", null);
                }
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        if (requestCode == REQ_PERM) {
            if (pendingPickAfterPerm) {
                pendingPickAfterPerm = false;
                if (hasImagePermission()) launchPicker();
                else notifyPickDenied();
            }
            return;
        }
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    /** 复制文本到系统剪贴板（导出弹窗的一键复制路径）。 */
    private void copyText(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("text", text));
    }

    /**
     * 跳转查看刚导出的备份。优先让系统文件管理器打开所在目录；
     * 部分系统版本禁止浏览 Android/data（目录打不开）时，退而直接打开备份文件本身。
     */
    private void openBackup(String path) {
        // 1) 尝试打开备份所在目录
        try {
            String docId = "primary:Android/data/" + getPackageName() + "/files/Download";
            Uri dir = DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents", docId);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(dir, DocumentsContract.Document.MIME_TYPE_DIR);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
            return;
        } catch (Exception ignored) { }
        // 2) 目录打不开：通过自有 Provider 直接打开备份文件
        try {
            Uri u = new Uri.Builder()
                .scheme("content").authority("com.xinle.gallery.backup")
                .appendPath("files").appendPath(new File(path).getName()).build();
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(u, "application/json");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
            return;
        } catch (Exception ignored) { }
        // 3) 都不行：提示手动查找
        Toast.makeText(this, "无法打开，请在文件管理器中查看：" + path, Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_FILE && fileCallback != null) {
            Uri[] results = null;
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                results = new Uri[] { data.getData() };
            }
            fileCallback.onReceiveValue(results);
            fileCallback = null;
            return;
        }
        if (requestCode == REQ_PICK) {
            List<Uri> uris = new ArrayList<Uri>();
            if (resultCode == RESULT_OK && data != null) {
                ClipData clip = data.getClipData();
                if (clip != null) {
                    for (int i = 0; i < clip.getItemCount(); i++) {
                        ClipData.Item it = clip.getItemAt(i);
                        Uri u = it == null ? null : it.getUri();
                        if (u != null) uris.add(u);
                    }
                } else if (data.getData() != null) {
                    uris.add(data.getData());
                }
            }
            deliverPicked(buildPickedJson(uris));
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    /**
     * 系统深浅色 / 字体缩放切换（Activity 声明了 uiMode 的 configChanges，不会重建）：
     * 把新的系统值交给页面，页面按自己的偏好重算令牌并回写系统栏外观。
     */
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (web == null) return;
        boolean night = (newConfig.uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
        boolean big = newConfig.fontScale >= BIGFONT_SCALE;
        web.evaluateJavascript("window.__dsApplySystem&&window.__dsApplySystem('"
            + (night ? "dark" : "light") + "'," + big + ")", null);
    }

    @Override
    public void onBackPressed() {
        if (web == null) { exitApp(); return; }
        if (backPending) return;
        backPending = true;
        // 唯一返回入口：window.dsBack()（见 soft-card-design-system / references/android.md › 返回键约定）
        web.evaluateJavascript(
            "(function(){try{return window.dsBack?String(window.dsBack()):'false';}catch(e){return 'false';}})()",
            new ValueCallback<String>() {
                @Override public void onReceiveValue(String value) {
                    backPending = false;
                    boolean handled = "true".equals(value) || "\"true\"".equals(value);
                    if (handled) return;
                    if (web != null && web.canGoBack()) web.goBack();
                    else exitApp();
                }
            });
    }

    /** 逐级返回都未消费时才退出 App。 */
    private void exitApp() {
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.stopLoading();
            if (web.getParent() instanceof android.view.ViewGroup) {
                ((android.view.ViewGroup) web.getParent()).removeView(web);
            }
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
