package com.tlph10cu.destekasistani;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.getcapacitor.BridgeActivity;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

public class MainActivity extends BridgeActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (this.bridge != null && this.bridge.getWebView() != null) {
            this.bridge.getWebView().addJavascriptInterface(new NativePdfBridge(), "Tlph10cuNative");
        }
    }

    public class NativePdfBridge {

        private String sanitizeName(String filename) {
            if (filename == null || filename.trim().isEmpty()) {
                return "Tlph10cu_Ikinci_El_Belgesi.pdf";
            }
            String clean = filename.replaceAll("[^a-zA-Z0-9._-]", "_");
            if (!clean.toLowerCase().endsWith(".pdf")) {
                clean = clean + ".pdf";
            }
            return clean;
        }

        private byte[] decodeBase64(String base64) {
            String raw = base64;
            if (raw != null && raw.contains(",")) {
                raw = raw.substring(raw.indexOf(",") + 1);
            }
            return Base64.decode(raw, Base64.DEFAULT);
        }

        private void showToast(final String msg) {
            runOnUiThread(() -> Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show());
        }

        @JavascriptInterface
        public String savePdf(String base64Data, String filename) {
            String safeName = sanitizeName(filename);
            try {
                byte[] pdfBytes = decodeBase64(base64Data);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Downloads.DISPLAY_NAME, safeName);
                    values.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
                    values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    if (uri == null) {
                        throw new Exception("Dosya oluşturulamadı.");
                    }
                    try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                        if (out == null) throw new Exception("Çıkış akışı açılamadı.");
                        out.write(pdfBytes);
                        out.flush();
                    }
                } else {
                    File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                    if (!downloads.exists()) downloads.mkdirs();
                    File outFile = new File(downloads, safeName);
                    try (FileOutputStream fos = new FileOutputStream(outFile)) {
                        fos.write(pdfBytes);
                        fos.flush();
                    }
                }
                String msg = "PDF İndirilenler klasörüne kaydedildi: " + safeName;
                showToast(msg);
                return msg;
            } catch (Exception e) {
                String err = "PDF kaydedilemedi: " + e.getMessage();
                showToast(err);
                return err;
            }
        }

        @JavascriptInterface
        public String sharePdf(String base64Data, String filename) {
            final String safeName = sanitizeName(filename);
            try {
                byte[] pdfBytes = decodeBase64(base64Data);
                final File cacheFile = new File(getCacheDir(), safeName);
                try (FileOutputStream fos = new FileOutputStream(cacheFile)) {
                    fos.write(pdfBytes);
                    fos.flush();
                }
                final Uri contentUri = FileProvider.getUriForFile(
                        MainActivity.this,
                        getPackageName() + ".fileprovider",
                        cacheFile
                );
                runOnUiThread(() -> {
                    Intent shareIntent = new Intent(Intent.ACTION_SEND);
                    shareIntent.setType("application/pdf");
                    shareIntent.putExtra(Intent.EXTRA_STREAM, contentUri);
                    shareIntent.putExtra(Intent.EXTRA_SUBJECT, safeName);
                    shareIntent.putExtra(Intent.EXTRA_TEXT, "Tlph10cu İkinci El Alım/Satım Belgesi");
                    shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    Intent chooser = Intent.createChooser(shareIntent, "PDF Belgesini Paylaş");
                    chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(chooser);
                });
                return "Android paylaşım menüsü açıldı.";
            } catch (Exception e) {
                String err = "PDF paylaşılamadı: " + e.getMessage();
                showToast(err);
                return err;
            }
        }

        @JavascriptInterface
        public String printPdf(String base64Data, String filename) {
            final String safeName = sanitizeName(filename);
            try {
                byte[] pdfBytes = decodeBase64(base64Data);
                final File cacheFile = new File(getCacheDir(), safeName);
                try (FileOutputStream fos = new FileOutputStream(cacheFile)) {
                    fos.write(pdfBytes);
                    fos.flush();
                }
                runOnUiThread(() -> {
                    PrintManager printManager = (PrintManager) getSystemService(Context.PRINT_SERVICE);
                    if (printManager == null) {
                        showToast("Bu cihazda yazdırma servisi bulunamadı.");
                        return;
                    }
                    PrintDocumentAdapter adapter = new PrintDocumentAdapter() {
                        @Override
                        public void onLayout(PrintAttributes oldAttributes,
                                             PrintAttributes newAttributes,
                                             CancellationSignal cancellationSignal,
                                             LayoutResultCallback callback,
                                             Bundle extras) {
                            if (cancellationSignal.isCanceled()) {
                                callback.onLayoutCancelled();
                                return;
                            }
                            PrintDocumentInfo info = new PrintDocumentInfo.Builder(safeName)
                                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                                    .build();
                            callback.onLayoutFinished(info, true);
                        }

                        @Override
                        public void onWrite(PageRange[] pages,
                                            ParcelFileDescriptor destination,
                                            CancellationSignal cancellationSignal,
                                            WriteResultCallback callback) {
                            try (InputStream in = new FileInputStream(cacheFile);
                                 OutputStream out = new FileOutputStream(destination.getFileDescriptor())) {
                                byte[] buf = new byte[8192];
                                int len;
                                while ((len = in.read(buf)) > 0) {
                                    if (cancellationSignal.isCanceled()) {
                                        callback.onWriteCancelled();
                                        return;
                                    }
                                    out.write(buf, 0, len);
                                }
                                callback.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
                            } catch (Exception ex) {
                                callback.onWriteFailed(ex.getMessage());
                            }
                        }
                    };
                    PrintAttributes attrs = new PrintAttributes.Builder()
                            .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                            .build();
                    printManager.print(safeName, adapter, attrs);
                });
                return "A4 PDF yazdırma servisi açıldı.";
            } catch (Exception e) {
                String err = "Yazdırma başlatılamadı: " + e.getMessage();
                showToast(err);
                return err;
            }
        }
    }
}
