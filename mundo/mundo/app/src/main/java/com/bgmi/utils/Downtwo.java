package com.bgmi.utils;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.AsyncTask;
import android.util.Log;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Scanner;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class Downtwo extends AsyncTask<String, Integer, String> {

    private static final String TAG = "Downtwo";

    // Native URLs
    public static native String Version();
    public static native String Link();

    public interface Callback {
        void onComplete(boolean success);
    }

    public interface ProgressListener {
        void onProgress(int percent);
    }

    private final Context context;
    private final Callback callback;
    private ProgressListener progressListener;

    private static final String PREF_NAME = "com.bgmi.download";
    private static final String PREF_VERSION_KEY = "version";
    private static final String ZIP_NAME = "libbgmi.zip";
    private static final String SO_NAME = "libbgmi.so";

    public Downtwo(Context context) {
        this(context, null);
    }

    public Downtwo(Context context, Callback callback) {
        this.context = context;
        this.callback = callback;
    }

    public void setProgressListener(ProgressListener listener) {
        this.progressListener = listener;
    }

    @Override
    protected String doInBackground(String... params) {
        try {
            // 1. Fetch Server Version
            String serverVersion = getServerVersion();
            if (serverVersion == null) {
                Log.e(TAG, "Could not fetch version, continuing to app.");
                return null; 
            }

            SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            String localVersion = prefs.getString(PREF_VERSION_KEY, "0");

            // 2. Check if update is needed
            if (serverVersion.equals(localVersion)) {
                Log.d(TAG, "Already latest version.");
                return null;
            }

            // 3. Update Required: Clean old files in the 'loader' directory
            Log.d(TAG, "New version detected. Cleaning old files...");
            deleteExistingFiles(context.getFilesDir());

            // 4. Download and Extract
            String err = downloadAndExtract(getDownloadLink());
            if (err != null) {
                Log.e(TAG, "Download failed: " + err + ". Proceeding anyway.");
                return null; 
            }

            // 5. Save new version on success
            prefs.edit().putString(PREF_VERSION_KEY, serverVersion).apply();
            return null;

        } catch (Exception e) {
            Log.e(TAG, "Background error: " + e.getMessage());
            return null; 
        }
    }

    @Override
    protected void onPostExecute(String result) {
        if (callback != null) {
            callback.onComplete(true);
        }
    }

    private void deleteExistingFiles(File dir) {
        if (dir == null || !dir.exists()) return;

        // Clean base ZIP
        File zipFile = new File(dir, ZIP_NAME);
        if (zipFile.exists()) zipFile.delete();

        // Clean the 'loader' directory specifically
        File loaderDir = new File(dir, "loader");
        if (loaderDir.exists()) {
            File foundSo = findLib(loaderDir, SO_NAME);
            if (foundSo != null && foundSo.exists()) {
                foundSo.delete();
                Log.d(TAG, "Deleted old libbgmi.so from loader.");
            }
        }
    }

    private String downloadAndExtract(String urlString) {
        HttpURLConnection con = null;
        try {
            if (urlString == null || urlString.trim().isEmpty()) {
                return "Download URL is empty";
            }
            URL url = new URL(urlString);
            con = (HttpURLConnection) url.openConnection();
            con.setConnectTimeout(10000);
            con.connect();

            if (con.getResponseCode() != HttpURLConnection.HTTP_OK) {
                return "HTTP Error: " + con.getResponseCode();
            }

            int total = con.getContentLength();
            int done = 0;

            File zipFile = new File(context.getFilesDir(), ZIP_NAME);
            byte[] buf = new byte[8192];
            int len;

            try (InputStream in = con.getInputStream();
                 FileOutputStream out = new FileOutputStream(zipFile)) {
                while ((len = in.read(buf)) != -1) {
                    out.write(buf, 0, len);
                    done += len;
                    if (total > 0 && progressListener != null) {
                        progressListener.onProgress((int) ((done * 100L) / total));
                    }
                }
            }

            // FIXED: Create 'loader' sub-directory and extract there
            File targetDir = new File(context.getFilesDir(), "loader");
            if (!targetDir.exists() && !targetDir.mkdirs()) {
                return "Unable to create loader directory";
            }

            unzip(zipFile, targetDir);
            zipFile.delete();

            // FIXED: Verify extracted file exists in 'loader'
            File so = findLib(targetDir, SO_NAME);
            if (so == null) {
                return "Library file not found in loader after extraction.";
            }

            return null; 

        } catch (Exception e) {
            return e.getMessage();
        } finally {
            if (con != null) con.disconnect();
        }
    }

    private void unzip(File zipFile, File targetDir) throws Exception {
        String targetPath = targetDir.getCanonicalPath() + File.separator;
        byte[] buffer = new byte[8192];

        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                File outFile = new File(targetDir, entry.getName());
                String outPath = outFile.getCanonicalPath();
                if (!outPath.startsWith(targetPath)) {
                    throw new SecurityException(String.format(Locale.US, "Blocked unsafe zip entry: %s", entry.getName()));
                }

                if (entry.isDirectory()) {
                    if (!outFile.exists() && !outFile.mkdirs()) {
                        throw new IllegalStateException("Unable to create directory: " + outFile.getAbsolutePath());
                    }
                } else {
                    File parent = outFile.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        throw new IllegalStateException("Unable to create directory: " + parent.getAbsolutePath());
                    }

                    try (FileOutputStream fos = new FileOutputStream(outFile)) {
                        int count;
                        while ((count = zis.read(buffer)) != -1) {
                            fos.write(buffer, 0, count);
                        }
                    }
                }
                zis.closeEntry();
            }
        }
    }

    private File findLib(File dir, String name) {
        if (dir == null || !dir.exists()) return null;

        File[] files = dir.listFiles();
        if (files == null) return null;

        for (File f : files) {
            if (f.isDirectory()) {
                File r = findLib(f, name);
                if (r != null) return r;
            } else if (f.getName().equals(name)) {
                return f;
            }
        }
        return null;
    }

    private String getDownloadLink() {
        try {
            return Link();
        } catch (UnsatisfiedLinkError error) {
            return null;
        }
    }

    private String getVersionLink() {
        try {
            return Version();
        } catch (UnsatisfiedLinkError error) {
            return null;
        }
    }

    private String getServerVersion() {
        HttpURLConnection con = null;
        try {
            String versionUrl = getVersionLink();
            if (versionUrl == null || versionUrl.trim().isEmpty()) {
                return null;
            }
            URL url = new URL(versionUrl);
            con = (HttpURLConnection) url.openConnection();
            con.setConnectTimeout(5000);
            con.connect();

            Scanner sc = new Scanner(con.getInputStream());
            if (sc.hasNextLine()) {
                String v = sc.nextLine().trim();
                sc.close();
                return v;
            }
            sc.close();
            return null;
        } catch (Exception e) {
            return null;
        } finally {
            if (con != null) con.disconnect();
        }
    }
}
