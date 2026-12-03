package com.example.LibraryManagement.librarymanagement.Service;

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
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StorageServiceTest {

    private static final String BUCKET = "my-test-bucket";

    @Mock private S3Client s3Client;

    private StorageService storage;

    @BeforeEach
    void setUp() {
        storage = new StorageService(s3Client);
        ReflectionTestUtils.setField(storage, "bucketName", BUCKET);
    }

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
