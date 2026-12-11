package gregtech.client.utils.image;

import gregtech.api.util.GTLog;
import gregtech.client.renderer.texture.picture.AnimatedPictureTexture;
import gregtech.client.renderer.texture.picture.OrdinaryTexture;
import gregtech.client.renderer.texture.picture.PictureTexture;
import gregtech.client.renderer.texture.picture.VideoTexture;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.net.URLConnection;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import javax.imageio.ImageIO;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.apache.commons.compress.utils.IOUtils;
import org.apache.logging.log4j.Logger;

@SideOnly(Side.CLIENT)
public class DownloadThread extends Thread {

    public static final Logger LOGGER = GTLog.logger;

    public static final TextureCache TEXTURE_CACHE = new TextureCache();
    /** HTTP dates; immutable, so the download threads can share it. */
    private static final DateTimeFormatter HTTP_DATE = DateTimeFormatter.RFC_1123_DATE_TIME;

    public static final Object LOCK = new Object();
    public static final int MAXIMUM_ACTIVE_DOWNLOADS = 5;

    public static int activeDownloads = 0;

    public static HashMap<String, PictureTexture> loadedImages = new HashMap<>();
    public static Set<String> loadingImages = new HashSet<>();

    private final String url;

    // written by the download thread, read by the render thread
    private volatile ProcessedImageData processedImage;
    private volatile String error;
    private volatile boolean complete;
    private volatile boolean isVideo;

    public DownloadThread(String url) {
        this.url = url;
        synchronized (DownloadThread.LOCK) {
            DownloadThread.loadingImages.add(url);
            DownloadThread.activeDownloads++;
        }
        setName("OPF Download \"" + url + "\"");
        setDaemon(true);
        start();
    }

    public boolean hasFinished() {
        return complete;
    }

    public boolean hasFailed() {
        return hasFinished() && error != null;
    }

    public boolean isVideo() {
        return isVideo;
    }

    public String getError() {
        return error;
    }

    @Override
    public void run() {
        Exception exception = null;
        try {
            byte[] data = load(url);
            String type = ImageUtils.readType(data);
            ByteArrayInputStream in = null;
            try {
                in = new ByteArrayInputStream(data);
                if (type.equalsIgnoreCase("gif")) {
                    GifDecoder gif = new GifDecoder();
                    int status = gif.read(in);
                    if (status == GifDecoder.STATUS_OK) {
                        processedImage = new ProcessedImageData(gif);
                    } else {
                        LOGGER.error("Failed to read gif: {}", status);
                    }
                } else {
                    try {
                        BufferedImage image = ImageIO.read(in);
                        if (image != null) {
                            processedImage = new ProcessedImageData(image);
                        }
                    } catch (IOException e1) {
                        exception = e1;
                        LOGGER.error("Failed to parse BufferedImage from stream", e1);
                    }
                }
            } finally {
                IOUtils.closeQuietly(in);
            }
        } catch (FoundVideoException e) {
            isVideo = true;
        } catch (Exception e) {
            exception = e;
            LOGGER.error("An exception occurred while loading OPFrame image", e);
        }
        if (!isVideo && processedImage == null) {
            if (exception == null) error = "download.exception.gif";
            else if (exception.getMessage() == null) error = "download.exception.invalid";
            else if (exception.getMessage().startsWith("Server returned HTTP response code: 403"))
                error = "download.exception.forbidden";
            else if (exception.getMessage().startsWith("Server returned HTTP response code: 404"))
                error = "download.exception.notfound";
            else error = "download.exception.invalid";
            TEXTURE_CACHE.deleteEntry(url);
        }
        complete = true;

        synchronized (DownloadThread.LOCK) {
            DownloadThread.loadingImages.remove(url);
            DownloadThread.activeDownloads--;
        }
    }

