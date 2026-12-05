package com.example.LibraryManagement.librarymanagement.Service;

import java.time.Duration;
import java.util.UUID;

import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import com.example.LibraryManagement.librarymanagement.exception.InternalServerException;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

@Slf4j
@Service
@RequiredArgsConstructor
public class StorageService {

    private static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;

    // AWS refuses SigV4 links that live longer than 7 days.
    private static final Duration MAX_SIGNED_URL_DURATION = Duration.ofDays(7);

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;

    @Value("${aws.s3.bucket}")
    private String bucketName;

    @Value("${aws.s3.signed-url-duration:PT12H}")
    private Duration signedUrlDuration = Duration.ofHours(12);

    @PostConstruct
    void checkSignedUrlDuration() {
        if (signedUrlDuration.isNegative() || signedUrlDuration.isZero()
                || signedUrlDuration.compareTo(MAX_SIGNED_URL_DURATION) > 0) {
            throw new IllegalStateException(
                    "aws.s3.signed-url-duration must be more than 0 and at most 7 days, got " + signedUrlDuration);
        }
    }

    public String uploadAvatar(MultipartFile file, UUID userId) {
        return upload(file, "avatars/", userId);
    }

    public String uploadCategoryPhoto(MultipartFile file, Long categoryId) {
        return upload(file, "categories/", categoryId);
    }

    public String uploadCoverPhoto(MultipartFile file, Long bookId) {
        return upload(file, "books/", bookId);
    }

    /**
     * Deletes a photo. Accepts either the full URL we stored in the database
     * (https://bucket.s3.region.amazonaws.com/avatars/1_123.jpg) or a raw key (avatars/1_123.jpg).
     * A failure is logged but never breaks the calling request (the DB change matters more).
     */
    public void deletePhoto(String urlOrKey) {
        if (urlOrKey == null || urlOrKey.isBlank()) {
            return;
        }
        String key = toKey(urlOrKey);
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(bucketName)
                    .key(key)
                    .build());
        } catch (Exception e) {
            log.warn("Could not delete S3 object '{}' from bucket '{}'", key, bucketName, e);
        }
    }

    /**
     * The bucket is private, so the plain URL we store gets 403 in a browser. This turns a stored
     * photo URL (or raw key) of our bucket into a pre-signed GET link that works for
     * aws.s3.signed-url-duration. Anything else (empty, or a link to some other site) is returned
     * unchanged. If signing fails the stored value is returned, so a response never breaks over an image.
     */
    public String signedUrl(String stored) {
        if (stored == null || stored.isBlank()) {
            return null;
        }
        if (bucketName == null || bucketName.isBlank() || !isOurObject(stored)) {
            return stored;
        }
        String key = toKey(stored);
        if (key.isBlank()) {
            return stored;
        }
        try {
            return s3Presigner.presignGetObject(p -> p
                            .signatureDuration(signedUrlDuration)
                            .getObjectRequest(g -> g.bucket(bucketName).key(key)))
                    .url()
                    .toString();
        } catch (Exception e) {
            log.warn("Could not sign S3 link for key '{}' in bucket '{}'", key, bucketName, e);
            return stored;
        }
    }

    // True for a raw key, or an http(s) URL that points at our bucket (virtual-hosted or path-style).
    private boolean isOurObject(String urlOrKey) {
        if (!urlOrKey.startsWith("http://") && !urlOrKey.startsWith("https://")) {
            return true;
        }
        URI uri;
        try {
            uri = URI.create(urlOrKey);
        } catch (IllegalArgumentException e) {
            return false;
        }
        String host = uri.getHost();
        if (host == null || !host.toLowerCase().endsWith(".amazonaws.com")) {
            return false;
        }
        host = host.toLowerCase();
        String bucket = bucketName.toLowerCase();
        // https://<bucket>.s3.<region>.amazonaws.com/<key>
        if (host.startsWith(bucket + ".s3.") || host.startsWith(bucket + ".s3-")) {
            return true;
        }
        // https://s3.<region>.amazonaws.com/<bucket>/<key>
        String path = uri.getRawPath();
        return (host.startsWith("s3.") || host.startsWith("s3-"))
                && path != null && path.startsWith("/" + bucketName + "/");
    }

    private String upload(MultipartFile file, String folder, Object ownerId) {

        validateImage(file);

        String originalName = file.getOriginalFilename();
        String extension = (originalName != null && originalName.contains("."))
                ? originalName.substring(originalName.lastIndexOf('.')).toLowerCase()
                : "";

        String key = folder + ownerId + "_" + System.currentTimeMillis() + extension;

        try {
            PutObjectRequest request = PutObjectRequest.builder()
                    .bucket(bucketName)
                    .key(key)
                    .contentType(file.getContentType())
                    .build();

            s3Client.putObject(request,
                    RequestBody.fromInputStream(file.getInputStream(), file.getSize()));

            return s3Client.utilities().getUrl(b -> b.bucket(bucketName).key(key)).toString();

        } catch (Exception e) {
            log.error("Image upload to S3 failed for key '{}'", key, e);
            throw new InternalServerException("Image upload failed, please try again later.");
        }
    }

    // Turns a stored S3 URL back into the object key.
    String toKey(String urlOrKey) {
        if (!urlOrKey.startsWith("http://") && !urlOrKey.startsWith("https://")) {
            return urlOrKey;
        }
        String path = URI.create(urlOrKey).getRawPath();          // "/avatars/1_123.jpg" or "/bucket/avatars/1_123.jpg"
        path = URLDecoder.decode(path, StandardCharsets.UTF_8);
        if (path.startsWith("/")) {
            path = path.substring(1);
        }
        // path-style URL: https://s3.region.amazonaws.com/<bucket>/<key>
        if (path.startsWith(bucketName + "/")) {
            path = path.substring(bucketName.length() + 1);
        }
        return path;
    }

    private void validateImage(MultipartFile file) {
        if (file == null || file.isEmpty())
            throw new BadRequestException("Empty file not allowed");

        if (file.getSize() > MAX_IMAGE_BYTES)
            throw new BadRequestException("File too large (max 10MB)");

        String contentType = file.getContentType();
        if (contentType == null || !contentType.startsWith("image/"))
            throw new BadRequestException("Only image upload allowed");
    }
}
