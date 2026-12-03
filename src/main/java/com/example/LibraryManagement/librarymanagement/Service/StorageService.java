package com.example.LibraryManagement.librarymanagement.Service;

import java.util.UUID;

import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import com.example.LibraryManagement.librarymanagement.exception.InternalServerException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

@Slf4j
@Service
@RequiredArgsConstructor
public class StorageService {

    private static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;

    private final S3Client s3Client;

    @Value("${aws.s3.bucket}")
    private String bucketName;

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