    public static byte[] load(String url) throws IOException, FoundVideoException {
        TextureCache.CacheEntry entry = TEXTURE_CACHE.getEntry(url);
        long requestTime = System.currentTimeMillis();
        // the address comes from another player's monitor: web images outside the player's own network only,
        // bounded in time and size, and each redirect checked again
        URL address = new URL(url);
        URLConnection connection;
        int responseCode = -1;
        for (int redirects = 0; ; redirects++) {
            checkAddress(address);
            connection = address.openConnection();
            connection.setConnectTimeout(TIMEOUT_MILLIS);
            connection.setReadTimeout(TIMEOUT_MILLIS);
            connection.addRequestProperty(
                    "User-Agent", "Mozilla/5.0 (Windows NT 6.1; WOW64; rv:25.0) Gecko/20100101 Firefox/25.0");
            if (!(connection instanceof HttpURLConnection httpConnection)) break;
            httpConnection.setInstanceFollowRedirects(false);
            if (entry != null) {
                if (entry.getEtag() != null) {
                    httpConnection.setRequestProperty("If-None-Match", entry.getEtag());
                } else if (entry.getTime() != -1) {
                    httpConnection.setRequestProperty(
                            "If-Modified-Since",
                            HTTP_DATE.format(
                                    Instant.ofEpochMilli(entry.getTime()).atZone(ZoneOffset.UTC)));
                }
            }
            responseCode = httpConnection.getResponseCode();
            if (responseCode < 300 || responseCode >= 400 || responseCode == HttpURLConnection.HTTP_NOT_MODIFIED) {
                break;
            }
            String location = httpConnection.getHeaderField("Location");
            httpConnection.disconnect();
            if (location == null || redirects >= MAX_REDIRECTS) {
                throw new IOException("Too many or empty redirects for " + url);
            }
            address = new URL(address, location);
        }
        InputStream in = null;
        try {
            in = connection.getInputStream();
            // a 304 carries no body and often no content type: serve the cached copy first
            if (entry != null && responseCode == HttpURLConnection.HTTP_NOT_MODIFIED) {
                File file = entry.getFile();
                if (file.exists()) {
                    try (FileInputStream fileStream = new FileInputStream(file)) {
                        return IOUtils.toByteArray(fileStream);
                    }
                }
            }
            String contentType = connection.getContentType();
            if (contentType == null) throw new IOException("No content type for " + url);
            if (!contentType.startsWith("image")) throw new FoundVideoException();
            if (connection.getContentLengthLong() > MAX_DOWNLOAD_BYTES) {
                throw new IOException("Image larger than " + MAX_DOWNLOAD_BYTES + " bytes: " + url);
            }
            String etag = connection.getHeaderField("ETag");
            long lastModifiedTimestamp;
            long expireTimestamp = -1;
            // max-age is a Cache-Control directive, not a header of its own
            String cacheControl = connection.getHeaderField("Cache-Control");
            if (cacheControl != null) {
                for (String directive : cacheControl.split(",")) {
                    directive = directive.trim();
                    if (directive.regionMatches(true, 0, "max-age=", 0, 8)) {
                        try {
                            expireTimestamp = requestTime
                                    + Long.parseLong(directive.substring(8).trim()) * 1000;
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
            }
            String expires = connection.getHeaderField("Expires");
            if (expires != null && !expires.isEmpty()) {
                try {
                    expireTimestamp = parseHttpDate(expires);
                } catch (DateTimeParseException ignored) {
                }
            }
            String lastModified = connection.getHeaderField("Last-Modified");
            if (lastModified != null && !lastModified.isEmpty()) {
                try {
                    lastModifiedTimestamp = parseHttpDate(lastModified);
                } catch (DateTimeParseException e) {
                    lastModifiedTimestamp = requestTime;
                }
            } else {
                lastModifiedTimestamp = requestTime;
            }
            if (entry != null) {
                if (etag != null && !etag.isEmpty()) {
                    entry.setEtag(etag);
                }
                entry.setTime(lastModifiedTimestamp);
            }
            byte[] data = readBounded(in, url);
            TEXTURE_CACHE.save(url, etag, lastModifiedTimestamp, expireTimestamp, data);
            return data;
        } finally {
            IOUtils.closeQuietly(in);
        }
    }

    /** Refuses an address that is not http or https, or whose host is inside the player's own network. */
    private static void checkAddress(URL address) throws IOException {
        String protocol = address.getProtocol();
        if (!"http".equalsIgnoreCase(protocol) && !"https".equalsIgnoreCase(protocol)) {
            throw new IOException("Only http and https images can be loaded: " + address);
        }
        String host = address.getHost();
        if (host == null || host.isEmpty()) throw new IOException("No host in " + address);
        for (InetAddress inetAddress : InetAddress.getAllByName(host)) {
            if (!ImageUtils.isPublicAddress(inetAddress)) {
                throw new IOException("Images are not loaded from local or private addresses: " + address);
            }
        }
    }

    private static long parseHttpDate(String date) {
        return ZonedDateTime.parse(date.trim(), HTTP_DATE).toInstant().toEpochMilli();
    }

    private static final int TIMEOUT_MILLIS = 10_000;
    private static final int MAX_REDIRECTS = 5;
    private static final int MAX_DOWNLOAD_BYTES = 16 * 1024 * 1024;

    /** Read the whole stream, failing once it passes {@link #MAX_DOWNLOAD_BYTES}. */
    private static byte[] readBounded(InputStream in, String url) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) != -1) {
            if (out.size() + read > MAX_DOWNLOAD_BYTES) {
                throw new IOException("Image larger than " + MAX_DOWNLOAD_BYTES + " bytes: " + url);
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    public static PictureTexture loadImage(DownloadThread thread) {
        PictureTexture texture = null;

        if (!thread.hasFailed()) {
            if (thread.isVideo()) texture = new VideoTexture(thread.url);
            else if (thread.processedImage.isAnimated()) texture = new AnimatedPictureTexture(thread.processedImage);
            else texture = new OrdinaryTexture(thread.processedImage);
        }
        if (texture != null)
            synchronized (LOCK) {
                loadedImages.put(thread.url, texture);
            }
        return texture;
    }

    public static class FoundVideoException extends Exception {}
}
