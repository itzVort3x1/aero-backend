package com.aero.media;

import java.time.Duration;

/**
 * Storage port for pre-signed object upload and download URLs (Cloudflare R2, AWS S3, MinIO, etc.).
 */
public interface MediaStoragePort {
    boolean isConfigured();
    String presignUpload(String objectKey, String contentType, Duration ttl);
    String presignDownload(String objectKey, Duration ttl);
}
