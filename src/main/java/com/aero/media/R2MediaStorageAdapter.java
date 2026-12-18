package com.aero.media;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.time.Duration;

@Component
public class R2MediaStorageAdapter implements MediaStoragePort {

    private final S3Presigner presigner;
    private final String bucket;

    public R2MediaStorageAdapter(
            ObjectProvider<S3Presigner> presignerProvider,
            @Value("${app.storage.r2-bucket:aero-media}") String bucket) {
        this.presigner = presignerProvider.getIfAvailable();
        this.bucket = bucket;
    }

    @Override
    public boolean isConfigured() {
        return presigner != null;
    }

    @Override
    public String presignUpload(String objectKey, String contentType, Duration ttl) {
        if (presigner == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Object storage is not configured");
        }
        PutObjectRequest putReq = PutObjectRequest.builder()
                .bucket(bucket)
                .key(objectKey)
                .contentType(contentType)
                .build();
        return presigner.presignPutObject(PutObjectPresignRequest.builder()
                .signatureDuration(ttl)
                .putObjectRequest(putReq)
                .build()).url().toString();
    }

    @Override
    public String presignDownload(String objectKey, Duration ttl) {
        if (presigner == null) {
            return null;
        }
        GetObjectRequest getReq = GetObjectRequest.builder()
                .bucket(bucket)
                .key(objectKey)
                .build();
        return presigner.presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(ttl)
                .getObjectRequest(getReq)
                .build()).url().toString();
    }
}
