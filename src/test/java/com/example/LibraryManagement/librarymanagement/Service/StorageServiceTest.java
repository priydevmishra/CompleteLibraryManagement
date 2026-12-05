package com.example.LibraryManagement.librarymanagement.Service;

import java.time.Duration;
import java.util.UUID;

import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StorageServiceTest {

    private static final String BUCKET = "my-test-bucket";

    @Mock private S3Client s3Client;

    // A real presigner: signing is done locally with these fake keys, no call goes to AWS.
    private final S3Presigner presigner = S3Presigner.builder()
            .region(Region.AP_SOUTH_1)
            .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("AKIATESTKEY", "test-secret")))
            .build();

    private StorageService storage;

    @BeforeEach
    void setUp() {
        storage = new StorageService(s3Client, presigner);
        ReflectionTestUtils.setField(storage, "bucketName", BUCKET);
    }

    // ---------------------------- signed links ----------------------------

    @Test
    void storedUrlOfOurBucketBecomesASignedLinkForTheSameObject() {
        String signed = storage.signedUrl("https://" + BUCKET + ".s3.ap-south-1.amazonaws.com/books/3_1700000000000.jpg");

        assertThat(signed)
                .startsWith("https://" + BUCKET + ".s3.ap-south-1.amazonaws.com/books/3_1700000000000.jpg?")
                .contains("X-Amz-Signature=")
                .contains("X-Amz-Expires=43200"); // 12 hours by default
        verifyNoInteractions(s3Client);
    }

    @Test
    void pathStyleUrlsAndRawKeysAreSignedToo() {
        assertThat(storage.signedUrl("https://s3.ap-south-1.amazonaws.com/" + BUCKET + "/avatars/7_1.png"))
                .contains("avatars/7_1.png").contains("X-Amz-Signature=");
        assertThat(storage.signedUrl("categories/2_1.png"))
                .contains("categories/2_1.png").contains("X-Amz-Signature=");
    }

    @Test
    void signedLinkLivesForTheConfiguredDuration() {
        ReflectionTestUtils.setField(storage, "signedUrlDuration", Duration.ofMinutes(30));
        assertThat(storage.signedUrl("books/1.jpg")).contains("X-Amz-Expires=1800");
    }

    @Test
    void emptyAndForeignLinksAreNotSigned() {
        assertThat(storage.signedUrl(null)).isNull();
        assertThat(storage.signedUrl("  ")).isNull();
        // a cover pasted from another site, or another bucket, is passed through untouched
        assertThat(storage.signedUrl("https://covers.example.org/b/123.jpg")).isEqualTo("https://covers.example.org/b/123.jpg");
        String otherBucket = "https://someone-else.s3.ap-south-1.amazonaws.com/books/1.jpg";
        assertThat(storage.signedUrl(otherBucket)).isEqualTo(otherBucket);
    }

    @Test
    void signingFailureFallsBackToTheStoredUrl() {
        S3Presigner broken = mock(S3Presigner.class);
        when(broken.presignGetObject(any(java.util.function.Consumer.class))).thenThrow(new RuntimeException("no credentials"));
        StorageService withBroken = new StorageService(s3Client, broken);
        ReflectionTestUtils.setField(withBroken, "bucketName", BUCKET);

        String stored = "https://" + BUCKET + ".s3.ap-south-1.amazonaws.com/books/1.jpg";
        assertThat(withBroken.signedUrl(stored)).isEqualTo(stored);
    }

    @Test
    void durationOverSevenDaysIsRejectedAtStartup() {
        ReflectionTestUtils.setField(storage, "signedUrlDuration", Duration.ofDays(8));
        assertThatThrownBy(storage::checkSignedUrlDuration).isInstanceOf(IllegalStateException.class);

        ReflectionTestUtils.setField(storage, "signedUrlDuration", Duration.ofDays(7));
        assertThatCode(storage::checkSignedUrlDuration).doesNotThrowAnyException();
    }

    // ---------------------------- delete / upload ----------------------------

    // Before the fix the full URL was passed as the key, so nothing was ever deleted.
    @Test
    void deletePhotoSendsTheObjectKeyNotTheUrl() {
        storage.deletePhoto("https://" + BUCKET + ".s3.ap-south-1.amazonaws.com/avatars/7_1700000000000.jpg");

        ArgumentCaptor<DeleteObjectRequest> captor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(s3Client).deleteObject(captor.capture());
        assertThat(captor.getValue().bucket()).isEqualTo(BUCKET);
        assertThat(captor.getValue().key()).isEqualTo("avatars/7_1700000000000.jpg");
    }

    @Test
    void toKeyHandlesPathStyleUrls() {
        assertThat(storage.toKey("https://s3.ap-south-1.amazonaws.com/" + BUCKET + "/books/3_1.png"))
                .isEqualTo("books/3_1.png");
    }

    @Test
    void toKeyDecodesEncodedCharacters() {
        assertThat(storage.toKey("https://" + BUCKET + ".s3.amazonaws.com/categories/my%20photo.jpg"))
                .isEqualTo("categories/my photo.jpg");
    }

    @Test
    void toKeyLeavesRawKeysAlone() {
        assertThat(storage.toKey("avatars/1_2.jpg")).isEqualTo("avatars/1_2.jpg");
    }

    @Test
    void deletePhotoIgnoresEmptyValues() {
        storage.deletePhoto(null);
        storage.deletePhoto("  ");
        verifyNoInteractions(s3Client);
    }

    @Test
    void s3FailureOnDeleteDoesNotBreakTheRequest() {
        when(s3Client.deleteObject(any(DeleteObjectRequest.class))).thenThrow(new RuntimeException("S3 down"));
        assertThatCode(() -> storage.deletePhoto("avatars/1.jpg")).doesNotThrowAnyException();
    }

    @Test
    void nonImageUploadIsRejectedAsBadRequest() {
        MockMultipartFile pdf = new MockMultipartFile("avatar", "cv.pdf", "application/pdf", new byte[]{1, 2, 3});
        assertThatThrownBy(() -> storage.uploadAvatar(pdf, UUID.randomUUID())).isInstanceOf(BadRequestException.class);
        verifyNoInteractions(s3Client);
    }

    @Test
    void uploadWithoutContentTypeIsRejectedInsteadOfCrashing() {
        MockMultipartFile unknown = new MockMultipartFile("avatar", "x", null, new byte[]{1});
        assertThatThrownBy(() -> storage.uploadAvatar(unknown, UUID.randomUUID())).isInstanceOf(BadRequestException.class);
    }
}
